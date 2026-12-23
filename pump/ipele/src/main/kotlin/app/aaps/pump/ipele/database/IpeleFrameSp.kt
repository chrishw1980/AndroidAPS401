package app.aaps.pump.ipele.database

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.ipele.keys.IpeleDoubleNonKey
import app.aaps.pump.ipele.keys.IpeleIntNonKey
import app.aaps.pump.ipele.keys.IpeleLongNonKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Last bolus / last temp basal cache kept in preferences (legacy `IpeleFrameSp`).
 */
@SingleIn(AppScope::class)
@Inject
class IpeleFrameSp(
    private val preferences: Preferences,
    private val dateUtil: DateUtil,
    private val aapsLogger: AAPSLogger,
) {

    fun setLastBolus(bolus: Double) {
        preferences.put(IpeleDoubleNonKey.LastBolus, bolus)
    }

    fun lastBolus(): Double = preferences.get(IpeleDoubleNonKey.LastBolus)

    fun setLastBolusTime(time: Long) {
        preferences.put(IpeleLongNonKey.LastBolusTime, time)
    }

    fun lastBolusTime(): Long = preferences.get(IpeleLongNonKey.LastBolusTime)

    fun setLastTempBasualAbsoluteRate(absoluteRate: Double) {
        preferences.put(IpeleDoubleNonKey.LastTempBasalAbsoluteRate, absoluteRate)
    }

    fun setLastTempBasualStart(start: Long) {
        preferences.put(IpeleLongNonKey.LastBasalStart, start)
    }

    fun setLastTempBasualDuration(duration: Long) {
        preferences.put(IpeleLongNonKey.LastBasalDuration, duration)
    }

    fun setLastTempBasualPercent(percent: Int) {
        preferences.put(IpeleIntNonKey.LastBasalPercent, percent)
    }

    fun setLastTempBasualAbsolute(absolute: Double) {
        preferences.put(IpeleDoubleNonKey.LastBasalAbsolute, absolute)
    }

    fun temporaryBasalToString(): String {
        val lastBasalStart = preferences.get(IpeleLongNonKey.LastBasalStart)
        val lastBasalDuration = preferences.get(IpeleLongNonKey.LastBasalDuration) * 60 * 1000
        val lastBasalAbsolute = preferences.get(IpeleDoubleNonKey.LastBasalAbsolute)
        val now = dateUtil.now()
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp lastBasualStart:$lastBasalStart")
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp lastBasualDuration:$lastBasalDuration")
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp lastBasualAbsolute:$lastBasalAbsolute")
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp now:$now")
        return if (lastBasalStart != 0L && now in lastBasalStart..lastBasalStart + lastBasalDuration) {
            val passedMin = ((min(now, lastBasalStart + lastBasalDuration) - lastBasalStart) / 60.0 / 1000).roundToInt()
            lastBasalAbsolute.toString() + " @" +
                dateUtil.timeString(lastBasalStart) +
                " " + passedMin + "/" + T.msecs(lastBasalDuration).mins() + "'"
        } else {
            ""
        }
    }

    fun baseBasalRate(): Double {
        val lastTempBasualAbsoluteRate = preferences.get(IpeleDoubleNonKey.LastTempBasalAbsoluteRate)
        val lastBasalStart = preferences.get(IpeleLongNonKey.LastBasalStart)
        val lastBasalDuration = preferences.get(IpeleLongNonKey.LastBasalDuration) * 60 * 1000
        val lastBasalPercent = preferences.get(IpeleIntNonKey.LastBasalPercent)
        val now = dateUtil.now()
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp lastTempBasualAbsoluteRate:$lastTempBasualAbsoluteRate")
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp lastBasualStart:$lastBasalStart")
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp lastBasualDuration:$lastBasalDuration")
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp lastBasualPercent:$lastBasalPercent")
        aapsLogger.info(LTag.PUMP, "ipele IpeleFrameSp now:$now")
        return if (lastBasalStart != 0L && now in lastBasalStart..lastBasalStart + lastBasalDuration) {
            if (lastTempBasualAbsoluteRate < 0.01) 0.0 else lastTempBasualAbsoluteRate
        } else {
            val value = preferences.get(IpeleDoubleNonKey.CurrentPumpBasalRate)
            aapsLogger.debug(LTag.PUMP, "ipele Pump getCurrentTimeBasual $value")
            value
        }
    }

    fun lastTempBasual(): String = temporaryBasalToString()
}
