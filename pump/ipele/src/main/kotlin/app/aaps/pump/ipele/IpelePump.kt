package app.aaps.pump.ipele

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.profile.Profile
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.ipele.keys.IpeleDoubleNonKey
import app.aaps.pump.ipele.keys.IpeleLongNonKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.math.BigDecimal
import java.util.Calendar
import kotlin.math.roundToLong

/**
 * Runtime state of the IPELE pump.
 *
 * The legacy plugin kept everything in plain fields read from the UI thread; the Compose UI now
 * observes the relevant values as [StateFlow]s.
 */
@SingleIn(AppScope::class)
@Inject
class IpelePump(
    private val aapsLogger: AAPSLogger,
    private val preferences: Preferences,
    private val dateUtil: DateUtil
) {

    var serialNumber = ""
    private var lastSettingsRead: Long = 0
    var readHistoryFrom: Long = 0
    var historyDoneReceived: Boolean = false
    var isSuspended = false

    var maxBolus = 0.0
    var maxBasal = 0.0
    var mDeviceAddress = ""
    var mDeviceName = ""
    var firmware = ""
    var apsActiveProfiles: Profile? = null
    var apsCurrentProfiles: HashMap<Int, BigDecimal> = HashMap()
    var pumpCurrentProfiles: HashMap<Int, BigDecimal> = HashMap()

    var pumpSuspended = false
    var dailyTotalUnits = 0.0
    var maxDailyTotalUnits = 0
    var bolusStep = 0.1
    var basalStep = 0.1
    var iob = 0.0

    var isTempBasalInProgress: Boolean = false
    var tempBasalRate = 0.0
    var infusionSwitch = 1

    var lastBolusAmountToBeDelivered = 0.0
    var lastDatetimeToBeDelivered: Long = 0
    var bolusStopped = false

    private val _lastConnection = MutableStateFlow(0L)
    val lastConnectionFlow: StateFlow<Long> = _lastConnection
    var lastConnection: Long
        get() = _lastConnection.value
        set(value) {
            _lastConnection.value = value
        }

    private val _batteryRemaining = MutableStateFlow<Int?>(null)
    val batteryRemainingFlow: StateFlow<Int?> = _batteryRemaining
    var batteryRemaining: Int
        get() = _batteryRemaining.value ?: 0
        set(value) {
            _batteryRemaining.value = value
        }

    private val _reservoirRemainingUnits = MutableStateFlow(0.0)
    val reservoirRemainingUnitsFlow: StateFlow<Double> = _reservoirRemainingUnits
    var reservoirRemainingUnits: Double
        get() = _reservoirRemainingUnits.value
        set(value) {
            _reservoirRemainingUnits.value = value
        }

    private val _lastBolusTime = MutableStateFlow<Long?>(null)
    val lastBolusTimeFlow: StateFlow<Long?> = _lastBolusTime
    var lastBolusTime: Long
        get() = _lastBolusTime.value ?: 0L
        set(value) {
            _lastBolusTime.value = if (value == 0L) null else value
        }

    private val _lastBolusAmount = MutableStateFlow<Double?>(null)
    val lastBolusAmountFlow: StateFlow<Double?> = _lastBolusAmount
    var lastBolusAmount: Double
        get() = _lastBolusAmount.value ?: 0.0
        set(value) {
            _lastBolusAmount.value = if (value == 0.0) null else value
        }

    fun basalRate(): Double = preferences.get(IpeleDoubleNonKey.CurrentPumpBasalRate)

    fun setBasalRate(rate: Double) {
        preferences.put(IpeleDoubleNonKey.CurrentPumpBasalRate, rate)
    }

    val lastBolusPumpId: Long get() = preferences.get(IpeleLongNonKey.LastBolusPumpId)
    val lastTempBasalPumpId: Long get() = preferences.get(IpeleLongNonKey.LastTempBasalPumpId)
    val lastCancelTempBasalPumpId: Long get() = preferences.get(IpeleLongNonKey.LastCancelTempBasalPumpId)
    val lastExtendsBolusPumpId: Long get() = preferences.get(IpeleLongNonKey.LastExtendsBolusPumpId)
    val lastCancelExtendsBolusPumpId: Long get() = preferences.get(IpeleLongNonKey.LastCancelExtendsBolusPumpId)

    fun setLastBolusPumpId(value: Long) {
        preferences.put(IpeleLongNonKey.LastBolusPumpId, value)
    }

    fun setLastTempBasalPumpId(value: Long) {
        preferences.put(IpeleLongNonKey.LastTempBasalPumpId, value)
    }

    fun setLastCancelTempBasalPumpId(value: Long) {
        preferences.put(IpeleLongNonKey.LastCancelTempBasalPumpId, value)
    }

    fun setLastExtendsBolusPumpId(value: Long) {
        preferences.put(IpeleLongNonKey.LastExtendsBolusPumpId, value)
    }

    fun setLastCancelExtendsBolusPumpId(value: Long) {
        preferences.put(IpeleLongNonKey.LastCancelExtendsBolusPumpId, value)
    }

    fun reset() {
        aapsLogger.debug(LTag.PUMP, "ipele Pump reset")
        lastConnection = 0
        lastSettingsRead = 0
        readHistoryFrom = 0
    }

    fun apsProfIsInited(): Boolean = apsActiveProfiles != null

    fun getCurrentTimeBasual(): Double {
        val profile = apsActiveProfiles
        if (profile != null) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val value = (100.0 * profile.getBasalTimeFromMidnight(hour * 60 * 60)).roundToLong() / 100.0 + 0.00001
            aapsLogger.debug(LTag.PUMP, "ipele Pump getCurrentTimeBasual $value")
            return value
        } else {
            aapsLogger.debug(LTag.PUMP, "ipele Pump getCurrentTimeBasual 空")
            return 0.00
        }
    }
}
