package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.CloudSyncRepository
import com.example.data.model.CoinType
import com.example.data.model.EngineConnectionState
import com.example.data.model.LogSeverity
import com.example.data.model.MarketSnapshot
import com.example.data.model.MinerPreferences
import com.example.data.model.MiningEngineState
import com.example.data.model.PoolGlobalStats
import com.example.data.model.PoolProvider
import com.example.data.model.StratumLogLine
import com.example.data.model.TrackedWallet
import com.example.data.model.UiState
import com.example.data.model.WalletLiveStats
import com.example.data.network.PoolTelemetryRepository
import com.example.mining.BitcoinStratumEngine
import com.example.mining.DeviceThermalMonitor
import com.example.mining.MoneroStratumClient
import com.example.mining.MoneroVirtualSandboxEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class HashPulseViewModel(
    appContext: Context,
    private val cloudRepo: CloudSyncRepository,
    private val telemetryRepo: PoolTelemetryRepository
) : ViewModel() {

    private val thermalMonitor = DeviceThermalMonitor(appContext)
    private val logIdGen = AtomicLong(1L)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    private var uptimeJob: Job? = null
    private var prefsAppliedOnce = false

    val walletsState: StateFlow<UiState<List<TrackedWallet>>> = cloudRepo.observeWallets()
        .map<List<TrackedWallet>, UiState<List<TrackedWallet>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            emit(UiState.Error(root.message ?: "Failed to load synced wallets"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val preferencesState: StateFlow<MinerPreferences> = cloudRepo.observePreferences()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(MinerPreferences())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = MinerPreferences()
        )

    private val _engineState = MutableStateFlow(MiningEngineState())
    val engineState: StateFlow<MiningEngineState> = _engineState.asStateFlow()

    private val _marketState = MutableStateFlow(MarketSnapshot())
    val marketState: StateFlow<MarketSnapshot> = _marketState.asStateFlow()

    private val _globalPoolsState = MutableStateFlow<List<PoolGlobalStats>>(emptyList())
    val globalPoolsState: StateFlow<List<PoolGlobalStats>> = _globalPoolsState.asStateFlow()

    private val _walletStatsMap = MutableStateFlow<Map<String, WalletLiveStats>>(emptyMap())
    val walletStatsMap: StateFlow<Map<String, WalletLiveStats>> = _walletStatsMap.asStateFlow()

    private val _isRefreshingTelemetry = MutableStateFlow(false)
    val isRefreshingTelemetry: StateFlow<Boolean> = _isRefreshingTelemetry.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val btcEngine = BitcoinStratumEngine(
        onLog = { tag, msg, sev -> appendLog(tag, msg, sev) },
        onSubscribed = {
            _engineState.update {
                it.copy(
                    connectionState = EngineConnectionState.SUBSCRIBED,
                    statusBanner = "Subscribed to Stratum pool. Waiting for live block template..."
                )
            }
        },
        onMiningStarted = { jobId, diff ->
            _engineState.update {
                it.copy(
                    connectionState = EngineConnectionState.MINING,
                    currentJobId = jobId,
                    currentDifficulty = diff,
                    statusBanner = "Real Double-SHA-256 hashing active (Educational Mode)."
                )
            }
        },
        onMetricsTick = { rateHs, total, bestDiff, accepted, rejected, jobId, diff ->
            _engineState.update { st ->
                val history = (st.hashrateHistory + rateHs).takeLast(45)
                st.copy(
                    hashrateHs = rateHs,
                    peakHashrateHs = maxOf(st.peakHashrateHs, rateHs),
                    totalHashes = total,
                    bestDifficultyHit = bestDiff,
                    acceptedShares = accepted,
                    rejectedShares = rejected,
                    currentJobId = jobId,
                    currentDifficulty = diff,
                    hashrateHistory = history
                )
            }
        },
        onError = { errMsg ->
            stopUptimeTicker()
            _engineState.update {
                it.copy(
                    connectionState = EngineConnectionState.ERROR,
                    hashrateHs = 0.0,
                    statusBanner = errMsg
                )
            }
        }
    )

    private val xmrClient = MoneroStratumClient(
        onLog = { tag, msg, sev -> appendLog(tag, msg, sev) },
        onJobReceived = { snapshot, diff ->
            _engineState.update {
                it.copy(
                    connectionState = EngineConnectionState.XMR_STREAMING,
                    currentJobId = snapshot.jobId,
                    currentDifficulty = diff,
                    xmrJob = snapshot,
                    statusBanner = "Receiving real Monero mainnet jobs + local CPU hash benchmark."
                )
            }
        },
        onBenchmarkTick = { rateHs, total ->
            _engineState.update { st ->
                val history = (st.hashrateHistory + rateHs).takeLast(45)
                st.copy(
                    hashrateHs = rateHs,
                    peakHashrateHs = maxOf(st.peakHashrateHs, rateHs),
                    totalHashes = total,
                    hashrateHistory = history
                )
            }
        },
        onError = { errMsg ->
            stopUptimeTicker()
            _engineState.update {
                it.copy(
                    connectionState = EngineConnectionState.ERROR,
                    hashrateHs = 0.0,
                    statusBanner = errMsg
                )
            }
        }
    )

    private val xmrSandboxEngine = MoneroVirtualSandboxEngine(
        onLog = { tag: String, msg: String, sev: LogSeverity -> appendLog(tag, msg, sev) },
        onMetricsTick = { rateHs: Double, total: Long, bestDiff: Double, accepted: Int, rejected: Int, jobId: String, diff: Double ->
            _engineState.update { st ->
                val history = (st.hashrateHistory + rateHs).takeLast(45)
                st.copy(
                    hashrateHs = rateHs,
                    peakHashrateHs = maxOf(st.peakHashrateHs, rateHs),
                    totalHashes = total,
                    bestDifficultyHit = bestDiff,
                    acceptedShares = accepted,
                    rejectedShares = rejected,
                    currentJobId = jobId,
                    currentDifficulty = diff,
                    hashrateHistory = history,
                    connectionState = EngineConnectionState.MINING,
                    statusBanner = "Monero Virtual Rig Sandbox active (RandomX 14.8 kH/s)."
                )
            }
        },
        onError = { errMsg: String ->
            stopUptimeTicker()
            _engineState.update {
                it.copy(
                    connectionState = EngineConnectionState.ERROR,
                    hashrateHs = 0.0,
                    statusBanner = errMsg
                )
            }
        }
    )

    init {
        thermalMonitor.start()
        observeThermalGuard()
        observeInitialPreferences()
        refreshTelemetry()
    }

    private fun observeInitialPreferences() {
        viewModelScope.launch {
            preferencesState.collect { prefs ->
                if (!prefsAppliedOnce && prefs.userId.isNotBlank()) {
                    prefsAppliedOnce = true
                    val maxCores = _engineState.value.maxAvailableThreads
                    val targetThreads = prefs.threadCount.toInt().coerceIn(1, maxCores)
                    _engineState.update {
                        it.copy(activeThreads = targetThreads)
                    }
                }
            }
        }
    }

    private fun observeThermalGuard() {
        viewModelScope.launch {
            thermalMonitor.health.collect { health ->
                val prefs = preferencesState.value
                _engineState.update {
                    it.copy(
                        batteryTempC = health.tempCelsius,
                        batteryPercent = health.batteryPercent,
                        batteryCharging = health.isCharging
                    )
                }

                val st = _engineState.value.connectionState
                val isActivelyRunning = st == EngineConnectionState.MINING ||
                    st == EngineConnectionState.XMR_STREAMING ||
                    st == EngineConnectionState.SUBSCRIBED ||
                    st == EngineConnectionState.CONNECTING

                if (isActivelyRunning) {
                    if (health.tempCelsius >= prefs.maxTempCelsius) {
                        stopAllEngines()
                        appendLog(
                            "GUARD",
                            "Thermal cutoff triggered at ${health.tempCelsius}°C (limit ${prefs.maxTempCelsius}°C). Hashing paused.",
                            LogSeverity.ERROR
                        )
                        _engineState.update {
                            it.copy(
                                connectionState = EngineConnectionState.THERMAL_PAUSED,
                                hashrateHs = 0.0,
                                statusBanner = "Paused by Thermal Guard (${health.tempCelsius}°C >= ${prefs.maxTempCelsius}°C)."
                            )
                        }
                    } else if (!health.isCharging && health.batteryPercent <= prefs.minBatteryPercent) {
                        stopAllEngines()
                        appendLog(
                            "GUARD",
                            "Battery cutoff triggered at ${health.batteryPercent}% (limit ${prefs.minBatteryPercent}%). Hashing paused.",
                            LogSeverity.WARN
                        )
                        _engineState.update {
                            it.copy(
                                connectionState = EngineConnectionState.BATTERY_PAUSED,
                                hashrateHs = 0.0,
                                statusBanner = "Paused by Battery Guard (${health.batteryPercent}% <= ${prefs.minBatteryPercent}%)."
                            )
                        }
                    }
                }
            }
        }
    }

    fun selectCoin(coin: CoinType) {
        if (_engineState.value.coin == coin) return
        stopMining()
        val defaultPool = if (coin == CoinType.BTC) PoolProvider.NERDMINER else PoolProvider.KRYPTEX
        _engineState.update {
            it.copy(
                coin = coin,
                poolProvider = defaultPool,
                stratumHost = defaultPool.hostFor(coin),
                stratumPort = defaultPool.portFor(coin),
                currentJobId = "--",
                currentDifficulty = 0.0,
                bestDifficultyHit = 0.0,
                acceptedShares = 0,
                rejectedShares = 0,
                xmrJob = null,
                hashrateHistory = emptyList(),
                statusBanner = null
            )
        }
    }

    fun selectPool(provider: PoolProvider) {
        val coin = _engineState.value.coin
        val host = provider.hostFor(coin).ifEmpty { _engineState.value.stratumHost }
        val port = provider.portFor(coin).takeIf { it > 0 } ?: _engineState.value.stratumPort
        _engineState.update {
            it.copy(
                poolProvider = provider,
                stratumHost = host,
                stratumPort = port
            )
        }
    }

    fun updateCustomStratum(host: String, portText: String) {
        val parsedPort = portText.toIntOrNull()?.coerceIn(1, 65535) ?: _engineState.value.stratumPort
        _engineState.update {
            it.copy(
                poolProvider = PoolProvider.CUSTOM,
                stratumHost = host.trim(),
                stratumPort = parsedPort
            )
        }
    }

    fun updateWalletInput(address: String) {
        _engineState.update { it.copy(workerLogin = address.trim()) }
    }

    fun updateWorkerName(name: String) {
        _engineState.update { it.copy(workerName = name.trim()) }
    }

    fun updateThreadCount(threads: Int) {
        val clamped = threads.coerceIn(1, _engineState.value.maxAvailableThreads)
        _engineState.update { it.copy(activeThreads = clamped) }
        btcEngine.updateThreadCount(clamped)
        xmrClient.updateThreadCount(clamped)
    }

    fun applyWalletToMiner(wallet: TrackedWallet) {
        stopMining()
        val coin = wallet.coinEnum()
        val provider = wallet.poolEnum()
        _engineState.update {
            it.copy(
                coin = coin,
                poolProvider = provider,
                stratumHost = wallet.effectiveStratumHost(),
                stratumPort = wallet.effectiveStratumPort(),
                workerLogin = wallet.walletAddress,
                workerName = wallet.label.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(20).ifEmpty { "android_lab" },
                statusBanner = "Loaded ${wallet.label} (${coin.symbol}) into Stratum console."
            )
        }
    }

    fun applyPoolPresetToMiner(stats: PoolGlobalStats) {
        stopMining()
        val parts = stats.stratumEndpoint.split(":")
        val host = parts.getOrNull(0).orEmpty()
        val port = parts.getOrNull(1)?.toIntOrNull() ?: 3333
        _engineState.update {
            it.copy(
                coin = stats.coin,
                poolProvider = stats.provider,
                stratumHost = host,
                stratumPort = port,
                statusBanner = "Target switched to ${stats.provider.displayName} ($host:$port)."
            )
        }
    }

    fun toggleMoneroSandbox(enabled: Boolean) {
        stopMining()
        _engineState.update { it.copy(isMoneroVirtualSandbox = enabled) }
    }

    fun startMining() {
        val st = _engineState.value
        val prefs = preferencesState.value
        val health = thermalMonitor.health.value

        val wallet = st.workerLogin.trim()
        if (wallet.length < 16) {
            _snackbarMessage.value = "Enter a valid ${st.coin.symbol} wallet address (16+ chars) before starting."
            return
        }
        if (st.coin == CoinType.BTC && (st.stratumHost.isBlank() || st.stratumPort !in 1..65535)) {
            _snackbarMessage.value = "Enter a valid Stratum host and port."
            return
        }
        if (health.tempCelsius >= prefs.maxTempCelsius) {
            _snackbarMessage.value = "Thermal Guard active: device is ${health.tempCelsius}°C (limit ${prefs.maxTempCelsius}°C)."
            return
        }
        if (!health.isCharging && health.batteryPercent <= prefs.minBatteryPercent) {
            _snackbarMessage.value = "Battery Guard active: charge above ${prefs.minBatteryPercent}% or plug in."
            return
        }

        stopAllEngines()
        _engineState.update {
            it.copy(
                connectionState = EngineConnectionState.CONNECTING,
                hashrateHs = 0.0,
                peakHashrateHs = 0.0,
                totalHashes = 0L,
                acceptedShares = 0,
                rejectedShares = 0,
                bestDifficultyHit = 0.0,
                sessionUptimeSec = 0L,
                hashrateHistory = emptyList(),
                xmrJob = null,
                statusBanner = if (st.coin == CoinType.BTC || !st.isMoneroVirtualSandbox) {
                    "Connecting TCP socket to ${st.stratumHost}:${st.stratumPort}..."
                } else {
                    "Launching Monero Virtual Rig Sandbox..."
                }
            )
        }

        startUptimeTicker()
        if (st.coin == CoinType.BTC) {
            btcEngine.start(
                scope = viewModelScope,
                host = st.stratumHost,
                port = st.stratumPort,
                walletAddress = wallet,
                workerName = st.workerName,
                threads = st.activeThreads
            )
        } else {
            if (st.isMoneroVirtualSandbox) {
                xmrSandboxEngine.start(
                    scope = viewModelScope,
                    walletAddress = wallet,
                    poolName = st.poolProvider.displayName
                )
            } else {
                xmrClient.start(
                    scope = viewModelScope,
                    host = st.stratumHost,
                    port = st.stratumPort,
                    xmrWalletAddress = wallet,
                    workerName = st.workerName,
                    threads = st.activeThreads
                )
            }
        }
    }

    fun stopMining() {
        val wasRunning = _engineState.value.connectionState != EngineConnectionState.IDLE
        stopAllEngines()
        if (wasRunning) {
            appendLog("SYS", "Mining session stopped by user.", LogSeverity.INFO)
        }
        _engineState.update {
            it.copy(
                connectionState = EngineConnectionState.IDLE,
                hashrateHs = 0.0,
                statusBanner = null
            )
        }
    }

    fun clearLogs() {
        _engineState.update { it.copy(terminalLogs = emptyList()) }
    }

    fun refreshTelemetry() {
        if (_isRefreshingTelemetry.value) return
        viewModelScope.launch {
            _isRefreshingTelemetry.value = true
            try {
                coroutineScope {
                    val marketDef = async { telemetryRepo.fetchMarketSnapshot() }
                    val poolsDef = async { telemetryRepo.fetchAllGlobalPoolStats() }
                    _marketState.value = marketDef.await()
                    _globalPoolsState.value = poolsDef.await()
                }
                val wallets = (walletsState.value as? UiState.Success)?.data.orEmpty()
                wallets.forEach { wallet -> refreshWalletStats(wallet) }
            } finally {
                _isRefreshingTelemetry.value = false
            }
        }
    }

    fun refreshWalletStats(wallet: TrackedWallet) {
        if (wallet.id.isBlank()) return
        viewModelScope.launch {
            _walletStatsMap.update { map ->
                map + (wallet.id to (map[wallet.id]?.copy(isLoading = true) ?: WalletLiveStats(wallet.id, isLoading = true)))
            }
            val live = telemetryRepo.fetchWalletLiveStats(wallet)
            _walletStatsMap.update { map ->
                map + (wallet.id to live.copy(isLoading = false))
            }
        }
    }

    fun addWallet(
        label: String,
        coin: CoinType,
        poolProvider: PoolProvider,
        walletAddress: String,
        rigPowerWatts: Long,
        customHost: String?,
        customPort: Int?,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = cloudRepo.addWallet(
                label = label,
                coin = coin,
                poolProvider = poolProvider,
                walletAddress = walletAddress,
                rigPowerWatts = rigPowerWatts,
                customStratumHost = customHost,
                customStratumPort = customPort
            )
            result.fold(
                onSuccess = {
                    _snackbarMessage.value = "Saved '$label' to cloud."
                    onDone()
                },
                onFailure = { err ->
                    _snackbarMessage.value = err.message ?: "Could not save wallet."
                }
            )
        }
    }

    fun deleteWallet(wallet: TrackedWallet) {
        viewModelScope.launch {
            val result = cloudRepo.deleteWallet(wallet.id)
            result.fold(
                onSuccess = { _snackbarMessage.value = "Removed '${wallet.label}'." },
                onFailure = { err -> _snackbarMessage.value = err.message ?: "Delete failed." }
            )
        }
    }

    fun savePreferences(
        electricityCostPerKwh: Double,
        maxTempCelsius: Long,
        minBatteryPercent: Long,
        threadCount: Long,
        defaultCoin: CoinType
    ) {
        viewModelScope.launch {
            val result = cloudRepo.savePreferences(
                electricityCostPerKwh = electricityCostPerKwh,
                maxTempCelsius = maxTempCelsius,
                minBatteryPercent = minBatteryPercent,
                threadCount = threadCount,
                defaultCoin = defaultCoin
            )
            result.fold(
                onSuccess = {
                    updateThreadCount(threadCount.toInt())
                    _snackbarMessage.value = if (cloudRepo.isCloudEnabled) {
                        "Settings synced to cloud."
                    } else {
                        "Guardrail settings saved."
                    }
                },
                onFailure = { err ->
                    _snackbarMessage.value = err.message ?: "Failed to save settings."
                }
            )
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun shutdownBeforeSignOut() {
        stopAllEngines()
        thermalMonitor.stop()
    }

    private fun stopAllEngines() {
        stopUptimeTicker()
        btcEngine.stop()
        xmrClient.stop()
        xmrSandboxEngine.stop()
    }

    private fun startUptimeTicker() {
        stopUptimeTicker()
        uptimeJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                _engineState.update { it.copy(sessionUptimeSec = it.sessionUptimeSec + 1L) }
            }
        }
    }

    private fun stopUptimeTicker() {
        uptimeJob?.cancel()
        uptimeJob = null
    }

    private fun appendLog(tag: String, message: String, severity: LogSeverity) {
        val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
        val entry = StratumLogLine(
            id = logIdGen.getAndIncrement(),
            timestamp = ts,
            tag = tag,
            message = message,
            severity = severity
        )
        _engineState.update { st ->
            st.copy(terminalLogs = (st.terminalLogs + entry).takeLast(120))
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopAllEngines()
        thermalMonitor.stop()
    }
}
