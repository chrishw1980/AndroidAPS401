package app.aaps.pump.ipele

import android.content.Context
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.data.pump.defs.ManufacturerType
import app.aaps.core.data.pump.defs.PumpDescription
import app.aaps.core.data.pump.defs.PumpType
import app.aaps.core.data.pump.defs.TimeChangeType
import app.aaps.core.interfaces.di.PumpDriver
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.notifications.NotificationId
import app.aaps.core.interfaces.notifications.NotificationLevel
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.plugin.OwnDatabasePlugin
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.interfaces.profile.Profile
import app.aaps.core.interfaces.pump.BlePreCheck
import app.aaps.core.interfaces.pump.BolusProgressData
import app.aaps.core.interfaces.pump.DetailedBolusInfo
import app.aaps.core.interfaces.pump.Pump
import app.aaps.core.interfaces.pump.PumpEnactResult
import app.aaps.core.interfaces.pump.PumpInsulin
import app.aaps.core.interfaces.pump.PumpPluginBase
import app.aaps.core.interfaces.pump.PumpProfile
import app.aaps.core.interfaces.pump.PumpRate
import app.aaps.core.interfaces.pump.PumpSync
import app.aaps.core.interfaces.pump.comment
import app.aaps.core.interfaces.pump.defs.fillFor
import app.aaps.core.interfaces.pump.mapState
import app.aaps.core.interfaces.queue.CommandQueue
import app.aaps.core.interfaces.resources.ResourceHelper
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.events.EventPumpStatusChanged
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.compose.icons.IcPluginIpele
import app.aaps.pump.ipele.compose.IpeleComposeContent
import app.aaps.pump.ipele.database.IpeleFrameSp
import app.aaps.pump.ipele.database.IpeleHistoryDatabase
import app.aaps.pump.ipele.database.IpeleHistoryRecord
import app.aaps.pump.ipele.database.IpeleHistoryRecordDao
import app.aaps.pump.ipele.keys.IpeleDoubleNonKey
import app.aaps.pump.ipele.keys.IpeleIntNonKey
import app.aaps.pump.ipele.keys.IpeleLongNonKey
import app.aaps.pump.ipele.keys.IpeleStringNonKey
import app.aaps.pump.ipele.service.IpeleService
import app.aaps.pump.ipele.service.LogUtils
import com.lifescimp.blesdk.InsulinBleManager
import com.lifescimp.blesdk.cmd.BleMessage
import com.lifescimp.blesdk.cmd.Commands
import com.lifescimp.blesdk.cmd.DataUtils
import com.lifescimp.blesdk.cmd.response.AllInfusionSettingInformationResponse
import com.lifescimp.blesdk.cmd.response.AllStatusInformationResponse
import com.lifescimp.blesdk.cmd.response.BasicQuantityPlanResponse
import com.lifescimp.blesdk.cmd.response.DailyTotalQuantityRecordsResponse
import com.lifescimp.blesdk.cmd.response.FactoryModeDataResponse
import com.lifescimp.blesdk.cmd.response.FourDailyTotalQuantityRecordsResponse
import com.lifescimp.blesdk.cmd.response.FourPreMealInfusionRecordsResponse
import com.lifescimp.blesdk.cmd.response.FourShutdownRecordsResponse
import com.lifescimp.blesdk.cmd.response.PreMealInfusionRecordsResponse
import com.lifescimp.blesdk.cmd.response.ReturnResponse
import com.lifescimp.blesdk.cmd.response.ShutdownRecordsResponse
import com.lifescimp.blesdk.cmd.response.SystemConfigResponse
import com.lifescimp.blesdk.cmd.response.TheNumberOfRecordsResponse
import com.lifescimp.blesdk.observer.NotifyObserver
import com.lifescimp.blesdk.observer.NotifyObserverManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.joda.time.DateTime
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.concurrent.Volatile
import kotlin.math.round
import kotlin.math.roundToLong
import dev.zacsweers.metro.IntKey as MetroIntKey

@ContributesIntoMap(AppScope::class, binding = binding<PluginBase>())
@PumpDriver
@MetroIntKey(1140)
@SingleIn(AppScope::class)
@Inject
class IpelePumpPlugin(
    aapsLogger: AAPSLogger,
    override val rh: ResourceHelper,
    preferences: Preferences,
    commandQueue: CommandQueue,
    notificationManager: NotificationManager,
    private val context: Context,
    private val ipelePump: IpelePump,
    private val ipelesp: IpeleFrameSp,
    private val ipeleService: IpeleService,
    private val pumpSync: PumpSync,
    private val dateUtil: DateUtil,
    private val rxBus: RxBus,
    private val bolusProgressData: BolusProgressData,
    private val pumpEnactResultProvider: () -> PumpEnactResult,
    private val logUtils: LogUtils,
    private val ipeleHistoryDatabase: IpeleHistoryDatabase,
    private val ipeleHistoryRecordDao: IpeleHistoryRecordDao,
    private val blePreCheck: BlePreCheck
) : PumpPluginBase(
    pluginDescription = PluginDescription()
        .mainType(PluginType.PUMP)
        .composeContent { _ ->
            IpeleComposeContent(
                pluginName = rh.gs(R.string.ipele_name),
                blePreCheck = blePreCheck
            )
        }
        .icon(IcPluginIpele)
        .pluginName(TextRef.AndroidRes(R.string.ipele_name))
        .description(TextRef.AndroidRes(R.string.ipele_desc)),
    ownPreferences = IpeleStringNonKey.entries + IpeleDoubleNonKey.entries + IpeleLongNonKey.entries +
        IpeleIntNonKey.entries,
    aapsLogger, rh, preferences, commandQueue, notificationManager
), Pump, OwnDatabasePlugin {

    private var setBasulTimes = 0
    @Volatile
    private var setNewBasalProfileComplete = false
    @Volatile
    private var notifyStatus = 0
    @Volatile
    private var cmdStatus = 0
    @Volatile
    private var notifyData: ByteArray? = null
    @Volatile
    private var notifyCmd: Commands? = null
    private var mDeviceAddress = ""
    var mDeviceName = ""

    override val pumpDescription: PumpDescription = PumpDescription().fillFor(PumpType.IPELE)

    override val isFakingTempsByExtendedBoluses: Boolean = false

    override val lastDataTime: StateFlow<Long> = ipelePump.lastConnectionFlow
    override val lastBolusTime: StateFlow<Long?> = ipelePump.lastBolusTimeFlow
    override val lastBolusAmount: StateFlow<PumpInsulin?> = ipelePump.lastBolusAmountFlow.mapState { it?.let(::PumpInsulin) }
    override val reservoirLevel: StateFlow<PumpInsulin?> = ipelePump.reservoirRemainingUnitsFlow.mapState { PumpInsulin(it) }
    override val batteryLevel: StateFlow<Int?> = ipelePump.batteryRemainingFlow

    private var storedBaseBasalRate: Double = 0.01

    override val baseBasalRate: PumpRate
        get() = PumpRate(ipelePump.basalRate().takeIf { it > 0 } ?: storedBaseBasalRate)

    // Busy timeout handling
    private var busyStartTime: Long = 0L

    // History download coordination
    private val historyLock = Any()
    private var historyDeferred: CompletableDeferred<Unit>? = null
    private var historyPending = 0
    private var historyCountsReceived = false

    private fun getPumpSerialForSync(): String {
        if (mDeviceName.isNotEmpty()) return mDeviceName
        val storedName = preferences.get(IpeleStringNonKey.IpeleName)
        if (storedName.isNotEmpty()) return storedName
        return ipelePump.serialNumber.takeIf { it.isNotEmpty() } ?: "UNKNOWN"
    }

    private fun storedName(): String = preferences.get(IpeleStringNonKey.IpeleName).ifEmpty { mDeviceName }

    suspend fun changePump() {
        aapsLogger.info(LTag.PUMP, "ipele select ipele pump invoke call back!")
        logUtils.i("IPELE_PLUGIN changePump() Invoke!")
        mDeviceAddress = preferences.get(IpeleStringNonKey.IpeleAddr)
        mDeviceName = preferences.get(IpeleStringNonKey.IpeleName)
        ipelePump.serialNumber = mDeviceName
        ipelePump.mDeviceAddress = mDeviceAddress
        ipelePump.mDeviceName = mDeviceName
        ipelePump.reset()
        pumpSync.connectNewPump(endRunning = true)
        commandQueue.readStatus(rh.gs(app.aaps.core.ui.R.string.device_changed))
    }

    private val notifyCallBack = object : NotifyObserver {
        override fun onNotifyResult(p0: String?, p1: ByteArray?, p2: Commands?, p3: Int) {
            aapsLogger.info(LTag.PUMP, "ipele notify :${p2?.name}  Message:$p0 queueSize:${ipeleService.getCmdQueueSize()}")
            logUtils.i("IPELE_PLUGIN NOTIFY :${p2?.name}  Message:$p0 LeaseQueueSize:${ipeleService.getCmdQueueSize()}  Bytes:${p1?.joinToString(", ")}")
            if (ipeleService.getCmdQueueSize() == 0) {
                ipeleService.setCommandQueueIsOnRuning(false)
            }
            val bleMsg = BleMessage(p1)
            if (p0 != null && p0.contentEquals("notify")) {
                val cmdName = p2?.name
                if (cmdName.contentEquals(Commands.SET_THE_CURRENT_DATETIME.name)) {
                    aapsLogger.info(LTag.PUMP, "NOTIFY :$cmdName remainingDosage is:${ipelePump.reservoirRemainingUnits}")
                    logUtils.i("IPELE_PLUGIN NOTIFY :$cmdName remainingDosage is:${ipelePump.reservoirRemainingUnits}")
                    return
                }

                if (cmdName.contentEquals(Commands.GET_ALL_STATUS_INFORMATION.name)) {
                    val config = AllStatusInformationResponse(bleMsg)
                    ipelePump.infusionSwitch = config.infusionSwitch
                    ipelePump.reservoirRemainingUnits = config.remainingDosage.toDouble()
                    rxBus.send(EventPumpStatusChanged(rh.gs(R.string.getting_pump_reservoirLevel)))
                    logUtils.i("IPELE_PLUGIN NOTIFY :$cmdName remainingDosage is:${ipelePump.reservoirRemainingUnits}")
                }

                if (cmdName.contentEquals(Commands.GET_SYSTEM_CONFIG.name)) {
                    val config = SystemConfigResponse(bleMsg)
                    ipelePump.batteryRemaining = config.batteryPercentage
                    rxBus.send(EventPumpStatusChanged(rh.gs(R.string.getting_pump_battery)))
                    logUtils.i("IPELE_PLUGIN NOTIFY :$cmdName remain battery:${ipelePump.batteryRemaining}")
                }

                if (cmdName.contentEquals(Commands.GET_FACTORY_MODE_DATA.name)) {
                    val config = FactoryModeDataResponse(bleMsg)
                    ipelePump.serialNumber = config.serialNumber.toString()
                    ipelePump.firmware = config.hardwareVersionNumber.toString()
                    rxBus.send(EventPumpStatusChanged(rh.gs(R.string.getting_pump_firmware)))
                    logUtils.i("IPELE_PLUGIN NOTIFY :$cmdName")
                }

                if (cmdName.contentEquals(Commands.GET_ALL_INFUSION_SETTING_INFORMATION.name)) {
                    val setting = AllInfusionSettingInformationResponse(bleMsg)
                    ipelePump.maxBasal = setting.maximumBasicQuantity.toDouble()
                    ipelePump.maxBolus = setting.maximumAmount.toDouble()
                    preferences.put(IpeleDoubleNonKey.CurrentMaxBasal, ipelePump.maxBasal)
                    preferences.put(IpeleDoubleNonKey.CurrentMaxBolus, ipelePump.maxBolus)
                    ipelePump.maxDailyTotalUnits = setting.limitQuantity
                    logUtils.i("IPELE_PLUGIN NOTIFY :$cmdName INFUSION SETTING-> maxBasal:${ipelePump.maxBasal}   maxBolus:${ipelePump.maxBolus}   maxDailyT:${ipelePump.maxDailyTotalUnits}")
                }

                if (cmdName.contentEquals(Commands.GET_BASIC_QUANTITY_PLAN.name)) {
                    val basual = BasicQuantityPlanResponse(bleMsg)
                    @Suppress("UNCHECKED_CAST")
                    ipelePump.pumpCurrentProfiles.putAll(basual.pointList as Map<Int, BigDecimal>)
                    logUtils.i("IPELE_PLUGIN NOTIFY $cmdName set basual:${basual.pointList}")
                    handleHistoryBasicPlan(p2, bleMsg)
                }

                if (cmdName.contentEquals(Commands.SET_BASIC_VOLUME_INFUSION_PARAMETERS.name)) {
                    setBasulTimes++
                    logUtils.i("IPELE_PLUGIN NOTIFY :$cmdName retCode:${DataUtils.transByteAryToHexString(p1)}  setBasulTimes:$setBasulTimes")
                    if (setBasulTimes == 3) {
                        // Keep the last return code for diagnostics only
                        ReturnResponse(BleMessage(p1))
                        setBasulTimes = 0
                        setNewBasalProfileComplete = true
                    }
                }

                if (cmdName.contentEquals(Commands.TRIGGER_PREPRANDIAL_DOSE_INFUSION.name)) {
                    val rr = ReturnResponse(bleMsg)
                    logUtils.i("IPELE_PLUGIN iNOTIFY :$cmdName retCode:${DataUtils.transByteAryToHexString(p1)}  rrCode:${rr.code}")
                    if (rr.code != 0) {
                        cmdStatus = rr.code
                    }
                }

                if (cmdName.contentEquals(Commands.TRIGGER_TEMPORARY_BASIC_VOLUME_INFUSION.name)) {
                    logUtils.i("IPELE_PLUGIN NOTIFY :$cmdName retCode:${DataUtils.transByteAryToHexString(p1)}")
                    rxBus.send(EventPumpStatusChanged(rh.gs(R.string.temp_inject_ok)))
                    ipelePump.isTempBasalInProgress = true
                }

                if (cmdName.contentEquals(Commands.CANCEL_PRE_MEAL_VOLUME_INFUSION.name)) {
                    val rr = ReturnResponse(bleMsg)
                    logUtils.i("IPELE_PLUGIN NOTIFY:$cmdName retCode:${DataUtils.transByteAryToHexString(p1)}")
                    if (rr.code == 0) {
                        ipelePump.bolusStopped = true
                        bolusProgressData.updateProgress(
                            percent = 100,
                            status = TextRef.AndroidRes(R.string.overview_bolusprogress_delivered)
                        )
                    } else {
                        cmdStatus = rr.code
                    }
                }

                if (cmdName.contentEquals(Commands.GET_PRE_MEAL_INFUSION_RECORDS.name)) {
                    val pre = PreMealInfusionRecordsResponse(bleMsg)
                    logUtils.i("IPELE_PLUGIN NOTIFY:$cmdName retCode:${DataUtils.transByteAryToHexString(p1)}")
                    ipelePump.lastBolusAmountToBeDelivered = (round(pre.preMealAmount.toDouble() * 100) / 100)
                    ipelePump.lastDatetimeToBeDelivered = DateTime(2000 + pre.year, pre.month, pre.day, pre.hour, pre.minute, pre.second).millis
                }

                if (cmdName.contentEquals(Commands.GET_DAILY_TOTAL_QUANTITY_RECORDS.name)) {
                    val daily = DailyTotalQuantityRecordsResponse(bleMsg)
                    ipelePump.dailyTotalUnits = daily.preMealAmount.toDouble()
                    logUtils.i("IPELE_PLUGIN NOTIFY:$cmdName dailyTotal:${ipelePump.dailyTotalUnits}")
                }

                if (cmdName.contentEquals(Commands.CANCEL_TEMPORARY_BASIC_VOLUME_INFUSION.name)) {
                    ipelePump.isTempBasalInProgress = false
                    logUtils.i("IPELE_PLUGIN NOTIFY:$cmdName retCode:${DataUtils.transByteAryToHexString(p1)}")
                }

                // History downloads
                if (cmdName.contentEquals(Commands.GET_THE_NUMBER_OF_RECORDS.name)) {
                    handleHistoryCounts(bleMsg)
                }
                if (cmdName.contentEquals(Commands.GET_FOUR_PRE_MEAL_INFUSION_RECORDS.name)) {
                    handleHistoryFourPreMeal(bleMsg)
                }
                if (cmdName.contentEquals(Commands.GET_FOUR_DAILY_TOTAL_QUANTITY_RECORDS.name)) {
                    handleHistoryFourDaily(bleMsg)
                }
                if (cmdName.contentEquals(Commands.GET_FOUR_SHUTDOWN_RECORDS.name)) {
                    handleHistoryFourShutdown(bleMsg)
                }
            }
            notifyStatus = 1
            notifyData = p1
            notifyCmd = p2
        }

        override fun onNotifyError(p0: Throwable?) {
            aapsLogger.info(LTag.PUMP, "ipele notify error:${p0?.message}")
            logUtils.ie("IPELE_PLUGIN NOTIFY error:${p0?.message}")
            if (p0?.message?.contains("Disconnected") == true) {
                ipeleService.setConnected(false)
            }
            notifyStatus = -1
        }

        override fun onNotify80Error(p0: Throwable?) {
            aapsLogger.info(LTag.PUMP, "ipele notify 80 error:${p0?.message}")
            logUtils.ie("IPELE_PLUGIN NOTIFY 80 error:${p0?.message}")
        }
    }

    // region history download

    private fun handleHistoryBasicPlan(cmd: Commands?, bleMsg: BleMessage) {
        val name = storedName()
        val config = BasicQuantityPlanResponse(bleMsg)
        val now = DateTime.now()
        val startTime = DateTime(now.year, now.monthOfYear, now.dayOfMonth, 0, 0)
        logUtils.i("IPELE_HISTORY NOTIFY ${cmd?.name} startTimePoint:${config.startTimePoint}")
        runBlocking(Dispatchers.IO) {
            @Suppress("UNCHECKED_CAST")
            val recordsMap = config.pointList as Map<Int, BigDecimal>
            for ((index, data) in recordsMap) {
                val datetime = startTime.plusMinutes(index * 30)
                val dailyBasal = (data.toDouble() * 100).toLong() / 100.0
                ipeleHistoryRecordDao.insertOrReplace(
                    IpeleHistoryRecord(
                        timestamp = datetime.millis,
                        name = name,
                        code = IpeleRecordTypes.RECORD_TYPE_BASALHOUR,
                        value = 0.0,
                        bolusType = "None",
                        stringValue = "",
                        duration = 0,
                        dailyBasal = dailyBasal,
                        dailyBolus = 0.0,
                        alarm = "None"
                    )
                )
            }
        }
        historyItemDone()
    }

    private fun handleHistoryCounts(bleMsg: BleMessage) {
        @Suppress("UNCHECKED_CAST")
        val counts = TheNumberOfRecordsResponse(bleMsg)
        val preMeal = counts.preMealRecords
        val daily = counts.dailyTotalRecords
        val shutdown = counts.shutdownRecords
        logUtils.i("IPELE_HISTORY NOTIFY GET_THE_NUMBER_OF_RECORDS preMeal:$preMeal daily:$daily shutdown:$shutdown")
        val batches = batches(preMeal) + batches(daily) + batches(shutdown)
        synchronized(historyLock) {
            historyCountsReceived = true
            historyPending += batches
        }
        pluginScope.launch {
            delay(100)
            if (preMeal > 0) ipeleService.getPreMealRecords(preMeal)
            if (daily > 0) ipeleService.getDailyTotalRecords(daily)
            if (shutdown > 0) ipeleService.getShutdownRecords(shutdown)
            maybeCompleteHistory()
        }
    }

    private fun batches(count: Int): Int {
        if (count <= 0) return 0
        val clamped = count.coerceAtMost(128)
        return (clamped + 3) / 4
    }

    private fun handleHistoryFourPreMeal(bleMsg: BleMessage) {
        val name = storedName()
        val config = FourPreMealInfusionRecordsResponse(bleMsg)
        runBlocking(Dispatchers.IO) {
            @Suppress("UNCHECKED_CAST")
            val recordsMap = config.preMealAmountMap as Map<Int, PreMealInfusionRecordsResponse>
            for ((_, data) in recordsMap) {
                val datetime = DateTime(2000 + data.year, data.month, data.day, data.hour, data.minute, data.second)
                val value = (data.preMealAmount.toDouble() * 100).toLong() / 100.0
                ipeleHistoryRecordDao.insertOrReplace(
                    IpeleHistoryRecord(
                        timestamp = datetime.millis,
                        name = name,
                        code = IpeleRecordTypes.RECORD_TYPE_BOLUS,
                        value = value,
                        bolusType = "",
                        stringValue = "",
                        duration = 0,
                        dailyBasal = 0.0,
                        dailyBolus = 0.0,
                        alarm = "None"
                    )
                )
            }
        }
        historyItemDone()
    }

    private fun handleHistoryFourDaily(bleMsg: BleMessage) {
        val name = storedName()
        val config = FourDailyTotalQuantityRecordsResponse(bleMsg)
        runBlocking(Dispatchers.IO) {
            @Suppress("UNCHECKED_CAST")
            val recordsMap = config.dailyTotalQuantityRecordsResponseMap as Map<Int, DailyTotalQuantityRecordsResponse>
            for ((_, record) in recordsMap) {
                val datetime = DateTime(2000 + record.year, record.month, record.day, 0, 0, 0)
                val value = (record.preMealAmount.toDouble() * 100).toLong() / 100.0
                ipeleHistoryRecordDao.insertOrReplace(
                    IpeleHistoryRecord(
                        timestamp = datetime.millis,
                        name = name,
                        code = IpeleRecordTypes.RECORD_TYPE_DAILY,
                        value = value,
                        bolusType = "日总量",
                        stringValue = "",
                        duration = 0,
                        dailyBasal = 0.0,
                        dailyBolus = 0.0,
                        alarm = "None"
                    )
                )
            }
        }
        historyItemDone()
    }

    private fun handleHistoryFourShutdown(bleMsg: BleMessage) {
        val name = storedName()
        val config = FourShutdownRecordsResponse(bleMsg)
        runBlocking(Dispatchers.IO) {
            @Suppress("UNCHECKED_CAST")
            val recordsMap = config.shutdownRecordsResponseMap as Map<Int, ShutdownRecordsResponse>
            for ((_, shutdownRecord) in recordsMap) {
                val datetime = DateTime(
                    2000 + shutdownRecord.year, shutdownRecord.month, shutdownRecord.day,
                    shutdownRecord.hour, shutdownRecord.minute, shutdownRecord.second
                )
                val alarm = when (shutdownRecord.shutCode) {
                    16   -> "阻塞"
                    17   -> "输注关"
                    18   -> "药量尽"
                    19   -> "电量尽"
                    20   -> "药量尽"
                    21   -> "充盈"
                    22   -> "复位"
                    else -> "None"
                }
                ipeleHistoryRecordDao.insertOrReplace(
                    IpeleHistoryRecord(
                        timestamp = datetime.millis,
                        name = name,
                        code = IpeleRecordTypes.RECORD_TYPE_ALARM,
                        value = 0.0,
                        bolusType = "None",
                        stringValue = "",
                        duration = 0,
                        dailyBasal = 0.0,
                        dailyBolus = 0.0,
                        alarm = alarm
                    )
                )
            }
        }
        historyItemDone()
    }

    private fun historyItemDone() {
        synchronized(historyLock) {
            if (historyPending > 0) historyPending--
            maybeCompleteHistory()
        }
    }

    private fun maybeCompleteHistory() {
        synchronized(historyLock) {
            if (historyCountsReceived && historyPending <= 0) {
                historyDeferred?.complete(Unit)
            }
        }
    }

    /**
     * Downloads the pump history into [IpeleHistoryDatabase] (same data the legacy history activity loaded).
     */
    suspend fun loadHistory(type: Byte): PumpEnactResult {
        aapsLogger.info(LTag.PUMP, "ipele loadHistory type:$type")
        val result = pumpEnactResultProvider()
        if (!isConfigured()) return result.success(false).enacted(false)
        if (!isConnected()) {
            connect("loadHistory")
            val connected = withTimeoutOrNull(15_000) {
                while (!isConnected()) delay(200)
                true
            } ?: false
            if (!connected) return result.success(false).enacted(false)
        }
        val done = CompletableDeferred<Unit>()
        synchronized(historyLock) {
            historyDeferred?.complete(Unit)
            historyDeferred = done
            historyPending = 1
            historyCountsReceived = false
        }
        resetNotifyFlag()
        ipeleService.getBasicQuantityPlan()
        ipeleService.getTheNumberOfRecords()
        withTimeoutOrNull(60_000) { done.await() }
        synchronized(historyLock) {
            if (historyDeferred === done) {
                historyDeferred = null
                historyPending = 0
                historyCountsReceived = false
            }
        }
        return result.success(true).enacted(true).comment("OK")
    }

    // endregion

    private fun resetNotifyFlag() {
        notifyStatus = 0
        cmdStatus = 0
        notifyData = null
        notifyCmd = null
    }

    private suspend fun waitCommandEnactResult(cmdName: String, elapse: Int = 15): Boolean {
        aapsLogger.info(LTag.PUMP, "Start waiting ... ...")
        logUtils.i("IPELE_PLUGIN waitCommandEnactResult() Start waiting ... ...")
        val startTime = System.currentTimeMillis()
        var isSkip = false
        while (notifyStatus == 0 || notifyCmd?.name != cmdName) {
            if (!ipeleService.isConnected) {
                logUtils.i("IPELE_PLUGIN waitCommandEnactResult() Skip waiting when disconnect，退出循环... ...")
                isSkip = true
                break
            }
            if ((System.currentTimeMillis() - startTime) / 1000 >= elapse) {
                logUtils.i("IPELE_PLUGIN waitCommandEnactResult() Skip waiting 超过 $elapse 秒，退出循环... ...")
                isSkip = true
                break
            }
            delay(50)
        }
        aapsLogger.info(LTag.PUMP, "End waiting ... ...")
        return isSkip
    }

    override suspend fun onStart() {
        aapsLogger.info(LTag.PUMP, "IPELE_PLUGIN do onStart() of PluginBase")
        super.onStart()
        logUtils.init(context)
        logUtils.i("IPELE_PLUGIN do onStart() of PluginBase")
        InsulinBleManager.getInstance(context).isEncrypt = true
        NotifyObserverManager.getInstance().addObserver(notifyCallBack)
        mDeviceAddress = preferences.get(IpeleStringNonKey.IpeleAddr)
        mDeviceName = preferences.get(IpeleStringNonKey.IpeleName)
        val isShow = preferences.get(BooleanKey.OverviewShowInsulinButton)
        aapsLogger.info(LTag.PUMP, "ipele key_show_insulin_button:$isShow")
    }

    override suspend fun onStop() {
        aapsLogger.info(LTag.PUMP, "ipele do onStop() of PluginBase")
        logUtils.i("IPELE_PLUGIN Service is do onStop() of PluginBase!")
        NotifyObserverManager.getInstance().removeObserver(notifyCallBack)
        ipeleService.disconnect("onStop")
        super.onStop()
        logUtils.release()
    }

    override fun isConfigured(): Boolean = preferences.get(IpeleStringNonKey.IpeleAddr).isNotEmpty()

    override fun isInitialized(): Boolean {
        val addr = preferences.get(IpeleStringNonKey.IpeleAddr)
        val maxbasual = preferences.get(IpeleDoubleNonKey.CurrentMaxBasal)
        val ret = addr.isNotEmpty()
        aapsLogger.info(LTag.PUMP, "ipele isInitialized()  lastConnection:${ipelePump.lastConnection}   maxBasal:$maxbasual PumpName:$addr return:$ret")
        logUtils.i("IPELE_PLUGIN ipele isInitialized()  lastConnection:${ipelePump.lastConnection}   maxBasal:$maxbasual PumpName:$addr return:$ret")
        ipelePump.maxBasal = maxbasual
        return ret
    }

    override fun isSuspended(): Boolean {
        logUtils.i("IPELE_PLUGIN ipele isSuspended() Suspended:${ipelePump.isSuspended}")
        return ipelePump.isSuspended
    }

    override fun isBusy(): Boolean {
        val serviceBusy = ipeleService.isBusy()
        logUtils.i("IPELE_PLUGIN ipele isBusy() :$serviceBusy")
        if (serviceBusy) {
            if (busyStartTime == 0L) {
                busyStartTime = System.currentTimeMillis()
                logUtils.i("IPELE_PLUGIN isBusy() started - command queue is busy")
            } else {
                val elapsed = System.currentTimeMillis() - busyStartTime
                if (elapsed > BUSY_TIMEOUT_MS) {
                    logUtils.ie("IPELE_PLUGIN isBusy() TIMEOUT detected! Elapsed: ${elapsed}ms, threshold: ${BUSY_TIMEOUT_MS}ms. Performing cleanup...")
                    clearEnvWhenNotifyStuck("System Busy too long!")
                    busyStartTime = 0L
                } else if (elapsed % 10000 < 1000) {
                    logUtils.i("IPELE_PLUGIN isBusy() still busy after ${elapsed}ms")
                }
            }
            return true
        } else {
            if (busyStartTime != 0L) {
                val totalBusyTime = System.currentTimeMillis() - busyStartTime
                logUtils.i("IPELE_PLUGIN isBusy() completed - was busy for ${totalBusyTime}ms")
                busyStartTime = 0L
            }
            return false
        }
    }

    override fun isConnected(): Boolean = ipeleService.isConnected

    override fun isConnecting(): Boolean = ipeleService.isConnecting

    override fun isHandshakeInProgress(): Boolean = false

    override fun connect(reason: String) {
        val addr = preferences.get(IpeleStringNonKey.IpeleAddr)
        val name = preferences.get(IpeleStringNonKey.IpeleName)
        aapsLogger.info(LTag.PUMP, "ipele do connect() of Pump:$name:$addr now Connected:${ipeleService.isConnected}")
        logUtils.i("IPELE_PLUGIN do connect() of Pump:$name:$addr now Connected:${ipeleService.isConnected}")
        if (addr.isNotEmpty() && !ipeleService.isConnected) {
            ipeleService.connect(reason, addr, name) {}
        }
    }

    override fun disconnect(reason: String) {
        aapsLogger.info(LTag.PUMP, "ipele do disconnect() of Pump")
        logUtils.i("IPELE_PLUGIN do disconnect() of Pump")
        ipelePump.isSuspended = false
        ipeleService.disconnect(reason)
        if (ipeleService.isBusy()) {
            clearEnvWhenNotifyStuck("Clear Env when disconnect and sys is in Busy!")
        }
    }

    override fun stopConnecting() {
        aapsLogger.info(LTag.PUMP, "ipele do stopConnecting() of Pump")
        logUtils.i("IPELE_PLUGIN do stopConnecting() of Pump")
        ipelePump.isSuspended = false
        ipeleService.stopConnecting()
    }

    override suspend fun getPumpStatus(reason: String) {
        aapsLogger.info(LTag.PUMP, "ipele do getPumpStatus() of Pump")
        logUtils.i("IPELE_PLUGIN do getPumpStatus() of Pump")
        if (ipeleService.getCommandQueueIsOnRuning()) {
            logUtils.i("IPELE_PLUGIN do getPumpStatus()  But CommandQueue is on Runing!")
            return
        }
        resetNotifyFlag()
        ipeleService.readPumpStatus()
        val isSkip = waitCommandEnactResult(Commands.GET_DAILY_TOTAL_QUANTITY_RECORDS.name)
        aapsLogger.info(LTag.PUMP, "ipele pro getPumpStatus out wait  notifyStatus:$notifyStatus  isSkip:$isSkip baseBasalRate:${this.baseBasalRate}")
    }

    /** Waits until the BLE command queue is idle; returns false on timeout. */
    private suspend fun waitNotBusy(timeoutMs: Long = 20_000): Boolean {
        val startTime = System.currentTimeMillis()
        while (isBusy()) {
            if (System.currentTimeMillis() - startTime > timeoutMs) return false
            delay(100)
        }
        return true
    }

    private fun postBusyNotification() {
        notificationManager.post(
            NotificationId.PUMP_WARNING,
            rh.gs(R.string.ble_busy_try_later),
            NotificationLevel.INFO,
            60
        )
    }

    override suspend fun setNewBasalProfile(profile: PumpProfile): PumpEnactResult {
        aapsLogger.info(LTag.PUMP, "ipele do setNewBasalProfile() of Pump")
        logUtils.i("IPELE_PLUGIN do setNewBasalProfile() of Pump")
        if (ipeleService.getCommandQueueIsOnRuning()) {
            logUtils.i("IPELE_PLUGIN do setNewBasalProfile()  But CommandQueue is on Runing!")
            val idle = withTimeoutOrNull(20_000) {
                while (ipeleService.getCommandQueueIsOnRuning()) delay(100)
                true
            } ?: false
            if (!idle) {
                val result = pumpEnactResultProvider()
                result.success = false
                result.comment = rh.gs(R.string.ble_busy_try_later)
                postBusyNotification()
                return result
            }
        }

        setBasulTimes = 0
        setNewBasalProfileComplete = false
        if (!ipeleService.isConnected) {
            return pumpEnactResultProvider().success(true).enacted(true).comment(app.aaps.core.ui.R.string.connection_error)
        }
        if (!isInitialized()) {
            aapsLogger.error(LTag.PUMP, "setNewBasalProfile not initialized")
            logUtils.ie("IPELE_PLUGIN setNewBasalProfile not initialized")
            notificationManager.post(
                NotificationId.FAILED_UPDATE_PROFILE,
                rh.gs(app.aaps.core.ui.R.string.pump_not_initialized_profile_not_set),
                NotificationLevel.URGENT
            )
            return pumpEnactResultProvider().success(true).enacted(true).comment(app.aaps.core.ui.R.string.pump_not_initialized_profile_not_set)
        }
        resetNotifyFlag()
        ipeleService.setNewBasalProfile(profile)
        withTimeoutOrNull(20_000) {
            while (!setNewBasalProfileComplete) delay(50)
        }
        if (!setNewBasalProfileComplete) {
            logUtils.i("IPELE_PLUGIN Skip waiting 超过20秒，退出循环... ...")
            notificationManager.post(
                NotificationId.FAILED_UPDATE_PROFILE,
                rh.gs(app.aaps.core.ui.R.string.failed_update_basal_profile),
                NotificationLevel.URGENT
            )
            return pumpEnactResultProvider().success(false).enacted(true).comment(app.aaps.core.ui.R.string.failed_update_basal_profile)
        } else {
            logUtils.i("IPELE_PLUGIN setNewBasalProfile notify is Ok to set flag")
            val basalMap = HashMap<Int, BigDecimal>()
            val nowHour = LocalTime.now().hour
            for (hour in 0..23) {
                val value = (100.0 * profile.getBasalTimeFromMidnight((hour * 60 * 60))).roundToLong() / 100.0 + 0.00001
                basalMap[hour * 2] = value.toBigDecimal()
                basalMap[hour * 2 + 1] = value.toBigDecimal()
                if (nowHour == hour) {
                    storedBaseBasalRate = value
                    ipelePump.setBasalRate(value)
                    logUtils.i("IPELE_PLUGIN set baseBasalRate:$value")
                }
            }
            ipelePump.pumpCurrentProfiles = basalMap
            ipelePump.apsActiveProfiles = profile
            notificationManager.post(
                NotificationId.PROFILE_SET_OK,
                rh.gs(app.aaps.core.ui.R.string.profile_set_ok),
                NotificationLevel.INFO,
                60
            )
            return pumpEnactResultProvider().success(true).enacted(true).comment("OK")
        }
    }

    override fun isThisProfileSet(profile: PumpProfile): Boolean {
        logUtils.i("IPELE_PLUGIN do isThisProfileSet() of Pump")
        return true
    }

    override suspend fun deliverTreatment(detailedBolusInfo: DetailedBolusInfo): PumpEnactResult {
        logUtils.i("IPELE_PLUGIN do deliverTreatment() of Pump isConnect:${isConnected()}")
        val result = pumpEnactResultProvider()
        if (ipeleService.getCommandQueueIsOnRuning()) {
            logUtils.i("IPELE_PLUGIN do deliverTreatment()  But CommandQueue is on Runing!")
            val idle = withTimeoutOrNull(20_000) {
                while (ipeleService.getCommandQueueIsOnRuning()) delay(100)
                true
            } ?: false
            if (!idle) {
                result.success = false
                result.comment = rh.gs(R.string.ble_busy_try_later)
                postBusyNotification()
                return result
            }
        }

        if (ipelePump.infusionSwitch == 0) {
            result.enacted = false
            result.success = false
            result.comment = rh.gs(R.string.bolus_when_infusion_off)
            result.isTempCancel = false
            return result
        }
        if (!isConnected()) {
            result.success = false
            result.comment = rh.gs(R.string.commanderror)
            notificationManager.post(
                NotificationId.PUMP_WARNING,
                rh.gs(R.string.inject_error_with_disconnect),
                NotificationLevel.INFO,
                60
            )
            return result
        }
        ipelePump.isSuspended = true
        resetNotifyFlag()
        ipeleService.deliverTreatment(detailedBolusInfo)
        waitCommandEnactResult(Commands.TRIGGER_PREPRANDIAL_DOSE_INFUSION.name)
        aapsLogger.info(LTag.PUMP, "ipele do deliverTreatment starting notifyStatus is:$notifyStatus")
        logUtils.i("IPELE_PLUGIN deliverTreatment() starting notifyStatus is:$notifyStatus cmdStatus:$cmdStatus")
        if (notifyStatus == 1 && cmdStatus == 0 && notifyCmd?.name == Commands.TRIGGER_PREPRANDIAL_DOSE_INFUSION.name) {
            val speed = 7
            detailedBolusInfo.timestamp = dateUtil.now() + (speed * detailedBolusInfo.insulin * 1000).toLong()
            if (detailedBolusInfo.insulin > 0) {
                val bolusStartTime = dateUtil.now()
                ipeleService.bolus(detailedBolusInfo.insulin)
                result.success = true
                result.enacted = true
                result.comment = rh.gs(app.aaps.core.ui.R.string.ok)
                result.bolusDelivered = detailedBolusInfo.insulin
                // The bolus is done: ask the queue for events on our own scope (the command currently
                // running is this one, waiting for the queue here would deadlock).
                pluginScope.launch { commandQueue.loadEvents() }
                if (ipeleService.isConnected) {
                    val prevRecordTime = ipelePump.lastBolusTime
                    var recorded = false
                    for (i in 1..3) {
                        logUtils.i("循环第 $i 次")
                        if (!ipeleService.isConnected) {
                            logUtils.i("大剂量在打针的循环等待中因断连退出")
                            break
                        }
                        resetNotifyFlag()
                        ipeleService.getPreMealInfusionRecords()
                        waitCommandEnactResult(Commands.GET_PRE_MEAL_INFUSION_RECORDS.name)
                        aapsLogger.info(LTag.PUMP, "ipele  do getPreMealRecords() after Bolus notifyStatus：$notifyStatus of Pump ${ipelePump.lastBolusAmountToBeDelivered}")
                        logUtils.i("IPELE_PLUGIN  deliverTreatment() do getPreMealRecords() after Bolus  notifyStatus：$notifyStatus of Pump ${ipelePump.lastBolusAmountToBeDelivered}")
                        if (notifyStatus == 1 && notifyCmd?.name == Commands.GET_PRE_MEAL_INFUSION_RECORDS.name) {
                            logUtils.i("IPELE_PLUGIN deliverTreatment()  do getPreMealRecords() after Bolus  amount:${ipelePump.lastBolusAmountToBeDelivered}  BolusTime:${logUtils.transTimeStamp(ipelePump.lastDatetimeToBeDelivered)}")
                            if (ipelePump.lastBolusAmountToBeDelivered == 0.0 || ipelePump.lastDatetimeToBeDelivered == 0L) {
                                logUtils.i("IPELE_PLUGIN deliverTreatment() do getPreMealRecords after Bolus  Wrong!! try again $i 次")
                                delay(5000)
                                continue
                            } else {
                                val recordTime = ipelePump.lastDatetimeToBeDelivered
                                logUtils.i("IPELE_PLUGIN do getPreMealRecords()  after Bolus recordTime: $recordTime  bolusStartTime(phone):$bolusStartTime  prevRecordTime(pump last synced):$prevRecordTime")
                                val diff = ipelePump.lastBolusAmountToBeDelivered - detailedBolusInfo.insulin
                                val amountOk = diff > -0.05 && diff < 0.05
                                if (!amountOk || recordTime <= prevRecordTime) {
                                    logUtils.i("IPELE_PLUGIN deliverTreatment() do getPreMealRecords after Bolus  stale or amount mismatch (amountOk=$amountOk, recordTime=$recordTime, prevRecordTime=$prevRecordTime), retry $i 次")
                                    delay(5000)
                                    continue
                                }
                                ipelePump.lastBolusAmount = ipelePump.lastBolusAmountToBeDelivered
                                ipelePump.lastBolusTime = ipelePump.lastDatetimeToBeDelivered
                                ipelePump.setLastBolusPumpId(dateUtil.now())
                                val timestamp = dateUtil.now()
                                val uniquePumpId = timestamp * 10 + System.nanoTime() % 10
                                val psync = pumpSync.syncBolusWithPumpId(
                                    timestamp,
                                    PumpInsulin(ipelePump.lastBolusAmountToBeDelivered),
                                    detailedBolusInfo.bolusType,
                                    uniquePumpId,
                                    PumpType.IPELE,
                                    getPumpSerialForSync()
                                )
                                logUtils.i("IPELE_PLUGIN  do deliverTreatment() syncBolusWithPumpId:$psync")
                                if (psync) {
                                    recorded = true
                                    break
                                } else {
                                    logUtils.i("IPELE_PLUGIN deliverTreatment() do getPreMealRecords Wrong!! try again $i 次")
                                    delay(5000)
                                    continue
                                }
                            }
                        } else {
                            delay(5000)
                        }
                    }
                    if (!recorded) {
                        val timestamp = dateUtil.now()
                        val uniquePumpId = timestamp * 10 + System.nanoTime() % 10
                        val psync = pumpSync.syncBolusWithPumpId(
                            timestamp,
                            PumpInsulin(detailedBolusInfo.insulin),
                            detailedBolusInfo.bolusType,
                            uniquePumpId,
                            PumpType.IPELE,
                            getPumpSerialForSync()
                        )
                        logUtils.i("IPELE_PLUGIN  deliverTreatment() force syncBolusWithPumpId after retries exhausted, psync:$psync")
                    }
                }
                if (ipeleService.isConnected) {
                    ipeleService.updataStatus()
                    notificationManager.post(
                        NotificationId.IPELE_BOLUS_DELIVERED,
                        rh.gs(R.string.inject_ok),
                        NotificationLevel.INFO,
                        60
                    )
                }
            }
        } else {
            result.success = false
            result.comment = rh.gs(R.string.commanderror)
            notificationManager.post(
                NotificationId.PUMP_WARNING,
                rh.gs(R.string.inject_error_with_noresponse),
                NotificationLevel.INFO,
                60
            )
        }
        ipelePump.isSuspended = false
        return result
    }

    override fun stopBolusDelivering() {
        aapsLogger.info(LTag.PUMP, "ipele do stopBolusDelivering() of Pump")
        logUtils.i("IPELE_PLUGIN do stopBolusDelivering() of Pump")
        resetNotifyFlag()
        ipeleService.stopBolusDelivering()
    }

    override suspend fun setTempBasalAbsolute(
        absoluteRate: Double,
        durationInMinutes: Int,
        enforceNew: Boolean,
        tbrType: PumpSync.TemporaryBasalType
    ): PumpEnactResult {
        aapsLogger.info(LTag.PUMP, "ipele do setTempBasalAbsolute() of Pump rate:$absoluteRate duration:$durationInMinutes")
        logUtils.i("IPELE_PLUGIN setTempBasalAbsolute() isTempBasalInProgress:${ipelePump.isTempBasalInProgress}   enforceNew:$enforceNew rate:$absoluteRate")
        val needStopTBR = enforceNew
        if (!waitNotBusy()) {
            val result = pumpEnactResultProvider()
            result.success = false
            result.comment = rh.gs(R.string.ble_busy_try_later)
            postBusyNotification()
            return result
        }

        resetNotifyFlag()
        ipeleService.setTempBasalAbsolute(absoluteRate, durationInMinutes, dateUtil.now())
        var result = pumpEnactResultProvider()
        var isSkip: Boolean = waitCommandEnactResult(Commands.TRIGGER_TEMPORARY_BASIC_VOLUME_INFUSION.name)
        var retryCount = 0
        val maxRetries = 3
        while (isSkip && retryCount < maxRetries) {
            retryCount++
            aapsLogger.info(LTag.PUMP, "ipele setTempBasalAbsolute isSkip=true, waiting 3s before retry $retryCount/$maxRetries...")
            logUtils.i("IPELE_PLUGIN setTempBasalAbsolute isSkip=true, waiting 3s before retry $retryCount/$maxRetries...")
            delay(3000)
            resetNotifyFlag()
            ipeleService.clearBeforeRetryCommand(Commands.TRIGGER_TEMPORARY_BASIC_VOLUME_INFUSION.name)
            ipeleService.setTempBasalAbsolute(absoluteRate, durationInMinutes, dateUtil.now())
            result = pumpEnactResultProvider()
            isSkip = waitCommandEnactResult(Commands.TRIGGER_TEMPORARY_BASIC_VOLUME_INFUSION.name)
        }
        aapsLogger.info(LTag.PUMP, "ipele do setTempBasalAbsolute notifyStatus is:$notifyStatus")
        logUtils.i("IPELE_PLUGIN do setTempBasalAbsolute notifyStatus is:$notifyStatus")

        if (notifyStatus == 1 && notifyCmd?.name == Commands.TRIGGER_TEMPORARY_BASIC_VOLUME_INFUSION.name) {
            ipelePump.tempBasalRate = absoluteRate
            result.success = true
            result.enacted = true
            result.comment = rh.gs(app.aaps.core.ui.R.string.ok)
            notificationManager.post(
                NotificationId.IPELE_TEMP_BASAL_SET,
                rh.gs(R.string.temp_inject_ok),
                NotificationLevel.INFO,
                60
            )
            val timestamp = dateUtil.now()
            val uniquePumpId = timestamp * 10 + System.nanoTime() % 10
            ipelePump.setLastTempBasalPumpId(uniquePumpId)
            val sync = pumpSync.syncTemporaryBasalWithPumpId(
                timestamp,
                PumpRate(absoluteRate),
                (durationInMinutes * 60 * 1000).toLong(),
                true,
                tbrType,
                uniquePumpId,
                PumpType.IPELE,
                getPumpSerialForSync()
            )
            logUtils.i("IPELE_PLUGIN setTempBasalAbsolute() syncTemporaryBasalWithPumpId:$sync")
        } else {
            logUtils.i("IPELE_PLUGIN do setTempBasalAbsolute Notify Error！")
            result.comment = rh.gs(R.string.commanderror)
        }
        return result
    }

    override suspend fun cancelTempBasal(enforceNew: Boolean): PumpEnactResult {
        aapsLogger.info(LTag.PUMP, "ipele do cancelTempBasal() of Pump")
        logUtils.i("IPELE_PLUGIN do cancelTempBasal() of Pump  enforceNew:$enforceNew")
        if (ipeleService.getCommandQueueIsOnRuning()) {
            logUtils.i("IPELE_PLUGIN do cancelTempBasal()  But CommandQueue is on Runing!")
            val idle = withTimeoutOrNull(20_000) {
                while (ipeleService.getCommandQueueIsOnRuning()) delay(100)
                true
            } ?: false
            if (!idle) {
                val result = pumpEnactResultProvider()
                result.success = false
                result.comment = rh.gs(R.string.ble_busy_try_later)
                postBusyNotification()
                return result
            }
        }

        resetNotifyFlag()
        ipeleService.cancelTempBasal(true)
        waitCommandEnactResult(Commands.CANCEL_TEMPORARY_BASIC_VOLUME_INFUSION.name)
        aapsLogger.info(LTag.PUMP, "ipele do cancelTempBasal notifyStatus is:$notifyStatus")
        logUtils.i("IPELE_PLUGIN do cancelTempBasal notifyStatus is:$notifyStatus")
        return if (notifyStatus == 1 && notifyCmd?.name == Commands.CANCEL_TEMPORARY_BASIC_VOLUME_INFUSION.name) {
            ipelePump.isTempBasalInProgress = false
            ipelePump.tempBasalRate = 0.0
            preferences.put(IpeleLongNonKey.LastBasalStart, 0L)
            val ts = dateUtil.now()
            val sync = pumpSync.syncStopTemporaryBasalWithPumpId(
                ts,
                ts,
                PumpType.IPELE,
                getPumpSerialForSync()
            )
            logUtils.i("IPELE_PLUGIN cancelTempBasal() syncStopTemporaryBasalWithPumpId:$sync timestamp:$ts")
            pumpEnactResultProvider()
                .success(true)
                .enacted(false)
                .isTempCancel(true)
                .comment(app.aaps.core.ui.R.string.ok)
        } else {
            logUtils.ie("IPELE_PLUGIN cancelTempBasal() cancelTempBasal failed")
            pumpEnactResultProvider()
                .success(false)
                .enacted(true)
                .isTempCancel(true)
                .comment(app.aaps.core.ui.R.string.canceling_tbr_failed)
        }
    }

    override suspend fun setTempBasalPercent(percent: Int, durationInMinutes: Int, enforceNew: Boolean, tbrType: PumpSync.TemporaryBasalType): PumpEnactResult {
        aapsLogger.info(LTag.PUMP, "ipele do setTempBasalPercent() of Pump")
        logUtils.i("IPELE_PLUGIN setTempBasalPercent() isTempBasalInProgress:${ipelePump.isTempBasalInProgress}   enforceNew:$enforceNew percent:$percent")
        return pumpEnactResultProvider()
    }

    override suspend fun setExtendedBolus(insulin: Double, durationInMinutes: Int): PumpEnactResult {
        aapsLogger.info(LTag.PUMP, "ipele do setExtendedBolus() of Pump")
        logUtils.i("IPELE_PLUGIN do setExtendedBolus() of Pump insulin:$insulin  durationInMinutes:$durationInMinutes")
        if (ipeleService.getCommandQueueIsOnRuning()) {
            logUtils.i("IPELE_PLUGIN do setExtendedBolus()  But CommandQueue is on Runing!")
            val idle = withTimeoutOrNull(20_000) {
                while (ipeleService.getCommandQueueIsOnRuning()) delay(100)
                true
            } ?: false
            if (!idle) {
                val result = pumpEnactResultProvider()
                result.success = false
                result.comment = rh.gs(R.string.ble_busy_try_later)
                postBusyNotification()
                return result
            }
        }
        val result = pumpEnactResultProvider()
        resetNotifyFlag()
        ipeleService.extendedBolus(insulin, durationInMinutes)
        waitCommandEnactResult(Commands.TRIGGER_PREPRANDIAL_DOSE_INFUSION.name)
        if (notifyStatus == 1 && notifyCmd?.name == Commands.TRIGGER_PREPRANDIAL_DOSE_INFUSION.name) {
            result.enacted = true
            result.success = true
            result.comment = rh.gs(app.aaps.core.ui.R.string.ok)
            result.isTempCancel = false
            result.isPercent = false
            logUtils.i("IPELE_PLUGIN setExtendedBolus: OK")
            val c = dateUtil.now()
            preferences.put(IpeleLongNonKey.ExtendedTime, c)
            ipelePump.setLastExtendsBolusPumpId(dateUtil.now())
            val timestamp = dateUtil.now()
            val uniquePumpId = timestamp * 10 + System.nanoTime() % 10
            val esync = pumpSync.syncExtendedBolusWithPumpId(
                timestamp,
                PumpRate(insulin),
                durationInMinutes * 60 * 1000L,
                false,
                uniquePumpId,
                PumpType.IPELE,
                getPumpSerialForSync()
            )
            logUtils.i("IPELE_PLUGIN setExtendedBolus: syncExtendedBolusWithPumpId:$esync")
        } else {
            result.enacted = false
            result.success = false
            result.comment = rh.gs(R.string.inject_error)
            logUtils.ie("IPELE_PLUGIN setExtendedBolus: failed")
        }
        return result
    }

    override suspend fun cancelExtendedBolus(): PumpEnactResult {
        aapsLogger.info(LTag.PUMP, "ipele do cancelExtendedBolus() of Pump")
        logUtils.i("IPELE_PLUGIN do cancelExtendedBolus() of Pump")
        if (ipeleService.getCommandQueueIsOnRuning()) {
            logUtils.i("IPELE_PLUGIN do cancelExtendedBolus()  But CommandQueue is on Runing!")
            val idle = withTimeoutOrNull(20_000) {
                while (ipeleService.getCommandQueueIsOnRuning()) delay(100)
                true
            } ?: false
            if (!idle) {
                val result = pumpEnactResultProvider()
                result.success = false
                result.comment = rh.gs(R.string.ble_busy_try_later)
                postBusyNotification()
                return result
            }
        }
        resetNotifyFlag()
        ipeleService.stopBolusDelivering()
        waitCommandEnactResult(Commands.CANCEL_PRE_MEAL_VOLUME_INFUSION.name)
        val result = pumpEnactResultProvider()
        if (notifyStatus == 1 && cmdStatus == 0 && notifyCmd?.name == Commands.CANCEL_PRE_MEAL_VOLUME_INFUSION.name) {
            result.enacted = true
            result.success = true
            result.comment = rh.gs(app.aaps.core.ui.R.string.ok)
            result.isTempCancel = false
            result.isPercent = false
            logUtils.i("IPELE_PLUGIN cancelExtendedBolus: OK")
            val end = dateUtil.now()
            val esync = pumpSync.syncStopExtendedBolusWithPumpId(
                end,
                end,
                PumpType.IPELE,
                getPumpSerialForSync()
            )
            logUtils.i("IPELE_PLUGIN cancelExtendedBolus: syncStopExtendedBolusWithPumpId:$esync timestamp:$end")
        } else {
            result.enacted = false
            result.success = false
            result.comment = rh.gs(app.aaps.core.ui.R.string.error)
            logUtils.ie("IPELE_PLUGIN cancelExtendedBolus: failed")
        }
        return result
    }

    override fun manufacturer(): ManufacturerType = ManufacturerType.Ipele

    override fun model(): PumpType = PumpType.IPELE

    override fun serialNumber(): String {
        val storedSerial = preferences.get(IpeleStringNonKey.IpeleName)
        if (storedSerial.isNotEmpty()) return storedSerial
        return ipelePump.serialNumber
    }

    override fun pumpSpecificShortStatus(veryShort: Boolean): String = ""

    override suspend fun loadTDDs(): PumpEnactResult {
        aapsLogger.info(LTag.PUMP, "ipele do loadTDDs() of Pump")
        return pumpEnactResultProvider()
    }

    override fun canHandleDST(): Boolean {
        aapsLogger.info(LTag.PUMP, "ipele do canHandleDST() of Pump")
        return false
    }

    override suspend fun timezoneOrDSTChanged(timeChangeType: TimeChangeType) {
        aapsLogger.info(LTag.PUMP, "ipele timezoneOrDSTChanged $timeChangeType")
    }

    fun clearEnvWhenNotifyStuck(reason: String) {
        logUtils.i("IPELE_PLUGIN do clearEnvWhenNotifyStuck() with reason:$reason")
        ipelePump.isSuspended = false
        ipelePump.isTempBasalInProgress = false
        ipeleService.clearEnvWhenNotifyStuck()
        resetNotifyFlag()
    }

    /** Removes the pairing (device name and address), used by the overview "unpair" action. */
    suspend fun unpair() {
        aapsLogger.info(LTag.PUMP, "ipele unpair")
        disconnect("unpair")
        preferences.put(IpeleStringNonKey.IpeleName, "")
        preferences.put(IpeleStringNonKey.IpeleAddr, "")
        mDeviceName = ""
        mDeviceAddress = ""
        ipelePump.serialNumber = ""
        ipelePump.reset()
        commandQueue.readStatus(rh.gs(app.aaps.core.ui.R.string.device_changed))
    }

    override fun clearAllTables() {
        ipeleHistoryDatabase.clearAllTables()
    }

    companion object {
        private const val BUSY_TIMEOUT_MS: Long = 25000 // 25秒超时阈值
    }
}
