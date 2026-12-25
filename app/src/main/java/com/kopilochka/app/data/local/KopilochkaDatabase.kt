package com.kopilochka.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.local.dao.CategoryDao
import com.kopilochka.app.data.local.dao.CategoryRuleDao
import com.kopilochka.app.data.local.dao.CounterpartyDao
import com.kopilochka.app.data.local.dao.ExchangeRateDao
import com.kopilochka.app.data.local.dao.ParserRuleDao
import com.kopilochka.app.data.local.dao.RawNotificationDao
import com.kopilochka.app.data.local.dao.TransactionDao
import com.kopilochka.app.data.local.dao.TransactionRuleDao
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.CounterpartyEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.local.entity.TransactionRuleEntity

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        CategoryRuleEntity::class,
        ParserRuleEntity::class,
        RawNotificationEntity::class,
        TransactionEntity::class,
        ExchangeRateEntity::class,
        CounterpartyEntity::class,
        TransactionRuleEntity::class
    ],
    version = 3,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class KopilochkaDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun categoryRuleDao(): CategoryRuleDao
    abstract fun parserRuleDao(): ParserRuleDao
    abstract fun rawNotificationDao(): RawNotificationDao
    abstract fun transactionDao(): TransactionDao
    abstract fun exchangeRateDao(): ExchangeRateDao
    abstract fun counterpartyDao(): CounterpartyDao
    abstract fun transactionRuleDao(): TransactionRuleDao

    companion object {
        const val DATABASE_NAME = "kopilochka.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE raw_notifications ADD COLUMN suggestedType TEXT")
                db.execSQL("ALTER TABLE raw_notifications ADD COLUMN suggestedAmount TEXT")
                db.execSQL("ALTER TABLE raw_notifications ADD COLUMN suggestedCurrency TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN counterpartyAccount TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `counterparties` (
                        `id` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `accountNumber` TEXT,
                        `matchKeyword` TEXT,
                        `defaultCategoryId` TEXT,
                        `defaultType` TEXT,
                        `note` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_counterparties_accountNumber` ON `counterparties` (`accountNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_counterparties_deletedAt` ON `counterparties` (`deletedAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transaction_rules` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `textContains` TEXT,
                        `counterpartyAccount` TEXT,
                        `sourceAccountId` TEXT,
                        `matchType` TEXT,
                        `minAmount` TEXT,
                        `maxAmount` TEXT,
                        `currency` TEXT,
                        `useRegex` INTEGER NOT NULL,
                        `actionIgnore` INTEGER NOT NULL,
                        `setMerchant` TEXT,
                        `setCategoryId` TEXT,
                        `setType` TEXT,
                        `priority` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transaction_rules_priority` ON `transaction_rules` (`priority`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transaction_rules_deletedAt` ON `transaction_rules` (`deletedAt`)")
            }
        }
    }
}
