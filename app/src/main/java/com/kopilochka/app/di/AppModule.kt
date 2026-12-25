package com.kopilochka.app.di

import android.content.Context
import androidx.room.Room
import com.kopilochka.app.data.local.DatabaseSeeder
import com.kopilochka.app.data.local.KopilochkaDatabase
import com.kopilochka.app.data.local.RoomTransactionRunner
import com.kopilochka.app.data.local.SeedEnsure
import com.kopilochka.app.data.local.TransactionRunner
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.local.dao.CategoryDao
import com.kopilochka.app.data.local.dao.CategoryRuleDao
import com.kopilochka.app.data.local.dao.CounterpartyDao
import com.kopilochka.app.data.local.dao.ExchangeRateDao
import com.kopilochka.app.data.local.dao.ParserRuleDao
import com.kopilochka.app.data.local.dao.RawNotificationDao
import com.kopilochka.app.data.local.dao.TransactionDao
import com.kopilochka.app.data.local.dao.TransactionRuleDao
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.data.preferences.UserPreferencesSource
import com.kopilochka.app.data.remote.ExchangeRateApi
import com.kopilochka.app.data.remote.ExchangeRateApiClient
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
            .addMigrations(
                KopilochkaDatabase.MIGRATION_1_2,
                KopilochkaDatabase.MIGRATION_2_3
            )
            .build()
    }

    @Provides
    @Singleton
    fun provideTransactionRunner(db: KopilochkaDatabase): TransactionRunner =
        RoomTransactionRunner(db)

    @Provides
    @Singleton
    fun provideSeedEnsure(seeder: DatabaseSeeder): SeedEnsure = seeder

    @Provides
    @Singleton
    fun provideExchangeRateApi(client: ExchangeRateApiClient): ExchangeRateApi = client

    @Provides
    @Singleton
    fun provideUserPreferencesSource(repo: UserPreferencesRepository): UserPreferencesSource = repo

    @Provides fun provideAccountDao(db: KopilochkaDatabase): AccountDao = db.accountDao()
    @Provides fun provideCategoryDao(db: KopilochkaDatabase): CategoryDao = db.categoryDao()
    @Provides fun provideCategoryRuleDao(db: KopilochkaDatabase): CategoryRuleDao = db.categoryRuleDao()
    @Provides fun provideParserRuleDao(db: KopilochkaDatabase): ParserRuleDao = db.parserRuleDao()
    @Provides fun provideRawNotificationDao(db: KopilochkaDatabase): RawNotificationDao = db.rawNotificationDao()
    @Provides fun provideTransactionDao(db: KopilochkaDatabase): TransactionDao = db.transactionDao()
    @Provides fun provideExchangeRateDao(db: KopilochkaDatabase): ExchangeRateDao = db.exchangeRateDao()
    @Provides fun provideCounterpartyDao(db: KopilochkaDatabase): CounterpartyDao = db.counterpartyDao()
    @Provides fun provideTransactionRuleDao(db: KopilochkaDatabase): TransactionRuleDao = db.transactionRuleDao()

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
