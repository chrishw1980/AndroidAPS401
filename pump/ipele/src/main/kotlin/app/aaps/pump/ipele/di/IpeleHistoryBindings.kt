package app.aaps.pump.ipele.di

import android.content.Context
import app.aaps.pump.ipele.database.IpeleHistoryDatabase
import app.aaps.pump.ipele.database.IpeleHistoryRecordDao
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** The IPELE history database, owned here in `:app`. */
@ContributesTo(AppScope::class)
@BindingContainer
object IpeleHistoryBindings {

    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabase(context: Context): IpeleHistoryDatabase = IpeleHistoryDatabase.build(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideHistoryRecordDao(ipeleHistoryDatabase: IpeleHistoryDatabase): IpeleHistoryRecordDao =
        ipeleHistoryDatabase.historyRecordDao()
}
