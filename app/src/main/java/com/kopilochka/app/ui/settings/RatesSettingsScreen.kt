package com.kopilochka.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kopilochka.app.domain.currency.CurrencyConverter
import com.kopilochka.app.domain.model.FiatRateSource
import com.kopilochka.app.domain.model.UsdtUsdMode
import com.kopilochka.app.domain.parser.AmountParser
import com.kopilochka.app.ui.components.DateFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RatesSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val prefs = state.prefs

    var vndSpreadText by remember(prefs.vndSpreadPercent) { mutableStateOf(prefs.vndSpreadPercent.toString()) }
    var rubSpreadText by remember(prefs.rubSpreadPercent) { mutableStateOf(prefs.rubSpreadPercent.toString()) }
    var manualVndText by remember(prefs.manualUsdtToVnd) { mutableStateOf(prefs.manualUsdtToVnd.toPlainString()) }
    var manualRubText by remember(prefs.manualUsdtToRub) { mutableStateOf(prefs.manualUsdtToRub.toPlainString()) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Курсы USDT") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refreshRates) {
                        if (state.isRefreshingRates) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("USDT → VND", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        FiatSourceSelector(
                            selected = prefs.vndRateSource,
                            onSelect = viewModel::setVndSource
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = vndSpreadText,
                                onValueChange = { vndSpreadText = it },
                                label = { Text("Спред, %") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = manualVndText,
                                onValueChange = { manualVndText = it },
                                label = { Text("Ручной курс") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1.3f)
                            )
                        }
                        Button(
                            onClick = {
                                vndSpreadText.replace(',', '.').toDoubleOrNull()?.let(viewModel::setVndSpread)
                                AmountParser.parse(manualVndText)?.let(viewModel::setManualVnd)
                                viewModel.refreshRates()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Применить и обновить") }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("USDT → RUB", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        FiatSourceSelector(
                            selected = prefs.rubRateSource,
                            onSelect = viewModel::setRubSource
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = rubSpreadText,
                                onValueChange = { rubSpreadText = it },
                                label = { Text("Спред, %") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = manualRubText,
                                onValueChange = { manualRubText = it },
                                label = { Text("Ручной курс") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1.3f)
                            )
                        }
                        Button(
                            onClick = {
                                rubSpreadText.replace(',', '.').toDoubleOrNull()?.let(viewModel::setRubSpread)
                                AmountParser.parse(manualRubText)?.let(viewModel::setManualRub)
                                viewModel.refreshRates()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Применить и обновить") }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("USDT → USD", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = prefs.usdtUsdMode == UsdtUsdMode.FIXED_ONE,
                                onClick = { viewModel.setUsdtUsdMode(UsdtUsdMode.FIXED_ONE) },
                                shape = SegmentedButtonDefaults.itemShape(0, 2)
                            ) { Text("Фиксированно 1:1") }
                            SegmentedButton(
                                selected = prefs.usdtUsdMode == UsdtUsdMode.MARKET,
                                onClick = { viewModel.setUsdtUsdMode(UsdtUsdMode.MARKET) },
                                shape = SegmentedButtonDefaults.itemShape(1, 2)
                            ) { Text("Рыночный") }
                        }
                    }
                }
            }

            item {
                Text(
                    "Кэшированные курсы",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(state.rates, key = { it.currencyCode }) { rate ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(rate.currencyCode, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${rate.source} • ${DateFormatters.formatDateTime(rate.updatedAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val displayValue = if (rate.currencyCode in setOf("VND", "RUB", "USD")) {
                            "1 USDT = ${CurrencyConverter.formatCrypto(rate.unitsPerUsdt)} ${rate.currencyCode}"
                        } else {
                            "1 ${rate.currencyCode} = ${CurrencyConverter.formatCrypto(rate.usdtPerUnit)} USDT"
                        }
                        Text(displayValue, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun FiatSourceSelector(
    selected: FiatRateSource,
    onSelect: (FiatRateSource) -> Unit
) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        val options = listOf(
            FiatRateSource.P2P to "P2P",
            FiatRateSource.MARKET to "Рынок",
            FiatRateSource.MANUAL to "Вручную"
        )
        options.forEachIndexed { idx, (source, label) ->
            SegmentedButton(
                selected = selected == source,
                onClick = { onSelect(source) },
                shape = SegmentedButtonDefaults.itemShape(idx, options.size)
            ) { Text(label) }
        }
    }
}
