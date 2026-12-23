package app.aaps.pump.ipele.keys

import app.aaps.core.keys.interfaces.DoubleNonPreferenceKey
import app.aaps.core.keys.interfaces.IntNonPreferenceKey
import app.aaps.core.keys.interfaces.LongNonPreferenceKey
import app.aaps.core.keys.interfaces.StringNonPreferenceKey

/**
 * Legacy IPELE preference keys.
 *
 * The key strings are deliberately kept byte-for-byte identical to the old plugin, so settings
 * written by the old app keep working after the upgrade (including the historical typo
 * `ipleleName`). Do not "fix" them.
 */
enum class IpeleStringNonKey(
    override val key: String,
    override val defaultValue: String,
    override val exportable: Boolean = false
) : StringNonPreferenceKey {

    IpeleName("ipleleName", ""),
    IpeleAddr("ipeleAddr", ""),
}

enum class IpeleDoubleNonKey(
    override val key: String,
    override val defaultValue: Double,
    override val exportable: Boolean = false
) : DoubleNonPreferenceKey {

    CurrentMaxBasal("currentMaxBasual", 0.0, exportable = true),
    CurrentMaxBolus("currentMaxBolus", 0.0, exportable = true),
    LastBolus("lastbolus", 0.0),
    LastTempBasalAbsoluteRate("lastTempBasualAbsoluteRate", 0.0),
    LastBasalAbsolute("lastBasualAbsolute", 0.0),
    CurrentPumpBasalRate("currentPumpBasalRate", 0.0),
}

enum class IpeleLongNonKey(
    override val key: String,
    override val defaultValue: Long,
    override val exportable: Boolean = false
) : LongNonPreferenceKey {

    ExtendedTime("extendedTime", 0L),
    LastBolusTime("lastbolustime", 0L),
    LastBasalStart("lastBasualStart", 0L),
    LastBasalDuration("lastBasualDuration", 0L),
    LastBolusPumpId("lastBolusPumpId", 0L),
    LastTempBasalPumpId("lastTempBasalPumpId", 0L),
    LastCancelTempBasalPumpId("lastCancelTempBasalPumpId", 0L),
    LastExtendsBolusPumpId("lastExtendsBolusPumpId", 0L),
    LastCancelExtendsBolusPumpId("lastCancelExtendsBolusPumpId", 0L),
}

enum class IpeleIntNonKey(
    override val key: String,
    override val defaultValue: Int,
    override val exportable: Boolean = false
) : IntNonPreferenceKey {

    LastBasalPercent("lastBasualPercent", 0),
}

