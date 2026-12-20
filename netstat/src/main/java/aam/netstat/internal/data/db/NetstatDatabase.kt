package aam.netstat.internal.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        EntryEntity::class,
        HttpRequestEntity::class,
        HttpResponseEntity::class,
        TransactionTagEntity::class,
        TransactionTimingEntity::class,
        TransactionSearchContent::class,
    ],
    version = 16,
    exportSchema = false,
)
internal abstract class NetstatDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
}
