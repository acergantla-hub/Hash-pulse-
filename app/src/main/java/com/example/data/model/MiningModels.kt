package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CoinType(val symbol: String, val displayName: String, val algorithm: String) {
    BTC("BTC", "Bitcoin", "SHA-256d"),
    XMR("XMR", "Monero", "RandomX");

    companion object {
        fun fromRaw(raw: String?): CoinType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BTC
    }
}

enum class PoolProvider(
    val displayName: String,
    val supportedCoins: Set<CoinType>,
    val defaultBtcHost: String,
    val defaultBtcPort: Int,
    val defaultXmrHost: String,
    val defaultXmrPort: Int,
    val poolFeePercent: Double,
    val notes: String
) {
    NERDMINER(
        displayName = "NerdMiners Solo",
        supportedCoins = setOf(CoinType.BTC),
        defaultBtcHost = "pool.nerdminers.org",
        defaultBtcPort = 3333,
        defaultXmrHost = "",
        defaultXmrPort = 0,
        poolFeePercent = 0.0,
        notes = "Ultra-low difficulty Bitcoin solo Stratum pool ideal for mobile/ESP32 experimentation."
    ),
    PUBLIC_POOL(
        displayName = "Public Pool BTC",
        supportedCoins = setOf(CoinType.BTC),
        defaultBtcHost = "public-pool.io",
        defaultBtcPort = 3333,
        defaultXmrHost = "",
        defaultXmrPort = 0,
        poolFeePercent = 0.0,
        notes = "Open-source zero-fee Bitcoin solo Stratum pool supporting micro-miners."
    ),
    KRYPTEX(
        displayName = "Kryptex Pool",
        supportedCoins = setOf(CoinType.BTC, CoinType.XMR),
        defaultBtcHost = "btc.kryptex.network",
        defaultBtcPort = 7014,
        defaultXmrHost = "xmr.kryptex.network",
        defaultXmrPort = 7029,
        poolFeePercent = 1.0,
        notes = "Kryptex multi-coin mining pool with live REST wallet stats & auto-conversion."
    ),
    SUPPORTXMR(
        displayName = "SupportXMR",
        supportedCoins = setOf(CoinType.XMR),
        defaultBtcHost = "",
        defaultBtcPort = 0,
        defaultXmrHost = "pool.supportxmr.com",
        defaultXmrPort = 3333,
        poolFeePercent = 0.6,
        notes = "High-uptime Monero PPLNS pool with public JSON wallet & worker API."
    ),
    HASHVAULT(
        displayName = "HashVault XMR",
        supportedCoins = setOf(CoinType.XMR),
        defaultBtcHost = "",
        defaultBtcPort = 0,
        defaultXmrHost = "pool.hashvault.pro",
        defaultXmrPort = 3333,
        poolFeePercent = 0.9,
        notes = "Global Monero mining pool with detailed v3 REST worker telemetry."
    ),
    CUSTOM(
        displayName = "Custom Stratum",
        supportedCoins = setOf(CoinType.BTC, CoinType.XMR),
        defaultBtcHost = "pool.nerdminer.io",
        defaultBtcPort = 3333,
        defaultXmrHost = "xmr.kryptex.network",
        defaultXmrPort = 7029,
        poolFeePercent = 1.0,
        notes = "Connect directly to any custom Stratum v1 host and TCP port."
    );

    fun hostFor(coin: CoinType): String =
        if (coin == CoinType.BTC) defaultBtcHost else defaultXmrHost

    fun portFor(coin: CoinType): Int =
        if (coin == CoinType.BTC) defaultBtcPort else defaultXmrPort

    companion object {
        fun fromRaw(raw: String?): PoolProvider =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NERDMINER

        fun forCoin(coin: CoinType): List<PoolProvider> =
            entries.filter { coin in it.supportedCoins }
    }
}

@Keep
@IgnoreExtraProperties
data class TrackedWallet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val coin: String = CoinType.BTC.name,
    val poolProvider: String = PoolProvider.NERDMINER.name,
    val walletAddress: String = "",
    val customStratumHost: String? = null,
    val customStratumPort: Int? = null,
    val rigPowerWatts: Long = 15L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun coinEnum(): CoinType = CoinType.fromRaw(coin)
    fun poolEnum(): PoolProvider = PoolProvider.fromRaw(poolProvider)

    fun effectiveStratumHost(): String {
        val custom = customStratumHost?.trim().orEmpty()
        return if (custom.isNotEmpty()) custom else poolEnum().hostFor(coinEnum())
    }

    fun effectiveStratumPort(): Int {
        val custom = customStratumPort
        return if (custom != null && custom in 1..65535) custom else poolEnum().portFor(coinEnum())
    }
}

@Keep
@IgnoreExtraProperties
data class MinerPreferences(
    @DocumentId val id: String = "settings",
    val userId: String = "",
    val electricityCostPerKwh: Double = 0.12,
    val maxTempCelsius: Long = 42L,
    val minBatteryPercent: Long = 20L,
    val threadCount: Long = 2L,
    val defaultCoin: String = CoinType.BTC.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun defaultCoinEnum(): CoinType = CoinType.fromRaw(defaultCoin)
}

enum class EngineConnectionState(val label: String) {
    IDLE("IDLE"),
    CONNECTING("CONNECTING"),
    SUBSCRIBED("SUBSCRIBED"),
    MINING("HASHING LIVE"),
    XMR_STREAMING("LIVE JOBS + BENCH"),
    THERMAL_PAUSED("THERMAL GUARD"),
    BATTERY_PAUSED("BATTERY GUARD"),
    ERROR("DISCONNECTED")
}

enum class LogSeverity { INFO, SUCCESS, WARN, ERROR }

data class StratumLogLine(
    val id: Long,
    val timestamp: String,
    val tag: String,
    val message: String,
    val severity: LogSeverity = LogSeverity.INFO
)

data class XmrJobSnapshot(
    val jobId: String = "",
    val height: Long = 0L,
    val targetHex: String = "",
    val seedHashPrefix: String = "",
    val blobPrefix: String = ""
)

data class MiningEngineState(
    val connectionState: EngineConnectionState = EngineConnectionState.IDLE,
    val coin: CoinType = CoinType.BTC,
    val poolProvider: PoolProvider = PoolProvider.NERDMINER,
    val stratumHost: String = "pool.nerdminers.org",
    val stratumPort: Int = 3333,
    val workerLogin: String = "",
    val workerName: String = "android_lab",
    val hashrateHs: Double = 0.0,
    val peakHashrateHs: Double = 0.0,
    val totalHashes: Long = 0L,
    val currentJobId: String = "--",
    val currentDifficulty: Double = 0.0,
    val bestDifficultyHit: Double = 0.0,
    val acceptedShares: Int = 0,
    val rejectedShares: Int = 0,
    val activeThreads: Int = 2,
    val maxAvailableThreads: Int = Runtime.getRuntime().availableProcessors().coerceIn(1, 16),
    val batteryTempC: Float = 0f,
    val batteryPercent: Int = 100,
    val batteryCharging: Boolean = false,
    val sessionUptimeSec: Long = 0L,
    val hashrateHistory: List<Double> = emptyList(),
    val terminalLogs: List<StratumLogLine> = emptyList(),
    val xmrJob: XmrJobSnapshot? = null,
    val isMoneroVirtualSandbox: Boolean = true,
    val statusBanner: String? = null
)

data class MarketSnapshot(
    val btcUsd: Double = 0.0,
    val btcChange24h: Double = 0.0,
    val xmrUsd: Double = 0.0,
    val xmrChange24h: Double = 0.0,
    val btcNetworkHashrateEh: Double = 0.0,
    val btcNetworkDifficulty: Double = 0.0,
    val xmrNetworkDifficulty: Double = 0.0,
    val lastUpdatedLabel: String = "--",
    val errorMessage: String? = null
)

data class PoolGlobalStats(
    val provider: PoolProvider,
    val coin: CoinType,
    val poolHashrateFormatted: String,
    val poolHashrateHs: Double,
    val activeMiners: Int,
    val networkDifficulty: Double,
    val feePercent: Double,
    val minPayout: String,
    val stratumEndpoint: String,
    val online: Boolean,
    val statusDetail: String = "Live"
)

data class WorkerTelemetry(
    val name: String,
    val hashrateHs: Double,
    val online: Boolean
)

data class PayoutEntry(
    val amountNative: Double,
    val timestampSec: Long,
    val txHash: String
)

data class WalletLiveStats(
    val walletId: String,
    val currentHashrateHs: Double = 0.0,
    val averageHashrateHs: Double = 0.0,
    val unpaidBalanceNative: Double = 0.0,
    val totalPaidNative: Double = 0.0,
    val validShares: Long = 0L,
    val activeWorkers: Int = 0,
    val workers: List<WorkerTelemetry> = emptyList(),
    val payouts: List<PayoutEntry> = emptyList(),
    val hashrateSeries: List<Double> = emptyList(),
    val isLoading: Boolean = false,
    val statusNote: String? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
