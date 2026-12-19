package com.kopilochka.app.di

import android.content.Context
import androidx.room.Room
import com.kopilochka.app.data.local.KopilochkaDatabase
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.local.dao.CategoryDao
import com.kopilochka.app.data.local.dao.CategoryRuleDao
import com.kopilochka.app.data.local.dao.ExchangeRateDao
import com.kopilochka.app.data.local.dao.ParserRuleDao
import com.kopilochka.app.data.local.dao.RawNotificationDao
import com.kopilochka.app.data.local.dao.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KopilochkaDatabase {
        return Room.databaseBuilder(
            context,
            KopilochkaDatabase::class.java,
            KopilochkaDatabase.DATABASE_NAME
        )
            .addMigrations(KopilochkaDatabase.MIGRATION_1_2)
            .build()
    }

    @Provides fun provideAccountDao(db: KopilochkaDatabase): AccountDao = db.accountDao()
    @Provides fun provideCategoryDao(db: KopilochkaDatabase): CategoryDao = db.categoryDao()
    @Provides fun provideCategoryRuleDao(db: KopilochkaDatabase): CategoryRuleDao = db.categoryRuleDao()
    @Provides fun provideParserRuleDao(db: KopilochkaDatabase): ParserRuleDao = db.parserRuleDao()
    @Provides fun provideRawNotificationDao(db: KopilochkaDatabase): RawNotificationDao = db.rawNotificationDao()
    @Provides fun provideTransactionDao(db: KopilochkaDatabase): TransactionDao = db.transactionDao()
    @Provides fun provideExchangeRateDao(db: KopilochkaDatabase): ExchangeRateDao = db.exchangeRateDao()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideJson(): Json {
        return Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }
    }
}
