package com.kopilochka.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import com.kopilochka.app.domain.model.AccentPreset
import com.kopilochka.app.domain.model.AppThemeMode

@Immutable
data class KopilochkaColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val divider: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val income: Color,
    val expense: Color,
    val transfer: Color,
    val warnSoft: Color,
    val warnText: Color,
    val grid: Color,
    val isDark: Boolean
)

private data class AccentTokens(
    val accent: Color,
    val soft: Color,
    val onAccent: Color
)

private fun accentTokensFor(preset: AccentPreset, isDark: Boolean): AccentTokens {
    return if (isDark) {
        when (preset) {
            AccentPreset.EMERALD -> AccentTokens(Color(0xFF10B981), Color(0x2610B981), Color(0xFF042419))
            AccentPreset.VIOLET -> AccentTokens(Color(0xFF8B5CF6), Color(0x2E8B5CF6), Color(0xFFFFFFFF))
            AccentPreset.SKY -> AccentTokens(Color(0xFF38BDF8), Color(0x2938BDF8), Color(0xFF052236))
            AccentPreset.AMBER -> AccentTokens(Color(0xFFF59E0B), Color(0x29F59E0B), Color(0xFF2B1800))
            AccentPreset.ROSE -> AccentTokens(Color(0xFFFB7185), Color(0x2BFB7185), Color(0xFF2C0710))
            AccentPreset.MONO -> AccentTokens(Color(0xFFE2E8F0), Color(0x21E2E8F0), Color(0xFF0E1116))
        }
    } else {
        when (preset) {
            AccentPreset.EMERALD -> AccentTokens(Color(0xFF0F766E), Color(0x1C0F766E), Color(0xFFFFFFFF))
            AccentPreset.VIOLET -> AccentTokens(Color(0xFF6D28D9), Color(0x1C6D28D9), Color(0xFFFFFFFF))
            AccentPreset.SKY -> AccentTokens(Color(0xFF0284C7), Color(0x1C0284C7), Color(0xFFFFFFFF))
            AccentPreset.AMBER -> AccentTokens(Color(0xFFD97706), Color(0x1FD97706), Color(0xFFFFFFFF))
            AccentPreset.ROSE -> AccentTokens(Color(0xFFE11D48), Color(0x1AE11D48), Color(0xFFFFFFFF))
            AccentPreset.MONO -> AccentTokens(Color(0xFF18181B), Color(0x1718181B), Color(0xFFFFFFFF))
        }
    }
}

val LocalKopilochkaColors = staticCompositionLocalOf {
    KopilochkaColors(
        bg = Color(0xFF0E1116),
        surface = Color(0xFF161B22),
        surface2 = Color(0xFF1E2530),
        divider = Color(0xFF242B36),
        text = Color(0xFFF1F5F9),
        muted = Color(0xFF8B949E),
        accent = Color(0xFF10B981),
        accentSoft = Color(0x2610B981),
        onAccent = Color(0xFF042419),
        income = Color(0xFF10B981),
        expense = Color(0xFFF87171),
        transfer = Color(0xFF38BDF8),
        warnSoft = Color(0x24F59E0B),
        warnText = Color(0xFFFBBF24),
        grid = Color(0x2E8B949E),
        isDark = true
    )
}

val TabularStyle = TextStyle(fontFeatureSettings = "tnum")

// Backwards-compatible aliases used by existing screens
val IncomeColor = Color(0xFF10B981)
val ExpenseColor = Color(0xFFF87171)
val TransferColor = Color(0xFF38BDF8)

object KopilochkaTheme {
    val colors: KopilochkaColors
        @Composable
        @ReadOnlyComposable
        get() = LocalKopilochkaColors.current
}

@Composable
fun KopilochkaTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    accentPreset: AccentPreset = AccentPreset.EMERALD,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val context = LocalContext.current
    val dynamicAvailable = useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = if (dynamicAvailable) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        val acc = accentTokensFor(accentPreset, isDark)
        if (isDark) {
            darkColorScheme(
                primary = acc.accent,
                onPrimary = acc.onAccent,
                primaryContainer = acc.soft,
                onPrimaryContainer = acc.accent,
                secondary = Color(0xFF94A3B8),
                onSecondary = Color(0xFF0E1116),
                secondaryContainer = Color(0xFF1E2530),
                onSecondaryContainer = Color(0xFFF1F5F9),
                tertiary = Color(0xFFFBBF24),
                onTertiary = Color(0xFF2B1800),
                tertiaryContainer = Color(0x24F59E0B),
                onTertiaryContainer = Color(0xFFFBBF24),
                background = Color(0xFF0E1116),
                onBackground = Color(0xFFF1F5F9),
                surface = Color(0xFF0E1116),
                onSurface = Color(0xFFF1F5F9),
                surfaceContainer = Color(0xFF161B22),
                surfaceContainerHigh = Color(0xFF1E2530),
                surfaceContainerLow = Color(0xFF12161D),
                surfaceVariant = Color(0xFF161B22),
                onSurfaceVariant = Color(0xFF8B949E),
                outline = Color(0xFF242B36),
                outlineVariant = Color(0xFF242B36),
                error = Color(0xFFF87171),
                onError = Color(0xFF3F0D0D)
            )
        } else {
            lightColorScheme(
                primary = acc.accent,
                onPrimary = acc.onAccent,
                primaryContainer = acc.soft,
                onPrimaryContainer = acc.accent,
                secondary = Color(0xFF64748B),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFEDF2F7),
                onSecondaryContainer = Color(0xFF0F172A),
                tertiary = Color(0xFFD97706),
                onTertiary = Color.White,
                tertiaryContainer = Color(0x1FD97706),
                onTertiaryContainer = Color(0xFFB45309),
                background = Color(0xFFFFFFFF),
                onBackground = Color(0xFF0F172A),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF0F172A),
                surfaceContainer = Color(0xFFF6F8FA),
                surfaceContainerHigh = Color(0xFFEDF2F7),
                surfaceContainerLow = Color(0xFFF8FAFC),
                surfaceVariant = Color(0xFFF6F8FA),
                onSurfaceVariant = Color(0xFF64748B),
                outline = Color(0xFFE5E7EB),
                outlineVariant = Color(0xFFE5E7EB),
                error = Color(0xFFDC2626),
                onError = Color.White
            )
        }
    }

    val kopilochkaColors = if (dynamicAvailable) {
        KopilochkaColors(
            bg = colorScheme.background,
            surface = colorScheme.surfaceContainer,
            surface2 = colorScheme.surfaceContainerHigh,
            divider = colorScheme.outlineVariant,
            text = colorScheme.onBackground,
            muted = colorScheme.onSurfaceVariant,
            accent = colorScheme.primary,
            accentSoft = colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.12f),
            onAccent = colorScheme.onPrimary,
            income = if (isDark) Color(0xFF6EE7B7) else Color(0xFF059669),
            expense = if (isDark) Color(0xFFFCA5A5) else Color(0xFFDC2626),
            transfer = if (isDark) Color(0xFF7DD3FC) else Color(0xFF0284C7),
            warnSoft = if (isDark) Color(0x24FBBF24) else Color(0x1FD97706),
            warnText = if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309),
            grid = colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
            isDark = isDark
        )
    } else {
        val acc = accentTokensFor(accentPreset, isDark)
        if (isDark) {
            KopilochkaColors(
                bg = Color(0xFF0E1116),
                surface = Color(0xFF161B22),
                surface2 = Color(0xFF1E2530),
                divider = Color(0xFF242B36),
                text = Color(0xFFF1F5F9),
                muted = Color(0xFF8B949E),
                accent = acc.accent,
                accentSoft = acc.soft,
                onAccent = acc.onAccent,
                income = Color(0xFF10B981),
                expense = Color(0xFFF87171),
                transfer = Color(0xFF38BDF8),
                warnSoft = Color(0x24F59E0B),
                warnText = Color(0xFFFBBF24),
                grid = Color(0x2E8B949E),
                isDark = true
            )
        } else {
            KopilochkaColors(
                bg = Color(0xFFFFFFFF),
                surface = Color(0xFFF6F8FA),
                surface2 = Color(0xFFEDF2F7),
                divider = Color(0xFFE5E7EB),
                text = Color(0xFF0F172A),
                muted = Color(0xFF64748B),
                accent = acc.accent,
                accentSoft = acc.soft,
                onAccent = acc.onAccent,
                income = Color(0xFF059669),
                expense = Color(0xFFDC2626),
                transfer = Color(0xFF0284C7),
                warnSoft = Color(0x1FD97706),
                warnText = Color(0xFFB45309),
                grid = Color(0x3864748B),
                isDark = false
            )
        }
    }

    CompositionLocalProvider(LocalKopilochkaColors provides kopilochkaColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            content = content
        )
    }
}
