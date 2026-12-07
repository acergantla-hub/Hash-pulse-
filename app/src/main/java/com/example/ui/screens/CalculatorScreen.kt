package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.CoinType
import com.example.data.model.MarketSnapshot
import com.example.data.model.MinerPreferences
import com.example.data.network.FormatUtils
import com.example.ui.components.CoinBadge
import com.example.ui.components.ProfitMarginGauge
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.BitcoinAmber
import com.example.ui.theme.ElevatedGraphite
import com.example.ui.theme.MatrixEmerald
import com.example.ui.theme.MoneroOrange
import com.example.ui.theme.MonoMetricMedium
import com.example.ui.theme.RimOutline
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalRed
import kotlin.math.pow

private data class HardwarePreset(
    val name: String,
    val coin: CoinType,
    val hashrateDisplay: Double, // TH/s for BTC, kH/s for XMR
    val watts: Int
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalculatorScreen(
    market: MarketSnapshot,
    preferences: MinerPreferences,
    measuredPhoneHashrateHs: Double
) {
    var selectedCoin by remember { mutableStateOf(CoinType.BTC) }
    var hashrateInput by remember { mutableStateOf("200") } // TH/s for BTC, kH/s for XMR
    var wattsInput by remember { mutableStateOf("3500") }
    var poolFeeInput by remember { mutableStateOf("1.0") }
    var kwhInput by remember(preferences.electricityCostPerKwh) {
        mutableStateOf(String.format("%.2f", preferences.electricityCostPerKwh))
    }

    val btcPresets = remember(measuredPhoneHashrateHs) {
        val phoneTh = (measuredPhoneHashrateHs.coerceAtLeast(150_000.0)) / 1e12
        listOf(
            HardwarePreset("This Phone (Lab)", CoinType.BTC, phoneTh, 6),
            HardwarePreset("Bitaxe Gamma (1.2 TH/s)", CoinType.BTC, 1.2, 18),
            HardwarePreset("Antminer S21 (200 TH/s)", CoinType.BTC, 200.0, 3500),
            HardwarePreset("Antminer S21 Pro (234 TH/s)", CoinType.BTC, 234.0, 3510)
        )
    }

    val xmrPresets = remember {
        listOf(
            HardwarePreset("Mobile CPU (~0.3 kH/s)", CoinType.XMR, 0.3, 6),
            HardwarePreset("Ryzen 5 5600X (8.2 kH/s)", CoinType.XMR, 8.2, 85),
            HardwarePreset("Ryzen 9 7950X (20.5 kH/s)", CoinType.XMR, 20.5, 170),
            HardwarePreset("Threadripper 7970X (42 kH/s)", CoinType.XMR, 42.0, 350)
        )
    }

    // Live Economics Math
    val hashrateVal = hashrateInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val wattsVal = wattsInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val feeVal = (poolFeeInput.toDoubleOrNull() ?: 1.0).coerceIn(0.0, 25.0)
    val kwhRate = (kwhInput.toDoubleOrNull() ?: preferences.electricityCostPerKwh).coerceAtLeast(0.0)

    val dailyCoinGross = remember(selectedCoin, hashrateVal, feeVal, market) {
        val feeMult = 1.0 - (feeVal / 100.0)
        if (selectedCoin == CoinType.BTC) {
            // Live BTC daily output: (hashrate_H/s * 86400 * blockReward) / (difficulty * 2^32)
            val hashHs = hashrateVal * 1e12
            val diff = if (market.btcNetworkDifficulty > 0) market.btcNetworkDifficulty else 100e12
            val blockRewardBtc = 3.125
            ((hashHs * 86400.0 * blockRewardBtc) / (diff * 2.0.pow(32))) * feeMult
        } else {
            // Live XMR daily output: (hashrate_H/s * 86400 * tailEmission0.6) / difficulty
            val hashHs = hashrateVal * 1e3
            val diff = if (market.xmrNetworkDifficulty > 0) market.xmrNetworkDifficulty else 400e9
            val blockRewardXmr = 0.6
            ((hashHs * 86400.0 * blockRewardXmr) / diff) * feeMult
        }
    }

    val spotUsd = if (selectedCoin == CoinType.BTC) {
        market.btcUsd.takeIf { it > 0 } ?: 90_000.0
    } else {
        market.xmrUsd.takeIf { it > 0 } ?: 180.0
    }

    val dailyGrossUsd = dailyCoinGross * spotUsd
    val dailyPowerUsd = (wattsVal / 1000.0) * 24.0 * kwhRate
    val dailyNetUsd = dailyGrossUsd - dailyPowerUsd
    val marginRatio = if (dailyGrossUsd > 0.0) {
        (dailyNetUsd / dailyGrossUsd).toFloat().coerceIn(-1f, 1f)
    } else {
        -1f
    }

    val activePresets = if (selectedCoin == CoinType.BTC) btcPresets else xmrPresets

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                TelemetryCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Profitability Calculator",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        CoinBadge(selectedCoin)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CoinType.entries.forEach { coin ->
                            val isSel = selectedCoin == coin
                            FilterChip(
                                selected = isSel,
                                onClick = {
                                    selectedCoin = coin
                                    if (coin == CoinType.BTC) {
                                        hashrateInput = "200"
                                        wattsInput = "3500"
                                    } else {
                                        hashrateInput = "20.5"
                                        wattsInput = "170"
                                    }
                                },
                                label = { Text("${coin.displayName} (${coin.symbol})") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (coin == CoinType.BTC) BitcoinAmber.copy(alpha = 0.2f) else MoneroOrange.copy(alpha = 0.2f),
                                    selectedLabelColor = if (coin == CoinType.BTC) BitcoinAmber else MoneroOrange
                                ),
                                modifier = Modifier.testTag("calc_coin_${coin.symbol.lowercase()}")
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text("Hardware Presets", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activePresets.forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    hashrateInput = if (preset.hashrateDisplay < 0.001) {
                                        String.format("%.8f", preset.hashrateDisplay)
                                    } else {
                                        preset.hashrateDisplay.toString()
                                    }
                                    wattsInput = preset.watts.toString()
                                },
                                label = { Text(preset.name) }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = hashrateInput,
                            onValueChange = { hashrateInput = it },
                            label = { Text(if (selectedCoin == CoinType.BTC) "Hashrate (TH/s)" else "Hashrate (kH/s)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("calc_hashrate_input")
                        )
                        OutlinedTextField(
                            value = wattsInput,
                            onValueChange = { wattsInput = it },
                            label = { Text("Power (Watts)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("calc_watts_input")
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = kwhInput,
                            onValueChange = { kwhInput = it },
                            label = { Text("Electricity ($/kWh)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = poolFeeInput,
                            onValueChange = { poolFeeInput = it },
                            label = { Text("Pool Fee (%)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Net Profit Telemetry & Margin Arc
            item {
                TelemetryCard(
                    borderColor = if (dailyNetUsd >= 0) MatrixEmerald.copy(alpha = 0.55f) else ThermalRed.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ESTIMATED DAILY NET", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(
                                text = FormatUtils.formatUsd(dailyNetUsd),
                                style = MonoMetricMedium,
                                color = if (dailyNetUsd >= 0) MatrixEmerald else ThermalRed,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = FormatUtils.formatNative(dailyCoinGross, selectedCoin) + " / day",
                                style = MaterialTheme.typography.labelMedium,
                                color = TelemetryCyan
                            )
                            Text(
                                text = "Power: -${FormatUtils.formatUsd(dailyPowerUsd)} / day",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        ProfitMarginGauge(
                            marginRatio = if (dailyNetUsd >= 0) marginRatio else (1f + marginRatio).coerceIn(0.08f, 1f),
                            isProfitable = dailyNetUsd >= 0,
                            label = if (dailyGrossUsd > 0) String.format("%.0f%%", marginRatio * 100f) else "--"
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElevatedGraphite,
                        border = BorderStroke(1.dp, RimOutline)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PeriodRow("Daily", dailyGrossUsd, dailyPowerUsd, dailyNetUsd)
                            HorizontalDivider(color = RimOutline)
                            PeriodRow("Weekly", dailyGrossUsd * 7, dailyPowerUsd * 7, dailyNetUsd * 7)
                            HorizontalDivider(color = RimOutline)
                            PeriodRow("Monthly (30d)", dailyGrossUsd * 30, dailyPowerUsd * 30, dailyNetUsd * 30)
                            HorizontalDivider(color = RimOutline)
                            PeriodRow("Yearly (365d)", dailyGrossUsd * 365, dailyPowerUsd * 365, dailyNetUsd * 365)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Calculated using live ${selectedCoin.symbol} spot (${FormatUtils.formatUsd(spotUsd)}) & live network difficulty. Try the 'This Phone (Lab)' preset to see why mobile CPUs are strictly educational!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun PeriodRow(
    period: String,
    gross: Double,
    power: Double,
    net: Double
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(period, style = MaterialTheme.typography.labelLarge, color = TextPrimary, modifier = Modifier.weight(1.1f))
        Text(
            text = FormatUtils.formatUsd(gross),
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "-${FormatUtils.formatUsd(power)}",
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = FormatUtils.formatUsd(net),
            style = MaterialTheme.typography.labelMedium,
            color = if (net >= 0) MatrixEmerald else ThermalRed,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
    }
}
