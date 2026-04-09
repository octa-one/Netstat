package aam.netstat.internal.di

import aam.netstat.internal.data.db.NetstatDatabase
import android.content.Context
import com.squareup.moshi.Moshi
import dagger.Module
import dagger.Provides
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
internal object NetstatModule {

    @Provides
    @Singleton
    fun provideDatabase(context: Context): NetstatDatabase = NetstatDatabase.getInstance(context)

    @Provides
    @Singleton
    fun provideIoScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides
    @Singleton
    fun provideMoshi(): Moshi = Moshi.Builder().build()
}
