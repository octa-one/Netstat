package aam.netstat.internal.di

import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.mock.MockStore
import aam.netstat.internal.ui.list.FilterPresets
import aam.netstat.internal.ui.list.PresetStore
import aam.netstat.internal.util.NetstatJson
import android.content.Context
import android.util.Log
import androidx.room.Room
import com.squareup.moshi.Moshi
import dagger.Module
import dagger.Provides
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import javax.inject.Singleton

@Module
internal object NetstatModule {

    @Provides
    @Singleton
    fun provideDatabase(context: Context): NetstatDatabase =
        Room.databaseBuilder(
            context.applicationContext,
            NetstatDatabase::class.java,
            "netstat-db",
        )
            .fallbackToDestructiveMigration(dropAllTables = true)
            // Netstat.init runs in every process of the app, and a connection is as likely to live
            // in a `:service` process as in the one showing the inspector. Without this a list open
            // in one process never hears about another's writes.
            .enableMultiInstanceInvalidation()
            .build()

    @Provides
    @Singleton
    fun provideIoScope(): CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            // Without a handler an exception in any capture coroutine is the app's crash.
            CoroutineExceptionHandler { _, error -> Log.w("Netstat", "A capture task failed", error) },
    )

    /** The SharedPreferences-backed presets; [PresetsController] holds the rules over them. */
    @Provides
    @Singleton
    fun providePresetStore(context: Context): PresetStore = FilterPresets(context)

    @Provides
    @Singleton
    fun provideMockStore(context: Context): MockStore = MockStore(File(context.filesDir, "netstat_mocks.json"))

    @Provides
    fun provideMoshi(): Moshi = NetstatJson.moshi
}
