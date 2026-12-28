package com.kopilochka.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kopilochka.app.data.local.entity.AccountEntity
import com.kopilochka.app.data.local.entity.CategoryEntity
import com.kopilochka.app.data.local.entity.ExchangeRateEntity
import com.kopilochka.app.data.local.entity.TransactionEntity
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.data.repository.KopilochkaRepository
import com.kopilochka.app.domain.model.DisplayCurrency
import com.kopilochka.app.domain.model.TransactionType
import com.kopilochka.app.ui.analytics.AnalyticsScreen
import com.kopilochka.app.ui.components.TransactionEditorInitial
import com.kopilochka.app.ui.components.TransactionEditorSheet
import com.kopilochka.app.ui.feed.FeedScreen
import com.kopilochka.app.ui.inbox.InboxScreen
import com.kopilochka.app.ui.settings.CategoriesScreen
import com.kopilochka.app.ui.settings.CounterpartiesScreen
import com.kopilochka.app.ui.settings.ParserRulesScreen
import com.kopilochka.app.ui.settings.RatesSettingsScreen
import com.kopilochka.app.ui.settings.SettingsScreen
import com.kopilochka.app.ui.settings.TrackedAppsScreen
import com.kopilochka.app.ui.settings.TransactionRulesScreen
import com.kopilochka.app.ui.theme.KopilochkaTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

data class AppShellState(
    val unparsedCount: Int = 0,
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val recentTransactions: List<TransactionEntity> = emptyList(),
    val ratesMap: Map<String, ExchangeRateEntity> = emptyMap(),
    val displayCurrency: DisplayCurrency = DisplayCurrency.VND
)

@HiltViewModel
class AppShellViewModel @Inject constructor(
    private val repository: KopilochkaRepository,
    prefsRepo: UserPreferencesRepository
) : ViewModel() {
    private val baseFlow = combine(
        repository.observeUnparsedCount(),
        repository.observeAccounts(),
        repository.observeCategories(),
        repository.observeRates(),
        prefsRepo.preferences
    ) { unparsed, accounts, categories, rates, prefs ->
        AppShellState(
            unparsedCount = unparsed,
            accounts = accounts,
            categories = categories,
            ratesMap = rates.associateBy { it.currencyCode.uppercase() },
            displayCurrency = prefs.displayCurrency
        )
    }

    val state: StateFlow<AppShellState> = combine(
        baseFlow,
        repository.observeTransactions().map { it.take(100) }
    ) { base, recentTxs ->
        base.copy(recentTransactions = recentTxs)
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppShellState()
    )

    fun saveQuickTransaction(
        existingId: String?,
        type: TransactionType,
        amount: BigDecimal,
        currency: String,
        accountId: String,
        categoryId: String,
        note: String?,
        merchant: String?,
        timestamp: Long,
        rawNotificationId: String?,
        autoRulePattern: String?
    ) {
        viewModelScope.launch {
            repository.saveTransaction(
                existingId = existingId,
                type = type,
                amount = amount,
                currency = currency,
                accountId = accountId,
                categoryId = categoryId,
                note = note,
                merchant = merchant,
                timestamp = timestamp,
                rawNotificationId = rawNotificationId,
                createAutoRulePattern = autoRulePattern
            )
        }
    }
}

private enum class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    FEED("feed", "Лента", Icons.AutoMirrored.Filled.ReceiptLong),
    ANALYTICS("analytics", "Отчёты", Icons.Default.BarChart),
    INBOX("inbox", "Входящие", Icons.Default.Inbox),
    SETTINGS("settings", "Ещё", Icons.Default.Settings)
}

@Composable
fun KopilochkaNavHost(
    shellViewModel: AppShellViewModel = hiltViewModel()
) {
    val c = KopilochkaTheme.colors
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val shellState by shellViewModel.state.collectAsStateWithLifecycle()

    var showQuickAdd by remember { mutableStateOf(false) }

    val topLevelRoutes = TopTab.entries.map { it.route }.toSet()
    val showBottomBar = currentRoute in topLevelRoutes

    val navigateToTab: (TopTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = c.bg,
        bottomBar = {
            if (showBottomBar) {
                Surface(color = c.bg.copy(alpha = 0.96f)) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = c.divider, thickness = 0.8.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .height(64.dp)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BottomNavSlot(
                                tab = TopTab.FEED,
                                selected = currentRoute == TopTab.FEED.route,
                                badgeCount = 0,
                                onClick = { navigateToTab(TopTab.FEED) },
                                modifier = Modifier.weight(1f)
                            )
                            BottomNavSlot(
                                tab = TopTab.ANALYTICS,
                                selected = currentRoute == TopTab.ANALYTICS.route,
                                badgeCount = 0,
                                onClick = { navigateToTab(TopTab.ANALYTICS) },
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier.width(60.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .offset(y = (-8).dp)
                                        .size(48.dp)
                                        .shadow(8.dp, CircleShape)
                                        .clip(CircleShape)
                                        .background(c.accent)
                                        .clickable { showQuickAdd = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Добавить операцию",
                                        tint = c.onAccent,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            BottomNavSlot(
                                tab = TopTab.INBOX,
                                selected = currentRoute == TopTab.INBOX.route,
                                badgeCount = shellState.unparsedCount,
                                onClick = { navigateToTab(TopTab.INBOX) },
                                modifier = Modifier.weight(1f)
                            )
                            BottomNavSlot(
                                tab = TopTab.SETTINGS,
                                selected = currentRoute == TopTab.SETTINGS.route,
                                badgeCount = 0,
                                onClick = { navigateToTab(TopTab.SETTINGS) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopTab.FEED.route,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            composable(TopTab.FEED.route) {
                FeedScreen()
            }
            composable(TopTab.ANALYTICS.route) {
                AnalyticsScreen()
            }
            composable(TopTab.INBOX.route) {
                InboxScreen(
                    onOpenParserRule = { pkg, sample ->
                        val encPkg = Uri.encode(pkg)
                        val encSample = Uri.encode(sample)
                        navController.navigate("transaction_rules?pkg=$encPkg&sample=$encSample")
                    }
                )
            }
            composable(TopTab.SETTINGS.route) {
                SettingsScreen(
                    onOpenTrackedApps = { navController.navigate("tracked_apps") },
                    onOpenCounterparties = { navController.navigate("counterparties") },
                    onOpenTransactionRules = { navController.navigate("transaction_rules") },
                    onOpenCategories = { navController.navigate("categories") },
                    onOpenRates = { navController.navigate("rates_settings") }
                )
            }
            composable("tracked_apps") {
                TrackedAppsScreen(onBack = { navController.popBackStack() })
            }
            composable("counterparties") {
                CounterpartiesScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "transaction_rules?pkg={pkg}&sample={sample}",
                arguments = listOf(
                    navArgument("pkg") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("sample") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                val pkg = entry.arguments?.getString("pkg").orEmpty()
                val sample = entry.arguments?.getString("sample").orEmpty()
                TransactionRulesScreen(
                    prefillPackage = pkg,
                    prefillSample = sample,
                    onBack = { navController.popBackStack() },
                    onOpenParserRules = { pPkg, pSample ->
                        val encPkg = Uri.encode(pPkg)
                        val encSample = Uri.encode(pSample)
                        navController.navigate("parser_rules?pkg=$encPkg&sample=$encSample")
                    }
                )
            }
            composable("categories") {
                CategoriesScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "parser_rules?pkg={pkg}&sample={sample}",
                arguments = listOf(
                    navArgument("pkg") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("sample") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                val pkg = entry.arguments?.getString("pkg").orEmpty()
                val sample = entry.arguments?.getString("sample").orEmpty()
                ParserRulesScreen(
                    prefillPackage = pkg,
                    prefillText = sample,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("rates_settings") {
                RatesSettingsScreen(onBack = { navController.popBackStack() })
            }
        }
    }

    if (showQuickAdd) {
        val defaultAcc = shellState.accounts.firstOrNull { acc ->
            shellState.recentTransactions.firstOrNull()?.accountId == acc.id
        } ?: shellState.accounts.firstOrNull()
        TransactionEditorSheet(
            initial = TransactionEditorInitial(
                accountId = defaultAcc?.id ?: com.kopilochka.app.data.local.DefaultIds.ACC_CASH_VND,
                currency = defaultAcc?.defaultCurrency ?: shellState.displayCurrency.code
            ),
            accounts = shellState.accounts,
            categories = shellState.categories,
            ratesMap = shellState.ratesMap,
            allTransactions = shellState.recentTransactions,
            onDismiss = { showQuickAdd = false },
            onSave = shellViewModel::saveQuickTransaction
        )
    }
}

@Composable
private fun BottomNavSlot(
    tab: TopTab,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = KopilochkaTheme.colors
    val tint = if (selected) c.accent else c.muted
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (badgeCount > 0) {
            BadgedBox(
                badge = {
                    Badge(containerColor = c.expense, contentColor = MaterialTheme.colorScheme.onError) {
                        Text(
                            text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            ) {
                Icon(tab.icon, contentDescription = tab.label, tint = tint, modifier = Modifier.size(22.dp))
            }
        } else {
            Icon(tab.icon, contentDescription = tab.label, tint = tint, modifier = Modifier.size(22.dp))
        }
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}
