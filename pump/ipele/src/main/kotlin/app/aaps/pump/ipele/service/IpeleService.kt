package app.aaps.pump.ipele.service

import android.content.Context
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.profile.Profile
import app.aaps.core.interfaces.pump.BolusProgressData
import app.aaps.core.interfaces.pump.DetailedBolusInfo
import app.aaps.core.interfaces.pump.PumpSync
import app.aaps.core.interfaces.resources.ResourceHelper
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.events.EventPumpStatusChanged
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.pump.ipele.IpelePump
import app.aaps.pump.ipele.R
import app.aaps.pump.ipele.database.IpeleFrameSp
import app.aaps.pump.ipele.keys.IpeleStringNonKey
import com.lifescimp.blesdk.InsulinBleManager
import com.lifescimp.blesdk.callback.ConnectionCallBack
import com.lifescimp.blesdk.callback.ResponseCallBack
import com.lifescimp.blesdk.callback.impl.NotifyResponseCallBackImpl
import com.lifescimp.blesdk.cmd.BleMessage
import com.lifescimp.blesdk.cmd.CmdQueue
import com.lifescimp.blesdk.cmd.Commands
import com.lifescimp.blesdk.cmd.DataUtils
import com.lifescimp.blesdk.cmd.parameter.BasicQuantityPlanParameter
import com.lifescimp.blesdk.cmd.parameter.CancelPreMealVolumeInfusionParameter
import com.lifescimp.blesdk.cmd.parameter.CancelTemporaryBasicVolumeInfusionParameter
import com.lifescimp.blesdk.cmd.parameter.DailyTotalQuantityRecordsParameter
import com.lifescimp.blesdk.cmd.parameter.FourDailyTotalQuantityParameter
import com.lifescimp.blesdk.cmd.parameter.FourPreMealInfusionRecordsParameter
import com.lifescimp.blesdk.cmd.parameter.FourShutdownRecordsParameter
import com.lifescimp.blesdk.cmd.parameter.PreMealInfusionRecordsParameter
import com.lifescimp.blesdk.cmd.parameter.SetBasicVolumeInfusionParameter
import com.lifescimp.blesdk.cmd.parameter.SetTheCurrentDatetimeParameter
import com.lifescimp.blesdk.cmd.parameter.TriggerPreprandialDoseInfusionParameter
import com.lifescimp.blesdk.cmd.parameter.TriggerTemporaryBasicVolumeInfusionParameter
import com.polidea.rxandroidble3.RxBleConnection
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.concurrent.Volatile
import kotlin.math.floor

/**
 * BLE communication layer of the IPELE pump.
 *
 * The legacy implementation was an Android `Service` bound by the plugin and the UI. The BLE SDK is
 * a process-wide singleton anyway, so this is now a plain application-scoped object injected into
 * the plugin and the views.
 */
@SingleIn(AppScope::class)
@Inject
class IpeleService(
    private val context: Context,
    private val aapsLogger: AAPSLogger,
    private val rxBus: RxBus,
    private val rh: ResourceHelper,
    private val preferences: Preferences,
    private val ipelePump: IpelePump,
    private val ipelesp: IpeleFrameSp,
    private val bolusProgressData: BolusProgressData,
    private val logUtils: LogUtils
) {

    private val cmdQueue: CmdQueue get() = CmdQueue.getInstance()

    @Volatile
    private var cmdQueueIsOnRuning = false

    @Volatile
    private var tempIsConnected: Boolean = false

    @Volatile
    private var tempIsConnecting: Boolean = false

    @Volatile
    var pumpIsAvilable: Boolean = false

    private var ble: InsulinBleManager? = null

    fun setCommandQueueIsOnRuning(isOnRuning: Boolean) {
        cmdQueueIsOnRuning = isOnRuning
    }

    fun getCommandQueueIsOnRuning(): Boolean = cmdQueueIsOnRuning

    fun getCmdQueueSize(): Int = cmdQueue.queueSize()

    fun setConnected(isCon: Boolean) {
        tempIsConnected = isCon
    }

    val isConnected: Boolean
        get() {
            val manager = ble
            if (manager == null) {
                logUtils.i("IPELE_SERVICE isConnected false by bleClass is not initialized!!")
                return false
            }
            return manager.isConnected
        }

    val isConnecting: Boolean
        get() {
            val manager = ble ?: return false
            return manager.isConnecting
        }

    fun shutdown() {
        val manager = ble ?: return
        try {
            if (manager.device?.connectionState == RxBleConnection.RxBleConnectionState.CONNECTED) {
                manager.stopConnect()
            }
        } catch (e: Exception) {
            aapsLogger.error(LTag.PUMPCOMM, "IPELE_SERVICE shutdown error", e)
        }
        disconnect("shutdown")
    }

    fun connect(from: String, address: String, name: String, f: () -> Unit): Boolean {
        logUtils.i("IPELE_SERVICE connect to :$address | $name")
        if (address.isEmpty() || address.length < 10) return false
        val manager = InsulinBleManager.getInstance(context)
        ble = manager
        manager.init(name, name.takeLast(8))
        manager.isEncrypt = true
        if (manager.device == null || manager.device?.connectionState == RxBleConnection.RxBleConnectionState.DISCONNECTED) {
            manager.connectToDevice(address, object : ConnectionCallBack {
                override fun onConnectionReceived(p0: RxBleConnection?) {
                    tempIsConnected = true
                    tempIsConnecting = false
                    pumpIsAvilable = true
                    val notifyImpl = NotifyResponseCallBackImpl()
                    manager.setUpNotify(notifyImpl)
                    val currentInstant = Instant.now()
                    ipelePump.lastConnection = currentInstant.toEpochMilli()
                    logUtils.i("IPELE_SERVICE  EV is Connected!!")
                    val dateTime = currentInstant.atZone(ZoneId.of("Asia/Shanghai")).toLocalDateTime()
                    logUtils.i("IPELE_SERVICE  EV is Connect set lastConnection:$dateTime")
                    ipelePump.pumpSuspended = false
                    f()
                }

                override fun onConnectStatChange(p0: RxBleConnection.RxBleConnectionState?) {
                    logUtils.i("IPELE_SERVICE  EV onConnectStatChange to State:${p0?.name}")
                }

                override fun onConnectStatChangeError(p0: Throwable?) {
                    logUtils.i("IPELE_SERVICE  EV onConnectStatChangeError:${p0?.message}")
                }

                override fun onConnectionFailed(p0: Throwable?, p1: Int) {
                    tempIsConnected = false
                    tempIsConnecting = false
                    pumpIsAvilable = false
                    logUtils.i("IPELE_SERVICE  EV is Connect Failed!! ${p0?.message}  Code:$p1  isConnected:${manager.isConnected}")
                    ipelePump.pumpSuspended = true
                    if (p1 == 133 || p1 == -1) {
                        logUtils.i("IPELE_SERVICE  EV is Connect Failed!! with code $p1 do Re-StopConnect in exception!")
                        manager.stopConnect()
                        tempIsConnecting = false
                        ipelePump.pumpSuspended = true
                        cmdQueue.clearQueue()
                    }
                }
            })
        } else if (manager.device?.connectionState == RxBleConnection.RxBleConnectionState.CONNECTED) {
            manager.stopConnect()
        }
        tempIsConnecting = true
        return true
    }

    fun stopConnecting() {
        logUtils.i("IPELE_SERVICE stopConnecting() connect status:${ble?.isConnected}")
        tempIsConnecting = false
        tempIsConnected = false
        ipelePump.pumpSuspended = true
        cmdQueue.clearQueue()
        cmdQueueIsOnRuning = false
    }

    fun disconnect(from: String) {
        logUtils.i("IPELE_SERVICE disconnect(from: $from) connect status:${ble?.isConnected}")
        tempIsConnecting = false
        val manager = ble
        if (manager != null && manager.isConnected) {
            manager.stopConnect()
        }
        ipelePump.pumpSuspended = true
        cmdQueue.clearQueue()
        cmdQueueIsOnRuning = false
    }

    private fun loggingCallback(tag: String, onSuccess: ((ByteArray?) -> Unit)? = null): ResponseCallBack =
        object : ResponseCallBack() {
            override fun onResponse(p0: ByteArray?) {
                logUtils.i("IPELE_SERVICE  $tag success bytes:${p0?.joinToString(", ")}")
                onSuccess?.invoke(p0)
            }

            override fun onFailed(p0: Throwable?) {
                logUtils.ie("IPELE_SERVICE  $tag failed:${p0?.message}")
            }

            override fun onNotify80Error(p0: Throwable?) {
                logUtils.ie("IPELE_SERVICE  $tag 80 Error:${p0?.message}")
            }
        }

    fun readPumpStatus() {
        logUtils.i("IPELE_SERVICE start readPumpStatus Service,Connect status:$isConnected")
        if (!isConnected) return
        val callBack = loggingCallback("readPumpStatus")
        addCmdQueue(Commands.GET_ALL_STATUS_INFORMATION, callBack, BleMessage(Commands.GET_ALL_STATUS_INFORMATION, null, 0).toByteArray(), false)
        addCmdQueue(Commands.GET_SYSTEM_CONFIG, callBack, BleMessage(Commands.GET_SYSTEM_CONFIG, null, 0).toByteArray(), false)
        addCmdQueue(Commands.GET_ALL_INFUSION_SETTING_INFORMATION, callBack, BleMessage(Commands.GET_ALL_INFUSION_SETTING_INFORMATION, null, 0).toByteArray(), false)
        val today = DailyTotalQuantityRecordsParameter(0)
        addCmdQueue(Commands.GET_DAILY_TOTAL_QUANTITY_RECORDS, callBack, DataUtils.encodePackageWithParameter(Commands.GET_DAILY_TOTAL_QUANTITY_RECORDS, today), true)
    }

    fun updataStatus() {
        logUtils.i("IPELE_SERVICE updataStatus() Service,Connect status:$isConnected")
        val callBack = loggingCallback("updataStatus")
        synApsTime(false)
        addCmdQueue(Commands.GET_ALL_STATUS_INFORMATION, callBack, BleMessage(Commands.GET_ALL_STATUS_INFORMATION, null, 0).toByteArray(), true)
    }

    fun readBasualFromPump() {
        logUtils.i("IPELE_SERVICE  readBasualFromPump ,Connect status:$isConnected")
        if (!isConnected) return
        ipelePump.pumpCurrentProfiles.clear()
        val callBack = loggingCallback("readBasualFromPump")
        synApsTime(false)
        val basual = BasicQuantityPlanParameter(0, 0, 47)
        addCmdQueue(Commands.GET_BASIC_QUANTITY_PLAN, callBack, DataUtils.encodePackageWithParameter(Commands.GET_BASIC_QUANTITY_PLAN, basual), true)
    }

    fun setNewBasalProfile(profile: Profile) {
        logUtils.i("IPELE_SERVICE  start setNewBasalProfile Service,Connect status:$isConnected")
        if (!isConnected) return
        val basalMap = HashMap<Int, BigDecimal>()
        for (hour in 0..23) {
            val value = profile.getBasalTimeFromMidnight(hour * 60 * 60).toBigDecimal().setScale(2, RoundingMode.HALF_UP)
            logUtils.i("IPELE_SERVICE NS basal value for $hour:00 is $value")
            basalMap[hour * 2] = value
            basalMap[hour * 2 + 1] = value
        }
        ipelePump.apsCurrentProfiles = basalMap
        ipelePump.apsActiveProfiles = profile
        val cmd = Commands.SET_BASIC_VOLUME_INFUSION_PARAMETERS
        val para1 = SetBasicVolumeInfusionParameter(0, 0, 15, 0, BigDecimal.ZERO, splitMap(basalMap, 0, 15))
        val para2 = SetBasicVolumeInfusionParameter(0, 16, 31, 0, BigDecimal.ZERO, splitMap(basalMap, 16, 31))
        val para3 = SetBasicVolumeInfusionParameter(0, 32, 47, 0, BigDecimal.ZERO, splitMap(basalMap, 32, 47))
        val callBack = loggingCallback("setNewBasalProfile")
        synApsTime(false)
        addCmdQueue(cmd, callBack, DataUtils.encodePackageWithParameter(cmd, para1), false)
        addCmdQueue(cmd, callBack, DataUtils.encodePackageWithParameter(cmd, para2), false)
        addCmdQueue(cmd, callBack, DataUtils.encodePackageWithParameter(cmd, para3), true)
    }

    fun splitMap(map: HashMap<Int, BigDecimal>, start: Int, end: Int): HashMap<Int, BigDecimal> {
        val result = HashMap<Int, BigDecimal>()
        var ti = 0
        for (key in start..end) {
            result[ti] = map[key]!!
            ti++
        }
        return result
    }

    fun deliverTreatment(detailedBolusInfo: DetailedBolusInfo) {
        val cmd = Commands.TRIGGER_PREPRANDIAL_DOSE_INFUSION
        logUtils.i("IPELE_SERVICE  do deliverTreatment() insulin is:${detailedBolusInfo.insulin}")
        val name = preferences.get(IpeleStringNonKey.IpeleName)
        val wave = if (name.startsWith("EI")) 3 else 4
        val dinsulin = BigDecimal(detailedBolusInfo.insulin.toString()).setScale(2, RoundingMode.HALF_UP)
        val para = TriggerPreprandialDoseInfusionParameter(dinsulin, 0, wave, 10, 0, 0)
        synApsTime2(false)
        addCmdQueue(
            cmd,
            loggingCallback("deliverTreatment") {
                ipelesp.setLastBolus(detailedBolusInfo.insulin)
                ipelesp.setLastBolusTime(System.currentTimeMillis())
            },
            DataUtils.encodePackageWithParameter(cmd, para),
            true
        )
    }

    fun isBusy(): Boolean {
        logUtils.i("IPELE_SERVICE  isBusy() queueSize:${cmdQueue.queueSize()}")
        return !(cmdQueue.queueSize() == 0 && !cmdQueueIsOnRuning)
    }

    fun extendedBolus(insulin: Double, durationInMinutes: Int) {
        val cmd = Commands.TRIGGER_PREPRANDIAL_DOSE_INFUSION
        logUtils.i("IPELE_SERVICE  do extendedBolus() insulin is:$insulin")
        val einsulin = BigDecimal(insulin.toString()).setScale(2, RoundingMode.HALF_UP)
        val para = TriggerPreprandialDoseInfusionParameter(einsulin, durationInMinutes, 0, 10, 60, 1)
        synApsTime(false)
        addCmdQueue(cmd, loggingCallback("extendedBolus"), DataUtils.encodePackageWithParameter(cmd, para), true)
    }

    fun setTempBasalAbsolute(absoluteRate: Double, durationInMinutes: Int, times: Long) {
        val cmd = Commands.TRIGGER_TEMPORARY_BASIC_VOLUME_INFUSION
        logUtils.i("IPELE_SERVICE  do setTempBasalAbsolute() rate is:$absoluteRate  in  $durationInMinutes minutes")
        val tbasual = BigDecimal(absoluteRate.toString()).setScale(2, RoundingMode.HALF_UP)
        val para = TriggerTemporaryBasicVolumeInfusionParameter(0, tbasual, durationInMinutes, 10)
        val qpara = DataUtils.encodePackageWithParameter(cmd, para)
        addCmdQueue(
            cmd,
            loggingCallback("setTempBasalAbsolute") {
                ipelesp.setLastTempBasualAbsoluteRate(absoluteRate)
                ipelesp.setLastTempBasualStart(times)
                ipelesp.setLastTempBasualDuration(para.foundationduration.toLong())
                ipelesp.setLastTempBasualAbsolute(absoluteRate)
            },
            qpara,
            true
        )
    }

    fun setTempBasalPercent(percent: Int, durationInMinutes: Int, profile: Profile, enforceNew: Boolean, tbrType: PumpSync.TemporaryBasalType) {
        val cmd = Commands.TRIGGER_TEMPORARY_BASIC_VOLUME_INFUSION
        logUtils.i("IPELE_SERVICE  do setTempBasalPercent() percent is:$percent   $durationInMinutes")
        val para = TriggerTemporaryBasicVolumeInfusionParameter(1, 0.05.toBigDecimal(), durationInMinutes, percent)
        addCmdQueue(cmd, loggingCallback("setTempBasalPercent"), DataUtils.encodePackageWithParameter(cmd, para), true)
    }

    fun cancelTempBasal(enforceNew: Boolean) {
        val cmd = Commands.CANCEL_TEMPORARY_BASIC_VOLUME_INFUSION
        logUtils.i("IPELE_SERVICE  do cancelTempBasal()")
        val para = CancelTemporaryBasicVolumeInfusionParameter()
        addCmdQueue(cmd, loggingCallback("cancelTempBasal"), DataUtils.encodePackageWithParameter(cmd, para), true)
    }

    private fun addCmdQueue(cmd: Commands, callBack: ResponseCallBack, para: ByteArray, needRun: Boolean) {
        try {
            logUtils.i("IPELE_SERVICE addCmdQueue cmd:${cmd.name} queueSizeNow:${cmdQueue.queueSize()} QueueIsOnRuning:$cmdQueueIsOnRuning")
            cmdQueue.addCommand(cmd, callBack, para)
            if (needRun && !cmdQueueIsOnRuning) {
                cmdQueue.startQueuePeak()
                cmdQueueIsOnRuning = true
            }
        } catch (e: InterruptedException) {
            throw RuntimeException(e)
        }
    }

    fun getTheNumberOfRecords() {
        logUtils.i("IPELE_SERVICE  start getTheNumberOfRecords Service,Connect status:$isConnected")
        val cmd = Commands.GET_THE_NUMBER_OF_RECORDS
        addCmdQueue(
            cmd,
            loggingCallback("GET_THE_NUMBER_OF_RECORDS"),
            BleMessage(Commands.GET_THE_NUMBER_OF_RECORDS, null, 0).toByteArray(),
            true
        )
    }

    fun getPreMealRecords(preMealRecords: Int?) {
        logUtils.i("IPELE_SERVICE  start getPreMealRecords Service,Connect status:$isConnected  counts:$preMealRecords")
        if (preMealRecords == null || preMealRecords <= 0) return
        val cmd = Commands.GET_FOUR_PRE_MEAL_INFUSION_RECORDS
        val totalRecords = preMealRecords.coerceAtMost(128)
        for (i in 0 until totalRecords step 4) {
            val parameter = FourPreMealInfusionRecordsParameter(i)
            addCmdQueue(cmd, loggingCallback("GET_FOUR_PRE_MEAL_INFUSION_RECORDS"), DataUtils.encodePackageWithParameter(cmd, parameter), true)
        }
    }

    fun getLastPreMealRecords() {
        val cmd = Commands.GET_FOUR_PRE_MEAL_INFUSION_RECORDS
        val parameter = FourPreMealInfusionRecordsParameter(0)
        addCmdQueue(cmd, loggingCallback("GET_FOUR_PRE_MEAL_INFUSION_RECORDS"), DataUtils.encodePackageWithParameter(cmd, parameter), true)
    }

    fun getDailyTotalRecords(dailyTotalRecords: Int?) {
        logUtils.i("IPELE_SERVICE start getDailyTotalRecords Service,Connect status:$isConnected")
        if (dailyTotalRecords == null || dailyTotalRecords <= 0) return
        val cmd = Commands.GET_FOUR_DAILY_TOTAL_QUANTITY_RECORDS
        val totalRecords = dailyTotalRecords.coerceAtMost(128)
        for (i in 0 until totalRecords step 4) {
            val parameter = FourDailyTotalQuantityParameter(i)
            addCmdQueue(cmd, loggingCallback("GET_FOUR_DAILY_TOTAL_QUANTITY_RECORDS"), DataUtils.encodePackageWithParameter(cmd, parameter), true)
        }
    }

    fun getShutdownRecords(shutdownRecords: Int?) {
        logUtils.i("IPELE_SERVICE start getShutdownRecords() Service,Connect status:$isConnected")
        if (shutdownRecords == null || shutdownRecords <= 0) return
        val cmd = Commands.GET_FOUR_SHUTDOWN_RECORDS
        val totalRecords = shutdownRecords.coerceAtMost(128)
        for (i in 0 until totalRecords step 4) {
            val parameter = FourShutdownRecordsParameter(i)
            addCmdQueue(cmd, loggingCallback("GET_FOUR_SHUTDOWN_RECORDS"), DataUtils.encodePackageWithParameter(cmd, parameter), true)
        }
    }

    fun getBasicQuantityPlan() {
        logUtils.i("IPELE_SERVICE start getBasicQuantityPlan() Service,Connect status:$isConnected")
        val cmd = Commands.GET_BASIC_QUANTITY_PLAN
        val parameter = BasicQuantityPlanParameter(0, 0, 47)
        addCmdQueue(cmd, loggingCallback("GET_BASIC_QUANTITY_PLAN"), DataUtils.encodePackageWithParameter(cmd, parameter), true)
    }

    /**
     * Shows the estimated bolus progress while the pump delivers.
     * Suspending instead of sleeping, so the coroutine running the pump command yields.
     */
    suspend fun bolus(insulin: Double): Boolean {
        logUtils.i("IPELE_SERVICE  bolus()  insulin:$insulin Connect status:$isConnected BolusProgressData.isStopPressed:${bolusProgressData.isStopPressed}")
        if (!isConnected) return false
        if (bolusProgressData.isStopPressed) return false
        rxBus.send(EventPumpStatusChanged(rh.gs(R.string.startingbolus)))
        val bolusStart = System.currentTimeMillis()
        val speed = 4
        val bolusDurationInMSec = (insulin * speed * 1000 * 1.3).toLong()
        val expectedEnd = bolusStart + bolusDurationInMSec + 2000
        val percentCell = floor((expectedEnd - System.currentTimeMillis()) / 1000.0).toInt()
        var count = 0
        ipelePump.bolusStopped = false
        ipelePump.lastBolusAmountToBeDelivered = 0.0
        ipelePump.lastDatetimeToBeDelivered = 0
        while (System.currentTimeMillis() < expectedEnd) {
            if (ipelePump.bolusStopped) return false
            if (!isConnected) return false
            delay(1000)
            count++
            val waitTime = expectedEnd - System.currentTimeMillis()
            val percent = if (percentCell > 0) count * 100 / percentCell else 100
            bolusProgressData.updateProgress(
                percent = percent,
                status = TextRef.AndroidRes(R.string.waitingforestimatedbolusend, listOf(waitTime / 1000))
            )
            logUtils.i("IPELE_SERVICE bolus() count：$count  percentCell:$percentCell percent:$percent")
        }
        return true
    }

    fun stopBolusDelivering() {
        val cmd = Commands.CANCEL_PRE_MEAL_VOLUME_INFUSION
        logUtils.i("IPELE_SERVICE do stopBolusDelivering()")
        val para = CancelPreMealVolumeInfusionParameter()
        addCmdQueue(cmd, loggingCallback("stopBolusDelivering"), DataUtils.encodePackageWithParameter(cmd, para), true)
    }

    fun getPreMealInfusionRecords() {
        val cmd = Commands.GET_PRE_MEAL_INFUSION_RECORDS
        logUtils.i("IPELE_SERVICE do getPreMealInfusionRecords()")
        val para = PreMealInfusionRecordsParameter(0)
        addCmdQueue(cmd, loggingCallback("getPreMealInfusionRecords"), DataUtils.encodePackageWithParameter(cmd, para), true)
    }

    /** The pump clock sync command is disabled in the legacy driver on purpose. */
    @Suppress("unused")
    fun synApsTime(isRunNow: Boolean) {
        logUtils.i("IPELE_SERVICE do synApsTime()")
    }

    fun synApsTime2(isRunNow: Boolean) {
        val cmd = Commands.SET_THE_CURRENT_DATETIME
        logUtils.i("IPELE_SERVICE do synApsTime2()")
        val para = SetTheCurrentDatetimeParameter(LocalDateTime.now())
        addCmdQueue(cmd, loggingCallback("synApsTime2"), DataUtils.encodePackageWithParameter(cmd, para), isRunNow)
    }

    fun clearEnvWhenNotifyStuck() {
        disconnect("clearEnvWhenNotifyStuck")
        ble?.unLock()
    }

    fun clearBeforeRetryCommand(from: String) {
        logUtils.i("IPELE_SERVICE clearBeforeRetryCommand by command: $from connect status:${ble?.isConnected}")
        cmdQueue.clearQueue()
        ipelePump.isSuspended = false
        ipelePump.isTempBasalInProgress = false
    }

    fun compareProfile(current: HashMap<Int, BigDecimal>, profile: Profile): Boolean {
        for (hour in 0..23) {
            val value = profile.getBasalTimeFromMidnight(hour * 60 * 60).toBigDecimal().setScale(2, RoundingMode.HALF_UP)
            val target = current[hour * 2]
            if (value.compareTo(target) != 0) return false
        }
        return true
    }

    fun compareApsAndPumpProfile(pump: HashMap<Int, BigDecimal>, aps: HashMap<Int, BigDecimal>): Boolean {
        for (hour in 0..47) {
            if (pump[hour] != aps[hour]) return false
        }
        return true
    }
}
