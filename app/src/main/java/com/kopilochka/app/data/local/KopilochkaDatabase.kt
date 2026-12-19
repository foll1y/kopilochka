package com.kopilochka.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.local.dao.CategoryDao
import com.kopilochka.app.data.local.dao.CategoryRuleDao
import com.kopilochka.app.data.local.dao.ExchangeRateDao
import com.kopilochka.app.data.local.dao.ParserRuleDao
import com.kopilochka.app.data.local.dao.RawNotificationDao
import com.kopilochka.app.data.local.dao.TransactionDao
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.CategoryRuleEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.ParserRuleEntity
import com.kopilochka.app.data.local.entity.RawNotificationEntity
import com.kopilochka.app.data.local.entity.TransactionEntity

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
        ExchangeRateEntity::class
    ],
    version = 2,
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

    companion object {
        const val DATABASE_NAME = "kopilochka.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE raw_notifications ADD COLUMN suggestedType TEXT")
                db.execSQL("ALTER TABLE raw_notifications ADD COLUMN suggestedAmount TEXT")
                db.execSQL("ALTER TABLE raw_notifications ADD COLUMN suggestedCurrency TEXT")
            }
        }
    }
}
