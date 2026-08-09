package aam.netstat.internal.di

import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.ui.list.FilterPresets
import aam.netstat.internal.ui.list.PresetStore
import aam.netstat.internal.util.NetstatJson
import android.content.Context
import androidx.room.Room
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
    fun provideDatabase(context: Context): NetstatDatabase =
        Room.databaseBuilder(
            context.applicationContext,
            NetstatDatabase::class.java,
            "netstat-db",
        )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    @Singleton
    fun provideIoScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The SharedPreferences-backed presets; [PresetsController] holds the rules over them. */
    @Provides
    @Singleton
    fun providePresetStore(context: Context): PresetStore = FilterPresets(context)

    @Provides
    fun provideMoshi(): Moshi = NetstatJson.moshi
}
