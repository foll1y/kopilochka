package com.kopilochka.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGroceryStore
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.vector.ImageVector

data class CategoryIconOption(
    val key: String,
    val label: String,
    val icon: ImageVector
)

object CategoryIcons {
    val options: List<CategoryIconOption> = listOf(
        CategoryIconOption("shopping_cart", "Продукты", Icons.Default.LocalGroceryStore),
        CategoryIconOption("restaurant", "Еда", Icons.Default.Restaurant),
        CategoryIconOption("directions_car", "Транспорт", Icons.Default.DirectionsCar),
        CategoryIconOption("home", "Дом", Icons.Default.Home),
        CategoryIconOption("phone", "Связь", Icons.Default.PhoneAndroid),
        CategoryIconOption("wallet", "Кошелёк", Icons.Default.AccountBalanceWallet),
        CategoryIconOption("shopping_bag", "Покупки", Icons.Default.ShoppingBag),
        CategoryIconOption("medical", "Здоровье", Icons.Default.MedicalServices),
        CategoryIconOption("movie", "Кино", Icons.Default.Movie),
        CategoryIconOption("games", "Игры", Icons.Default.SportsEsports),
        CategoryIconOption("flight", "Поездки", Icons.Default.Flight),
        CategoryIconOption("school", "Учёба", Icons.Default.School),
        CategoryIconOption("pets", "Питомцы", Icons.Default.Pets),
        CategoryIconOption("savings", "Копилка", Icons.Default.Savings),
        CategoryIconOption("bank", "Банк", Icons.Default.AccountBalance),
        CategoryIconOption("south_west", "Депозит", Icons.Default.SouthWest),
        CategoryIconOption("work", "Работа", Icons.Default.Work),
        CategoryIconOption("trending_up", "Доход", Icons.AutoMirrored.Filled.TrendingUp),
        CategoryIconOption("swap", "Перевод", Icons.Default.SwapHoriz),
        CategoryIconOption("category", "Прочее", Icons.Default.Category),
        CategoryIconOption("help", "Другое", Icons.AutoMirrored.Filled.HelpOutline)
    )

    private val map: Map<String, ImageVector> = options.associate { it.key to it.icon }

    fun resolve(key: String): ImageVector = map[key] ?: Icons.Default.Category

    val colorPalette: List<Long> = listOf(
        0xFF0F766E, 0xFF10B981, 0xFF16A34A, 0xFF22C55E,
        0xFF0EA5E9, 0xFF6366F1, 0xFF8B5CF6, 0xFFEC4899,
        0xFFEF4444, 0xFFF97316, 0xFFEAB308, 0xFF06B6D4,
        0xFF64748B, 0xFF78716C
    )
}
