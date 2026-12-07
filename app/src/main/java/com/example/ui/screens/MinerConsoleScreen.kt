package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CoinType
import com.example.data.model.EngineConnectionState
import com.example.data.model.LogSeverity
import com.example.data.model.MinerPreferences
import com.example.data.model.MiningEngineState
import com.example.data.model.PoolProvider
import com.example.data.model.TrackedWallet
import com.example.data.network.FormatUtils
import com.example.ui.components.CoinBadge
import com.example.ui.components.NeonHashrateChart
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.BitcoinAmber
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ElevatedGraphite
import com.example.ui.theme.MatrixEmerald
import com.example.ui.theme.MoneroOrange
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoMetricLarge
import com.example.ui.theme.MonoMetricMedium
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RimOutline
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextOnNeon
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalRed
import com.example.ui.theme.ThermalRedDim
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MinerConsoleScreen(
    engineState: MiningEngineState,
    preferences: MinerPreferences,
    savedWallets: List<TrackedWallet>,
    onSelectCoin: (CoinType) -> Unit,
    onSelectPool: (PoolProvider) -> Unit,
    onCustomStratumChange: (String, String) -> Unit,
    onWalletInputChange: (String) -> Unit,
    onWorkerNameChange: (String) -> Unit,
    onThreadCountChange: (Int) -> Unit,
    onStartMining: () -> Unit,
    onStopMining: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenAddWallet: () -> Unit,
    onSelectSavedWallet: (TrackedWallet) -> Unit,
    onToggleMoneroSandbox: (Boolean) -> Unit,
    onCopyToast: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val isRunning = engineState.connectionState == EngineConnectionState.CONNECTING ||
        engineState.connectionState == EngineConnectionState.SUBSCRIBED ||
        engineState.connectionState == EngineConnectionState.MINING ||
        engineState.connectionState == EngineConnectionState.XMR_STREAMING

    val coinAccent = if (engineState.coin == CoinType.BTC) BitcoinAmber else MoneroOrange
    val statusColor = when (engineState.connectionState) {
        EngineConnectionState.MINING, EngineConnectionState.XMR_STREAMING -> MatrixEmerald
        EngineConnectionState.CONNECTING, EngineConnectionState.SUBSCRIBED -> TelemetryCyan
        EngineConnectionState.THERMAL_PAUSED, EngineConnectionState.BATTERY_PAUSED, EngineConnectionState.ERROR -> ThermalRed
        EngineConnectionState.IDLE -> TextMuted
    }

    val matchingWallets = remember(savedWallets, engineState.coin) {
        savedWallets.filter { it.coinEnum() == engineState.coin }
    }
    val poolsForCoin = remember(engineState.coin) { PoolProvider.forCoin(engineState.coin) }

    var customPortText by remember(engineState.stratumPort) { mutableStateOf(engineState.stratumPort.toString()) }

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
            // 1. Hardware & Educational Thermal Guard Bar
            item {
                val tempHot = engineState.batteryTempC >= (preferences.maxTempCelsius - 3)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (tempHot) ThermalRedDim else CarbonSurface,
                    border = BorderStroke(1.dp, if (tempHot) ThermalRed else RimOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = "Thermal guard status",
                                tint = if (tempHot) ThermalRed else MatrixEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "EDUCATIONAL STRATUM LAB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TelemetryCyan,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Auto-cutoff ${preferences.maxTempCelsius}°C · Min batt ${preferences.minBatteryPercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.DeviceThermostat,
                                    contentDescription = "Battery temperature",
                                    tint = if (tempHot) ThermalRed else TelemetryCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = String.format("%.1f°C", engineState.batteryTempC),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (tempHot) ThermalRed else TextPrimary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (engineState.batteryCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                                    contentDescription = "Battery level",
                                    tint = if (engineState.batteryPercent <= preferences.minBatteryPercent) ThermalRed else MatrixEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${engineState.batteryPercent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // 2. Coin Mode Selector (BTC Real SHA-256d Miner vs XMR Live Stratum Lab)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CoinModeButton(
                        title = "Bitcoin (BTC)",
                        subtitle = "Real SHA-256d Stratum",
                        selected = engineState.coin == CoinType.BTC,
                        accent = BitcoinAmber,
                        onClick = { onSelectCoin(CoinType.BTC) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_btc_button")
                    )
                    CoinModeButton(
                        title = "Monero (XMR)",
                        subtitle = "Live Jobs + Bench",
                        selected = engineState.coin == CoinType.XMR,
                        accent = MoneroOrange,
                        onClick = { onSelectCoin(CoinType.XMR) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_xmr_button")
                    )
                }
            }

            // 3. Hero Live Telemetry Card & Start/Stop Control
            item {
                TelemetryCard(
                    borderColor = if (isRunning) statusColor.copy(alpha = 0.65f) else RimOutline,
                    containerColor = CarbonSurface
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PulsingStatusDot(color = statusColor, isPulsing = isRunning)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = engineState.connectionState.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = statusColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "UPTIME ${FormatUtils.formatUptime(engineState.sessionUptimeSec)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = if (engineState.coin == CoinType.BTC) "LIVE SHA-256d HASHRATE" else "LOCAL CPU BENCH RATE",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            Text(
                                text = FormatUtils.formatHashrate(engineState.hashrateHs),
                                style = MonoMetricLarge,
                                color = if (isRunning) TelemetryCyan else TextPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "PEAK",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            Text(
                                text = FormatUtils.formatHashrate(engineState.peakHashrateHs),
                                style = MaterialTheme.typography.labelMedium,
                                color = coinAccent
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    NeonHashrateChart(
                        samples = engineState.hashrateHistory,
                        lineColor = if (engineState.coin == CoinType.BTC) TelemetryCyan else MoneroOrange
                    )

                    Spacer(Modifier.height(12.dp))

                    // 4-Stat Telemetry Grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniStatTile(
                            label = "SHARES A/R",
                            value = "${engineState.acceptedShares} / ${engineState.rejectedShares}",
                            valueColor = if (engineState.acceptedShares > 0) MatrixEmerald else TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        MiniStatTile(
                            label = "TOTAL HASHES",
                            value = FormatUtils.formatCompactCount(engineState.totalHashes),
                            valueColor = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniStatTile(
                            label = "POOL DIFF",
                            value = FormatUtils.formatDifficulty(engineState.currentDifficulty),
                            valueColor = TelemetryCyan,
                            modifier = Modifier.weight(1f)
                        )
                        MiniStatTile(
                            label = if (engineState.coin == CoinType.BTC) "BEST DIFF HIT" else "JOB ID",
                            value = if (engineState.coin == CoinType.BTC) {
                                FormatUtils.formatDifficulty(engineState.bestDifficultyHit)
                            } else {
                                engineState.currentJobId.take(10)
                            },
                            valueColor = coinAccent,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AnimatedVisibility(visible = !engineState.statusBanner.isNullOrBlank()) {
                        Surface(
                            color = ObsidianBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                        ) {
                            Text(
                                text = engineState.statusBanner.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Button(
                        onClick = { if (isRunning) onStopMining() else onStartMining() },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRunning) ThermalRed else TelemetryCyan,
                            contentColor = if (isRunning) TextPrimary else TextOnNeon
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("start_stop_mining_button")
                    ) {
                        Icon(
                            imageVector = if (isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (isRunning) "Stop mining" else "Start mining",
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isRunning) {
                                "STOP STRATUM SESSION"
                            } else if (engineState.coin == CoinType.BTC) {
                                "START LIVE BTC STRATUM MINER"
                            } else {
                                "CONNECT LIVE XMR STRATUM"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 4. Live Monero Block Job Card (when receiving real XMR jobs)
            if (engineState.coin == CoinType.XMR) {
                item {
                    TelemetryCard(borderColor = MoneroOrange.copy(alpha = 0.55f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoinBadge(CoinType.XMR)
                            Text(
                                text = if (engineState.isMoneroVirtualSandbox) "VIRTUAL SANDBOX ACTIVE" else "LIVE JOB INSPECTOR",
                                style = MaterialTheme.typography.labelSmall,
                                color = MoneroOrange,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Monero Virtual Rig Sandbox",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Simulate a high-performance Ryzen / EPYC Monero (RandomX) rig right inside the app to experiment with shares, hashrates, and pool payouts, or switch to live Stratum job inspection.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Enable Virtual Monero Sandbox", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                            androidx.compose.material3.Switch(
                                checked = engineState.isMoneroVirtualSandbox,
                                onCheckedChange = onToggleMoneroSandbox,
                                colors = androidx.compose.material3.SwitchDefaults.colors(
                                    checkedThumbColor = MoneroOrange,
                                    checkedTrackColor = MoneroOrange.copy(alpha = 0.3f)
                                )
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                val cmd = FormatUtils.buildRigCommand(
                                    coin = CoinType.XMR,
                                    host = engineState.stratumHost,
                                    port = engineState.stratumPort,
                                    walletAddress = engineState.workerLogin,
                                    workerName = engineState.workerName
                                )
                                clipboard.setText(AnnotatedString(cmd))
                                onCopyToast("Copied XMRig desktop command!")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("copy_xmrig_quick_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Copy XMRig Command for PC Rig")
                        }
                    }
                }
            }

            // 5. Pool, Wallet & CPU Threads Configuration Card
            item {
                TelemetryCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Stratum Target & CPU Threads",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        OutlinedButton(
                            onClick = onOpenAddWallet,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("miner_save_wallet_button")
                        ) {
                            Text("+ Save Wallet", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    if (matchingWallets.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Cloud-Synced ${engineState.coin.symbol} Wallets",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(matchingWallets, key = { it.id }) { wallet ->
                                val selected = wallet.walletAddress == engineState.workerLogin
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectSavedWallet(wallet) },
                                    label = { Text(wallet.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = coinAccent.copy(alpha = 0.2f),
                                        selectedLabelColor = coinAccent
                                    )
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Select Stratum Pool",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        poolsForCoin.forEach { provider ->
                            FilterChip(
                                selected = engineState.poolProvider == provider,
                                onClick = {
                                    onSelectPool(provider)
                                    val p = provider.portFor(engineState.coin)
                                    if (p > 0) customPortText = p.toString()
                                },
                                label = { Text(provider.displayName) },
                                enabled = !isRunning,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TelemetryCyan.copy(alpha = 0.18f),
                                    selectedLabelColor = TelemetryCyan
                                )
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Endpoint: stratum+tcp://${engineState.stratumHost}:${engineState.stratumPort}",
                        style = MonoCodeStyle,
                        color = TelemetryCyan
                    )

                    if (engineState.poolProvider == PoolProvider.CUSTOM) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = engineState.stratumHost,
                                onValueChange = { onCustomStratumChange(it, customPortText) },
                                label = { Text("Host") },
                                enabled = !isRunning,
                                singleLine = true,
                                modifier = Modifier.weight(1.7f)
                            )
                            OutlinedTextField(
                                value = customPortText,
                                onValueChange = {
                                    customPortText = it.filter { c -> c.isDigit() }.take(5)
                                    onCustomStratumChange(engineState.stratumHost, customPortText)
                                },
                                label = { Text("Port") },
                                enabled = !isRunning,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = engineState.workerLogin,
                        onValueChange = onWalletInputChange,
                        label = { Text("${engineState.coin.symbol} Payout Wallet Address") },
                        placeholder = {
                            Text(
                                if (engineState.coin == CoinType.BTC) {
                                    "bc1q... (paste your real BTC address)"
                                } else {
                                    "4... (paste your real Monero address)"
                                }
                            )
                        },
                        enabled = !isRunning,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("miner_wallet_address_input")
                    )

                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = engineState.workerName,
                        onValueChange = onWorkerNameChange,
                        label = { Text("Worker ID") },
                        enabled = !isRunning,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Active CPU Threads",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "${engineState.activeThreads} / ${engineState.maxAvailableThreads} cores",
                            style = MaterialTheme.typography.labelMedium,
                            color = TelemetryCyan
                        )
                    }
                    Slider(
                        value = engineState.activeThreads.toFloat(),
                        onValueChange = { onThreadCountChange(it.roundToInt()) },
                        enabled = engineState.maxAvailableThreads > 1,
                        valueRange = 1f..engineState.maxAvailableThreads.coerceAtLeast(2).toFloat(),
                        steps = (engineState.maxAvailableThreads - 2).coerceAtLeast(0),
                        colors = SliderDefaults.colors(
                            thumbColor = TelemetryCyan,
                            activeTrackColor = TelemetryCyan,
                            inactiveTrackColor = RimOutline
                        ),
                        modifier = Modifier.testTag("cpu_threads_slider")
                    )
                }
            }

            // 6. Live Stratum Protocol Terminal
            item {
                TelemetryCard(containerColor = ObsidianBg, borderColor = RimOutline) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Terminal,
                                contentDescription = "Stratum terminal",
                                tint = TelemetryCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "STRATUM PROTOCOL CONSOLE",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                        IconButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("clear_terminal_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear terminal logs",
                                tint = TextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    if (engineState.terminalLogs.isEmpty()) {
                        Text(
                            text = "> Ready. Paste your ${engineState.coin.symbol} wallet address above and tap Start to inspect real Stratum TCP messages and live hashing telemetry.",
                            style = MonoCodeStyle,
                            color = TextMuted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            engineState.terminalLogs.takeLast(18).forEach { log ->
                                val tagColor = when (log.severity) {
                                    LogSeverity.SUCCESS -> MatrixEmerald
                                    LogSeverity.WARN -> BitcoinAmber
                                    LogSeverity.ERROR -> ThermalRed
                                    LogSeverity.INFO -> TelemetryCyan
                                }
                                Text(
                                    text = "[${log.timestamp}] [${log.tag}] ${log.message}",
                                    style = MonoCodeStyle,
                                    color = tagColor
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun CoinModeButton(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else CarbonSurface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else RimOutline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) accent else TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun MiniStatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ElevatedGraphite,
        border = BorderStroke(1.dp, RimOutline),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MonoMetricMedium,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
