@file:UseSerializers(BigDecimalSerializer::class)

package com.kopilochka.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kopilochka.app.domain.model.AccentPreset
import com.kopilochka.app.domain.model.AppThemeMode
import com.kopilochka.app.domain.model.BigDecimalSerializer
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.FiatRateSource
import com.kopilochka.app.domain.model.RateCalculationMode
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.domain.model.UsdtUsdMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kopilochka_prefs"
)

@Serializable
data class UserPreferences(
    val displayCurrency: DisplayCurrency = DisplayCurrency.VND,
    val rateMode: RateCalculationMode = RateCalculationMode.AT_TRANSACTION_TIME,
    val vndRateSource: FiatRateSource = FiatRateSource.P2P,
    val rubRateSource: FiatRateSource = FiatRateSource.P2P,
    val usdtUsdMode: UsdtUsdMode = UsdtUsdMode.FIXED_ONE,
    val vndSpreadPercent: Double = 0.0,
    val rubSpreadPercent: Double = 0.0,
    val manualUsdtToVnd: BigDecimal = BigDecimal("26300"),
    val manualUsdtToRub: BigDecimal = BigDecimal("83.5"),
    val autoSyncIntervalMinutes: Int = 60,
    val extraTrackedPackages: Set<String> = emptySet(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val accentPreset: AccentPreset = AccentPreset.EMERALD,
    val useDynamicColor: Boolean = false,
    val feedTypeFilter: TransactionType? = null
)

interface UserPreferencesSource {
    suspend fun current(): UserPreferences
}

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) : UserPreferencesSource {
    private object Keys {
        val DISPLAY_CURRENCY = stringPreferencesKey("display_currency")
        val RATE_MODE = stringPreferencesKey("rate_mode")
        val VND_RATE_SOURCE = stringPreferencesKey("vnd_rate_source")
        val RUB_RATE_SOURCE = stringPreferencesKey("rub_rate_source")
        val USDT_USD_MODE = stringPreferencesKey("usdt_usd_mode")
        val VND_SPREAD_PERCENT = doublePreferencesKey("vnd_spread_percent")
        val RUB_SPREAD_PERCENT = doublePreferencesKey("rub_spread_percent")
        val MANUAL_USDT_TO_VND = stringPreferencesKey("manual_usdt_to_vnd")
        val MANUAL_USDT_TO_RUB = stringPreferencesKey("manual_usdt_to_rub")
        val AUTO_SYNC_INTERVAL = intPreferencesKey("auto_sync_interval_minutes")
        val EXTRA_TRACKED_PACKAGES = stringSetPreferencesKey("extra_tracked_packages")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val FEED_TYPE_FILTER = stringPreferencesKey("feed_type_filter")
    }

    val preferences: Flow<UserPreferences> = context.userPreferencesDataStore.data.map { prefs ->
        UserPreferences(
            displayCurrency = prefs[Keys.DISPLAY_CURRENCY]?.let {
                runCatching { DisplayCurrency.valueOf(it) }.getOrNull()
            } ?: DisplayCurrency.VND,
            rateMode = prefs[Keys.RATE_MODE]?.let {
                runCatching { RateCalculationMode.valueOf(it) }.getOrNull()
            } ?: RateCalculationMode.AT_TRANSACTION_TIME,
            vndRateSource = prefs[Keys.VND_RATE_SOURCE]?.let {
                runCatching { FiatRateSource.valueOf(it) }.getOrNull()
            } ?: FiatRateSource.P2P,
            rubRateSource = prefs[Keys.RUB_RATE_SOURCE]?.let {
                runCatching { FiatRateSource.valueOf(it) }.getOrNull()
            } ?: FiatRateSource.P2P,
            usdtUsdMode = prefs[Keys.USDT_USD_MODE]?.let {
                runCatching { UsdtUsdMode.valueOf(it) }.getOrNull()
            } ?: UsdtUsdMode.FIXED_ONE,
            vndSpreadPercent = prefs[Keys.VND_SPREAD_PERCENT] ?: 0.0,
            rubSpreadPercent = prefs[Keys.RUB_SPREAD_PERCENT] ?: 0.0,
            manualUsdtToVnd = prefs[Keys.MANUAL_USDT_TO_VND]?.let {
                runCatching { BigDecimal(it) }.getOrNull()
            } ?: BigDecimal("26300"),
            manualUsdtToRub = prefs[Keys.MANUAL_USDT_TO_RUB]?.let {
                runCatching { BigDecimal(it) }.getOrNull()
            } ?: BigDecimal("83.5"),
            autoSyncIntervalMinutes = prefs[Keys.AUTO_SYNC_INTERVAL] ?: 60,
            extraTrackedPackages = prefs[Keys.EXTRA_TRACKED_PACKAGES] ?: emptySet(),
            themeMode = prefs[Keys.THEME_MODE]?.let {
                runCatching { AppThemeMode.valueOf(it) }.getOrNull()
            } ?: AppThemeMode.SYSTEM,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let {
                runCatching { AccentPreset.valueOf(it) }.getOrNull()
            } ?: AccentPreset.EMERALD,
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
            feedTypeFilter = prefs[Keys.FEED_TYPE_FILTER]?.let {
                runCatching { TransactionType.valueOf(it) }.getOrNull()
            }
        )
    }

    override suspend fun current(): UserPreferences = preferences.first()

    suspend fun restorePreferences(prefs: UserPreferences) {
        context.userPreferencesDataStore.edit {
            it[Keys.DISPLAY_CURRENCY] = prefs.displayCurrency.name
            it[Keys.RATE_MODE] = prefs.rateMode.name
            it[Keys.VND_RATE_SOURCE] = prefs.vndRateSource.name
            it[Keys.RUB_RATE_SOURCE] = prefs.rubRateSource.name
            it[Keys.USDT_USD_MODE] = prefs.usdtUsdMode.name
            it[Keys.VND_SPREAD_PERCENT] = prefs.vndSpreadPercent
            it[Keys.RUB_SPREAD_PERCENT] = prefs.rubSpreadPercent
            it[Keys.MANUAL_USDT_TO_VND] = prefs.manualUsdtToVnd.toPlainString()
            it[Keys.MANUAL_USDT_TO_RUB] = prefs.manualUsdtToRub.toPlainString()
            it[Keys.AUTO_SYNC_INTERVAL] = prefs.autoSyncIntervalMinutes.coerceAtLeast(15)
            it[Keys.EXTRA_TRACKED_PACKAGES] = prefs.extraTrackedPackages
            it[Keys.THEME_MODE] = prefs.themeMode.name
            it[Keys.ACCENT_PRESET] = prefs.accentPreset.name
            it[Keys.USE_DYNAMIC_COLOR] = prefs.useDynamicColor
            if (prefs.feedTypeFilter != null) {
                it[Keys.FEED_TYPE_FILTER] = prefs.feedTypeFilter.name
            } else {
                it.remove(Keys.FEED_TYPE_FILTER)
            }
        }
    }

    suspend fun setDisplayCurrency(currency: DisplayCurrency) {
        context.userPreferencesDataStore.edit { it[Keys.DISPLAY_CURRENCY] = currency.name }
    }

    suspend fun setRateMode(mode: RateCalculationMode) {
        context.userPreferencesDataStore.edit { it[Keys.RATE_MODE] = mode.name }
    }

    suspend fun setVndRateSource(source: FiatRateSource) {
        context.userPreferencesDataStore.edit { it[Keys.VND_RATE_SOURCE] = source.name }
    }

    suspend fun setRubRateSource(source: FiatRateSource) {
        context.userPreferencesDataStore.edit { it[Keys.RUB_RATE_SOURCE] = source.name }
    }

    suspend fun setUsdtUsdMode(mode: UsdtUsdMode) {
        context.userPreferencesDataStore.edit { it[Keys.USDT_USD_MODE] = mode.name }
    }

    suspend fun setVndSpreadPercent(percent: Double) {
        context.userPreferencesDataStore.edit { it[Keys.VND_SPREAD_PERCENT] = percent }
    }

    suspend fun setRubSpreadPercent(percent: Double) {
        context.userPreferencesDataStore.edit { it[Keys.RUB_SPREAD_PERCENT] = percent }
    }

    suspend fun setManualUsdtToVnd(value: BigDecimal) {
        context.userPreferencesDataStore.edit { it[Keys.MANUAL_USDT_TO_VND] = value.toPlainString() }
    }

    suspend fun setManualUsdtToRub(value: BigDecimal) {
        context.userPreferencesDataStore.edit { it[Keys.MANUAL_USDT_TO_RUB] = value.toPlainString() }
    }

    suspend fun setAutoSyncIntervalMinutes(minutes: Int) {
        context.userPreferencesDataStore.edit { it[Keys.AUTO_SYNC_INTERVAL] = minutes }
    }

    suspend fun setExtraTrackedPackages(packages: Set<String>) {
        context.userPreferencesDataStore.edit { it[Keys.EXTRA_TRACKED_PACKAGES] = packages }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.userPreferencesDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.userPreferencesDataStore.edit {
            it[Keys.ACCENT_PRESET] = preset.name
            it[Keys.USE_DYNAMIC_COLOR] = false
        }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.userPreferencesDataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setFeedTypeFilter(type: TransactionType?) {
        context.userPreferencesDataStore.edit {
            if (type != null) {
                it[Keys.FEED_TYPE_FILTER] = type.name
            } else {
                it.remove(Keys.FEED_TYPE_FILTER)
            }
        }
    }
}
