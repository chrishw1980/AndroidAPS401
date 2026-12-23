package app.aaps.pump.ipele

/**
 * History record codes stored in `ipeleHistory.code`.
 * Same numeric values as the Dana record types the legacy history activity used, so existing rows match.
 */
object IpeleRecordTypes {

    const val RECORD_TYPE_BOLUS: Byte = 0x01
    const val RECORD_TYPE_DAILY: Byte = 0x02
    const val RECORD_TYPE_ALARM: Byte = 0x05
    const val RECORD_TYPE_BASALHOUR: Byte = 0x0C
    const val RECORD_TYPE_TEMP_BASAL: Byte = 0x14
}
