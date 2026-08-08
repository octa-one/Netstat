package aam.netstat.internal.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TransactionEntity::class,
        HttpRequestEntity::class,
        HttpResponseEntity::class,
        TransactionTagEntity::class,
        TransactionTimingEntity::class,
        TransactionSearchContent::class,
        TransactionSearchFts::class,
        WebSocketFrameEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
internal abstract class NetstatDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao

    companion object {
        @Volatile
        private var instance: NetstatDatabase? = null

        fun getInstance(context: Context): NetstatDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NetstatDatabase::class.java,
                    "netstat-db",
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
