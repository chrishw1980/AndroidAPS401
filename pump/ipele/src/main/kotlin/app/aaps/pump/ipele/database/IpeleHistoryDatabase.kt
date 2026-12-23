package app.aaps.pump.ipele.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [IpeleHistoryRecord::class],
    exportSchema = true,
    version = IpeleHistoryDatabase.VERSION
)
abstract class IpeleHistoryDatabase : RoomDatabase() {

    abstract fun historyRecordDao(): IpeleHistoryRecordDao

    companion object {

        const val VERSION = 1

        fun build(context: Context) =
            Room.databaseBuilder(
                context.applicationContext,
                IpeleHistoryDatabase::class.java,
                "ipele_database.db"
            )
                .fallbackToDestructiveMigration(false)
                .build()
    }
}
