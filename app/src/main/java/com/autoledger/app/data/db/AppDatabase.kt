package com.autoledger.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        RawEventEntity::class,
        ParsingRuleEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun rawEventDao(): RawEventDao
    abstract fun parsingRuleDao(): ParsingRuleDao

    suspend fun seedDefaultsIfNeeded() {
        if (accountDao().count() == 0) {
            accountDao().upsertAll(DefaultSeedData.accounts)
        }
        if (categoryDao().count() == 0) {
            categoryDao().upsertAll(DefaultSeedData.categories)
        }
        if (parsingRuleDao().count() == 0) {
            parsingRuleDao().upsertAll(DefaultSeedData.parsingRules)
        }
    }

    companion object {
        private const val DB_NAME = "auto_ledger.db"

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
                    .build().also { instance = it }
            }
        }
    }
}
