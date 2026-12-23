package app.aaps.pump.ipele.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface IpeleHistoryRecordDao {

    @Query("SELECT * FROM $TABLE_IPELE_HISTORY WHERE timestamp <= :timestamp AND code = :type AND name = :name ORDER BY timestamp DESC")
    suspend fun allFromByType(timestamp: Long, type: Byte, name: String): List<IpeleHistoryRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrReplace(record: IpeleHistoryRecord)

    @Query("DELETE FROM $TABLE_IPELE_HISTORY WHERE code = :type AND name = :name")
    suspend fun deleteByTypeAndName(type: Byte, name: String)
}
