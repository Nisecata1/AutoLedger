package com.autoledger.app.data.db

import androidx.room.migration.Migration

/**
 * Registry for explicit, non-destructive Room schema migrations.
 *
 * ZERO-DATA-LOSS RULE:
 * 1. Never call `.fallbackToDestructiveMigration()` on AppDatabase.
 * 2. Whenever `@Database(version = N)` is incremented, add `MIGRATION_(N-1)_N` here
 *    so existing user transactions, accounts, categories, and custom rules are preserved.
 * 3. Keep exported schema JSON files under `app/schemas/` tracked in git.
 */
object DatabaseMigrations {
    val ALL_MIGRATIONS: Array<Migration> = emptyArray()
}
