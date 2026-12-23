package app.aaps.pump.ipele.database

import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.Index
import app.aaps.core.ui.compose.pump.PumpHistoryRecord

const val TABLE_IPELE_HISTORY = "ipeleHistory"

@Entity(
    tableName = TABLE_IPELE_HISTORY,
    indices = [Index("code", "timestamp")],
    primaryKeys = ["code", "timestamp", "name"]
)
data class IpeleHistoryRecord(
    override var timestamp: Long,
    override var code: Byte = 0x0F,
    var name: String = "",
    override var value: Double = 0.0,
    override var bolusType: String = "None",
    override var stringValue: String = "",
    var duration: Long = 0,
    override var dailyBasal: Double = 0.0,
    override var dailyBolus: Double = 0.0,
    override var alarm: String = ""
) : PumpHistoryRecord {

    @get:Ignore
    override val durationMinutes: Int get() = (duration / 60_000L).toInt()
}
