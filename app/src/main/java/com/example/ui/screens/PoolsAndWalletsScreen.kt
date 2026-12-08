package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CoinType
import com.example.data.model.EngineConnectionState
import com.example.data.model.MarketSnapshot
import com.example.data.model.MiningEngineState
import com.example.data.model.PoolGlobalStats
import com.example.data.model.TrackedWallet
import com.example.data.model.UiState
import com.example.data.model.WalletLiveStats
import com.example.data.network.FormatUtils
import com.example.ui.components.CoinBadge
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.StratumConfigDialog
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.BitcoinAmber
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ElevatedGraphite
import com.example.ui.theme.MatrixEmerald
import com.example.ui.theme.MoneroOrange
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoMetricMedium
import com.example.ui.theme.RimOutline
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextOnNeon
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun PoolsAndWalletsScreen(
    engineState: MiningEngineState,
    market: MarketSnapshot,
    globalPools: List<PoolGlobalStats>,
    walletsState: UiState<List<TrackedWallet>>,
    walletStatsMap: Map<String, WalletLiveStats>,
    isRefreshing: Boolean,
    onRefreshAll: () -> Unit,
    onRefreshWallet: (TrackedWallet) -> Unit,
    onAddWalletClick: () -> Unit,
    onDeleteWallet: (TrackedWallet) -> Unit,
    onMineWithWallet: (TrackedWallet) -> Unit,
    onUsePoolInMiner: (PoolGlobalStats) -> Unit,
    onToast: (String) -> Unit
) {
    var configDialogTarget by remember { mutableStateOf<StratumDialogParams?>(null) }

    val loadedWallets = (walletsState as? UiState.Success)?.data.orEmpty()
    LaunchedEffect(loadedWallets.size) {
        if (loadedWallets.isNotEmpty()) {
            loadedWallets.forEach { onRefreshWallet(it) }
            while (isActive) {
                delay(20_000L)
                loadedWallets.forEach { onRefreshWallet(it) }
            }
        }
    }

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
            // 1. Live Market & Network Telemetry Banner
            item {
                TelemetryCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "LIVE MARKET & NETWORK",
                                style = MaterialTheme.typography.labelSmall,
                                color = TelemetryCyan,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Synced ${market.lastUpdatedLabel} · Kraken & Mempool",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                        IconButton(
                            onClick = onRefreshAll,
                            enabled = !isRefreshing,
                            modifier = Modifier.testTag("refresh_pools_button")
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = TelemetryCyan
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh live pool data",
                                    tint = TelemetryCyan
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MarketTile(
                            symbol = "BTC / USD",
                            price = if (market.btcUsd > 0) FormatUtils.formatUsd(market.btcUsd) else "--",
                            delta = market.btcChange24h,
                            accent = BitcoinAmber,
                            extra = if (market.btcNetworkHashrateEh > 0) {
                                String.format("Net %.1f EH/s", market.btcNetworkHashrateEh)
                            } else {
                                "SHA-256d"
                            },
                            modifier = Modifier.weight(1f)
                        )
                        MarketTile(
                            symbol = "XMR / USD",
                            price = if (market.xmrUsd > 0) FormatUtils.formatUsd(market.xmrUsd) else "--",
                            delta = market.xmrChange24h,
                            accent = MoneroOrange,
                            extra = if (market.xmrNetworkDifficulty > 0) {
                                "Diff ${FormatUtils.formatDifficulty(market.xmrNetworkDifficulty)}"
                            } else {
                                "RandomX"
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    market.errorMessage?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        Text(text = err, style = MaterialTheme.typography.bodyMedium, color = ThermalRed)
                    }
                }
            }

            // 2. Cloud-Synced Tracked Wallets Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Your Cloud-Synced Wallets",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Button(
                        onClick = onAddWalletClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TelemetryCyan,
                            contentColor = TextOnNeon
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("add_wallet_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Wallet", fontWeight = FontWeight.Bold)
                    }
                }
            }

            when (walletsState) {
                is UiState.Loading -> {
                    item {
                        TelemetryCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = TelemetryCyan,
                                    strokeWidth = 2.dp
                                )
                                Text("Syncing wallets from Firestore...", color = TextSecondary)
                            }
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        TelemetryCard(borderColor = ThermalRed.copy(alpha = 0.6f)) {
                            Text(walletsState.message, color = ThermalRed)
                        }
                    }
                }
                is UiState.Success -> {
                    if (walletsState.data.isEmpty()) {
                        item {
                            TelemetryCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = TelemetryCyan,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = "No Tracked Wallets Yet",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Save your BTC or XMR wallet address to track live Kryptex, SupportXMR, or HashVault balances and launch one-tap Stratum mining.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        items(walletsState.data, key = { it.id }) { wallet ->
                            val stats = walletStatsMap[wallet.id]
                            val spotPrice = if (wallet.coinEnum() == CoinType.BTC) market.btcUsd else market.xmrUsd
                            val isEngineActiveForWallet =
                                (engineState.connectionState == EngineConnectionState.MINING ||
                                    engineState.connectionState == EngineConnectionState.XMR_STREAMING ||
                                    engineState.connectionState == EngineConnectionState.SUBSCRIBED ||
                                    engineState.connectionState == EngineConnectionState.CONNECTING) &&
                                    engineState.workerLogin.trim().equals(wallet.walletAddress.trim(), ignoreCase = true) &&
                                    engineState.coin == wallet.coinEnum()

                            WalletCardItem(
                                wallet = wallet,
                                stats = stats,
                                isEngineActiveForWallet = isEngineActiveForWallet,
                                liveDeviceHashrateHs = if (isEngineActiveForWallet) engineState.hashrateHs else 0.0,
                                liveAcceptedShares = if (isEngineActiveForWallet) engineState.acceptedShares else 0,
                                livePoolDifficulty = if (isEngineActiveForWallet) engineState.currentDifficulty else 0.0,
                                activePoolName = engineState.poolProvider.displayName,
                                spotPriceUsd = spotPrice,
                                onRefresh = { onRefreshWallet(wallet) },
                                onMineNow = { onMineWithWallet(wallet) },
                                onShowRigConfig = {
                                    configDialogTarget = StratumDialogParams(
                                        coin = wallet.coinEnum(),
                                        poolName = wallet.poolEnum().displayName,
                                        host = wallet.effectiveStratumHost(),
                                        port = wallet.effectiveStratumPort(),
                                        address = wallet.walletAddress
                                    )
                                },
                                onDelete = { onDeleteWallet(wallet) }
                            )
                        }
                    }
                }
            }

            // 3. Live Global Mining Pools Directory
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Live BTC & XMR Mining Pools",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            }

            items(globalPools, key = { "${it.provider.name}_${it.coin.name}" }) { pool ->
                TelemetryCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CoinBadge(pool.coin)
                                PulsingStatusDot(
                                    color = if (pool.online) MatrixEmerald else ThermalRed,
                                    isPulsing = pool.online
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = pool.provider.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = pool.stratumEndpoint,
                                style = MonoCodeStyle,
                                color = TelemetryCyan
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = pool.poolHashrateFormatted,
                                style = MonoMetricMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "Fee ${pool.feePercent}% · Min ${pool.minPayout}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${pool.statusDetail} · ${pool.provider.notes}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onUsePoolInMiner(pool) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TelemetryCyan.copy(alpha = 0.16f),
                                contentColor = TelemetryCyan
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Load in Miner")
                        }
                        OutlinedButton(
                            onClick = {
                                val parts = pool.stratumEndpoint.split(":")
                                configDialogTarget = StratumDialogParams(
                                    coin = pool.coin,
                                    poolName = pool.provider.displayName,
                                    host = parts.getOrNull(0).orEmpty(),
                                    port = parts.getOrNull(1)?.toIntOrNull() ?: 3333,
                                    address = ""
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rig Config")
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    configDialogTarget?.let { target ->
        StratumConfigDialog(
            coin = target.coin,
            poolName = target.poolName,
            host = target.host,
            port = target.port,
            walletAddress = target.address,
            onDismiss = { configDialogTarget = null },
            onCopied = onToast
        )
    }
}

private data class StratumDialogParams(
    val coin: CoinType,
    val poolName: String,
    val host: String,
    val port: Int,
    val address: String
)

@Composable
private fun MarketTile(
    symbol: String,
    price: String,
    delta: Double,
    accent: androidx.compose.ui.graphics.Color,
    extra: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ElevatedGraphite,
        border = BorderStroke(1.dp, RimOutline),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(symbol, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
                if (delta != 0.0) {
                    Text(
                        text = String.format("%+.2f%%", delta),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (delta >= 0) MatrixEmerald else ThermalRed
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(price, style = MonoMetricMedium, color = TextPrimary)
            Text(extra, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
    }
}

@Composable
private fun WalletCardItem(
    wallet: TrackedWallet,
    stats: WalletLiveStats?,
    isEngineActiveForWallet: Boolean,
    liveDeviceHashrateHs: Double,
    liveAcceptedShares: Int,
    livePoolDifficulty: Double,
    activePoolName: String,
    spotPriceUsd: Double,
    onRefresh: () -> Unit,
    onMineNow: () -> Unit,
    onShowRigConfig: () -> Unit,
    onDelete: () -> Unit
) {
    val coin = wallet.coinEnum()
    val unpaidUsd = (stats?.unpaidBalanceNative ?: 0.0) * spotPriceUsd
    val poolReportedHashrate = stats?.currentHashrateHs ?: 0.0

    TelemetryCard(
        borderColor = if (isEngineActiveForWallet) MatrixEmerald.copy(alpha = 0.65f) else RimOutline
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CoinBadge(coin)
                    Text(
                        text = wallet.poolEnum().displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    if (isEngineActiveForWallet) {
                        PulsingStatusDot(color = MatrixEmerald, isPulsing = true)
                        Text(
                            text = "LIVE NOW",
                            style = MaterialTheme.typography.labelSmall,
                            color = MatrixEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = wallet.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = wallet.walletAddress,
                    style = MonoCodeStyle,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row {
                IconButton(onClick = onRefresh) {
                    if (stats?.isLoading == true) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TelemetryCyan)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Sync wallet stats", tint = TelemetryCyan)
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete wallet", tint = ThermalRed)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElevatedGraphite,
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = if (isEngineActiveForWallet) "LIVE DEVICE HASHRATE" else "POOL HASHRATE",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isEngineActiveForWallet) MatrixEmerald else TextMuted
                    )
                    Text(
                        text = if (isEngineActiveForWallet) {
                            FormatUtils.formatHashrate(liveDeviceHashrateHs)
                        } else {
                            FormatUtils.formatHashrate(poolReportedHashrate)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isEngineActiveForWallet) MatrixEmerald else TelemetryCyan
                    )
                    if (isEngineActiveForWallet) {
                        Text(
                            text = "Shares accepted: $liveAcceptedShares · API: ${FormatUtils.formatHashrate(poolReportedHashrate)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElevatedGraphite,
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("UNPAID BALANCE", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(
                        text = FormatUtils.formatNative(stats?.unpaidBalanceNative ?: 0.0, coin),
                        style = MaterialTheme.typography.labelMedium,
                        color = MatrixEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (unpaidUsd > 0.0) {
                        Text(
                            text = FormatUtils.formatUsd(unpaidUsd),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        val liveDiagnosisNote = if (isEngineActiveForWallet && coin == CoinType.BTC && livePoolDifficulty >= 1000.0 && liveAcceptedShares == 0) {
            "Active on $activePoolName (Pool Diff ${FormatUtils.formatDifficulty(livePoolDifficulty)}). ASIC pools only update server hashrate after an accepted share; switch pool to NerdMiners Solo (Diff 0.001) to see rapid accepted shares on mobile."
        } else {
            stats?.statusNote
        }

        liveDiagnosisNote?.let { note ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = if (isEngineActiveForWallet && livePoolDifficulty >= 1000.0) BitcoinAmber else TextMuted
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onMineNow,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isEngineActiveForWallet) MatrixEmerald else TelemetryCyan,
                    contentColor = TextOnNeon
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (isEngineActiveForWallet) "Open Live Miner" else "Mine to Wallet",
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = onShowRigConfig,
                modifier = Modifier.weight(1f)
            ) {
                Text("Stratum Config")
            }
        }
    }
}
