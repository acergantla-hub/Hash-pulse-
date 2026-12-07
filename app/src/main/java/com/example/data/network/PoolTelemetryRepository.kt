package com.example.data.network

import com.example.data.model.CoinType
import com.example.data.model.MarketSnapshot
import com.example.data.model.PayoutEntry
import com.example.data.model.PoolGlobalStats
import com.example.data.model.PoolProvider
import com.example.data.model.TrackedWallet
import com.example.data.model.WalletLiveStats
import com.example.data.model.WorkerTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class PoolTelemetryRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private suspend fun fetchString(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "HashPulse-Android/1.0")
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchMarketSnapshot(): MarketSnapshot = coroutineScope {
        val krakenDeferred = async {
            fetchString("https://api.kraken.com/0/public/Ticker?pair=XBTUSD,XMRUSD")
        }
        val mempoolDeferred = async {
            fetchString("https://mempool.space/api/v1/mining/hashrate/1w")
        }
        val xmrNetDeferred = async {
            fetchString("https://www.supportxmr.com/api/network/stats")
        }

        val krakenRaw = krakenDeferred.await()
        val mempoolRaw = mempoolDeferred.await()
        val xmrNetRaw = xmrNetDeferred.await()

        var btcPrice = 0.0
        var btcChange = 0.0
        var xmrPrice = 0.0
        var xmrChange = 0.0

        if (krakenRaw != null) {
            try {
                val result = JSONObject(krakenRaw).optJSONObject("result")
                if (result != null) {
                    val btcObj = result.optJSONObject("XXBTZUSD") ?: result.optJSONObject("XBTUSD")
                    if (btcObj != null) {
                        btcPrice = btcObj.optJSONArray("c")?.optDouble(0, 0.0) ?: 0.0
                        val open = btcObj.optDouble("o", 0.0)
                        if (open > 0.0) btcChange = ((btcPrice - open) / open) * 100.0
                    }
                    val xmrObj = result.optJSONObject("XXMRZUSD") ?: result.optJSONObject("XMRUSD")
                    if (xmrObj != null) {
                        xmrPrice = xmrObj.optJSONArray("c")?.optDouble(0, 0.0) ?: 0.0
                        val open = xmrObj.optDouble("o", 0.0)
                        if (open > 0.0) xmrChange = ((xmrPrice - open) / open) * 100.0
                    }
                }
            } catch (_: Exception) {
            }
        }

        var btcHashEh = 0.0
        var btcDiff = 0.0
        if (mempoolRaw != null) {
            try {
                val obj = JSONObject(mempoolRaw)
                val currentHash = obj.optDouble("currentHashrate", 0.0)
                if (currentHash > 0.0) btcHashEh = currentHash / 1e18
                btcDiff = obj.optDouble("currentDifficulty", 0.0)
            } catch (_: Exception) {
            }
        }

        var xmrDiff = 0.0
        if (xmrNetRaw != null) {
            try {
                val obj = JSONObject(xmrNetRaw)
                xmrDiff = obj.optDouble("difficulty", 0.0)
            } catch (_: Exception) {
            }
        }

        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val errorNote = if (btcPrice == 0.0 && xmrPrice == 0.0) {
            "Could not reach live market feeds. Pull to retry."
        } else {
            null
        }

        MarketSnapshot(
            btcUsd = btcPrice,
            btcChange24h = btcChange,
            xmrUsd = xmrPrice,
            xmrChange24h = xmrChange,
            btcNetworkHashrateEh = btcHashEh,
            btcNetworkDifficulty = btcDiff,
            xmrNetworkDifficulty = xmrDiff,
            lastUpdatedLabel = timeFmt.format(Date()),
            errorMessage = errorNote
        )
    }

    suspend fun fetchAllGlobalPoolStats(): List<PoolGlobalStats> = coroutineScope {
        val kryptexBtc = async { fetchKryptexPool(CoinType.BTC) }
        val kryptexXmr = async { fetchKryptexPool(CoinType.XMR) }
        val supportXmr = async { fetchSupportXmrPool() }
        val hashVaultXmr = async { fetchHashVaultPool() }

        listOf(
            PoolGlobalStats(
                provider = PoolProvider.NERDMINER,
                coin = CoinType.BTC,
                poolHashrateFormatted = "Solo Micro-Pool",
                poolHashrateHs = 0.0,
                activeMiners = 0,
                networkDifficulty = 0.0,
                feePercent = 0.0,
                minPayout = "Full Block Reward",
                stratumEndpoint = "pool.nerdminers.org:3333",
                online = true,
                statusDetail = "Recommended for Android SHA-256 Lab"
            ),
            PoolGlobalStats(
                provider = PoolProvider.PUBLIC_POOL,
                coin = CoinType.BTC,
                poolHashrateFormatted = "Open Solo Stratum",
                poolHashrateHs = 0.0,
                activeMiners = 0,
                networkDifficulty = 0.0,
                feePercent = 0.0,
                minPayout = "Full Block Reward",
                stratumEndpoint = "public-pool.io:3333",
                online = true,
                statusDetail = "0% Fee Open-Source Solo Pool"
            ),
            kryptexBtc.await(),
            kryptexXmr.await(),
            supportXmr.await(),
            hashVaultXmr.await()
        )
    }

    private suspend fun fetchKryptexPool(coin: CoinType): PoolGlobalStats {
        val slug = if (coin == CoinType.BTC) "btc" else "xmr"
        val raw = fetchString("https://pool.kryptex.com/$slug/api/v1/pool/info")
        val endpoint = if (coin == CoinType.BTC) "btc.kryptex.network:7014" else "xmr.kryptex.network:7029"
        if (raw != null) {
            try {
                val obj = JSONObject(raw)
                val poolHash = obj.optDouble("pool_hashrate", obj.optDouble("hashrate", 0.0))
                val miners = obj.optInt("miners", obj.optInt("workers", 0))
                val diff = obj.optDouble("difficulty", obj.optDouble("network_difficulty", 0.0))
                val fee = obj.optDouble("fee", 1.0)
                val minPay = obj.optString("min_payout", if (coin == CoinType.BTC) "0.0002 BTC" else "0.01 XMR")
                return PoolGlobalStats(
                    provider = PoolProvider.KRYPTEX,
                    coin = coin,
                    poolHashrateFormatted = if (poolHash > 0) FormatUtils.formatHashrate(poolHash) else "Live API",
                    poolHashrateHs = poolHash,
                    activeMiners = miners,
                    networkDifficulty = diff,
                    feePercent = fee,
                    minPayout = minPay,
                    stratumEndpoint = endpoint,
                    online = true,
                    statusDetail = "Live via pool.kryptex.com"
                )
            } catch (_: Exception) {
            }
        }
        return PoolGlobalStats(
            provider = PoolProvider.KRYPTEX,
            coin = coin,
            poolHashrateFormatted = "--",
            poolHashrateHs = 0.0,
            activeMiners = 0,
            networkDifficulty = 0.0,
            feePercent = 1.0,
            minPayout = if (coin == CoinType.BTC) "0.0002 BTC" else "0.01 XMR",
            stratumEndpoint = endpoint,
            online = false,
            statusDetail = "API unreachable"
        )
    }

    private suspend fun fetchSupportXmrPool(): PoolGlobalStats {
        val raw = fetchString("https://www.supportxmr.com/api/pool/stats")
        if (raw != null) {
            try {
                val root = JSONObject(raw)
                val stats = root.optJSONObject("pool_statistics") ?: root
                val hash = stats.optDouble("hashRate", 0.0)
                val miners = stats.optInt("miners", 0)
                return PoolGlobalStats(
                    provider = PoolProvider.SUPPORTXMR,
                    coin = CoinType.XMR,
                    poolHashrateFormatted = FormatUtils.formatHashrate(hash),
                    poolHashrateHs = hash,
                    activeMiners = miners,
                    networkDifficulty = 0.0,
                    feePercent = 0.6,
                    minPayout = "0.1 XMR",
                    stratumEndpoint = "pool.supportxmr.com:3333",
                    online = true,
                    statusDetail = "Live via supportxmr.com"
                )
            } catch (_: Exception) {
            }
        }
        return PoolGlobalStats(
            provider = PoolProvider.SUPPORTXMR,
            coin = CoinType.XMR,
            poolHashrateFormatted = "--",
            poolHashrateHs = 0.0,
            activeMiners = 0,
            networkDifficulty = 0.0,
            feePercent = 0.6,
            minPayout = "0.1 XMR",
            stratumEndpoint = "pool.supportxmr.com:3333",
            online = false,
            statusDetail = "API unreachable"
        )
    }

    private suspend fun fetchHashVaultPool(): PoolGlobalStats {
        val raw = fetchString("https://api.hashvault.pro/v3/monero/pool/stats")
            ?: fetchString("https://api.hashvault.pro/v3/monero")
        if (raw != null) {
            try {
                val root = JSONObject(raw)
                val poolStats = root.optJSONObject("pool_statistics")
                    ?: root.optJSONObject("collective")
                    ?: root
                val hash = poolStats.optDouble("hashRate", poolStats.optDouble("hashrate", 0.0))
                val miners = poolStats.optInt("miners", 0)
                return PoolGlobalStats(
                    provider = PoolProvider.HASHVAULT,
                    coin = CoinType.XMR,
                    poolHashrateFormatted = if (hash > 0) FormatUtils.formatHashrate(hash) else "Live API",
                    poolHashrateHs = hash,
                    activeMiners = miners,
                    networkDifficulty = 0.0,
                    feePercent = 0.9,
                    minPayout = "0.01 XMR",
                    stratumEndpoint = "pool.hashvault.pro:3333",
                    online = true,
                    statusDetail = "Live via api.hashvault.pro"
                )
            } catch (_: Exception) {
            }
        }
        return PoolGlobalStats(
            provider = PoolProvider.HASHVAULT,
            coin = CoinType.XMR,
            poolHashrateFormatted = "--",
            poolHashrateHs = 0.0,
            activeMiners = 0,
            networkDifficulty = 0.0,
            feePercent = 0.9,
            minPayout = "0.01 XMR",
            stratumEndpoint = "pool.hashvault.pro:3333",
            online = false,
            statusDetail = "API unreachable"
        )
    }

    suspend fun fetchWalletLiveStats(wallet: TrackedWallet): WalletLiveStats {
        val address = wallet.walletAddress.trim()
        return when (wallet.poolEnum()) {
            PoolProvider.KRYPTEX -> fetchKryptexWallet(wallet.id, wallet.coinEnum(), address)
            PoolProvider.SUPPORTXMR -> fetchSupportXmrWallet(wallet.id, address)
            PoolProvider.HASHVAULT -> fetchHashVaultWallet(wallet.id, address)
            PoolProvider.NERDMINER, PoolProvider.PUBLIC_POOL, PoolProvider.CUSTOM -> {
                WalletLiveStats(
                    walletId = wallet.id,
                    statusNote = "Solo Stratum target (${wallet.effectiveStratumHost()}:${wallet.effectiveStratumPort()}). Use Miner tab to hash live."
                )
            }
        }
    }

    private suspend fun fetchKryptexWallet(
        walletId: String,
        coin: CoinType,
        address: String
    ): WalletLiveStats = coroutineScope {
        val slug = if (coin == CoinType.BTC) "btc" else "xmr"
        val balanceDef = async { fetchString("https://pool.kryptex.com/$slug/api/v1/miner/balance/$address") }
        val chartDef = async { fetchString("https://pool.kryptex.com/$slug/api/v1/miner/chart/$address") }
        val payoutsDef = async { fetchString("https://pool.kryptex.com/$slug/api/v1/miner/payouts/$address") }

        val balRaw = balanceDef.await()
        val chartRaw = chartDef.await()
        val payRaw = payoutsDef.await()

        var unpaid = 0.0
        var totalPaid = 0.0
        var currentHash = 0.0
        var avgHash = 0.0
        var workersCount = 0
        val series = mutableListOf<Double>()
        val payouts = mutableListOf<PayoutEntry>()

        if (balRaw != null) {
            try {
                val obj = JSONObject(balRaw)
                unpaid = obj.optDouble("unpaid", obj.optDouble("balance", 0.0))
                totalPaid = obj.optDouble("paid", obj.optDouble("total_paid", 0.0))
                currentHash = obj.optDouble("hashrate", 0.0)
                workersCount = obj.optInt("workers", 0)
            } catch (_: Exception) {
            }
        }

        if (chartRaw != null) {
            try {
                val arr = if (chartRaw.trim().startsWith("[")) {
                    JSONArray(chartRaw)
                } else {
                    JSONObject(chartRaw).optJSONArray("data") ?: JSONArray()
                }
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val h = item.optDouble("hashrate", item.optDouble("avg_hashrate", 0.0))
                    series.add(h)
                }
                if (series.isNotEmpty()) {
                    if (currentHash == 0.0) currentHash = series.last()
                    avgHash = series.average()
                }
            } catch (_: Exception) {
            }
        }

        if (payRaw != null) {
            try {
                val arr = if (payRaw.trim().startsWith("[")) {
                    JSONArray(payRaw)
                } else {
                    JSONObject(payRaw).optJSONArray("data") ?: JSONArray()
                }
                for (i in 0 until minOf(arr.length(), 10)) {
                    val item = arr.optJSONObject(i) ?: continue
                    payouts.add(
                        PayoutEntry(
                            amountNative = item.optDouble("amount", 0.0),
                            timestampSec = item.optLong("timestamp", 0L),
                            txHash = item.optString("tx_hash", item.optString("txid", ""))
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }

        WalletLiveStats(
            walletId = walletId,
            currentHashrateHs = currentHash,
            averageHashrateHs = avgHash,
            unpaidBalanceNative = unpaid,
            totalPaidNative = totalPaid,
            activeWorkers = workersCount,
            payouts = payouts,
            hashrateSeries = series,
            statusNote = if (balRaw == null) "No active Kryptex Pool history yet for this address." else "Synced from Kryptex Pool API"
        )
    }

    private suspend fun fetchSupportXmrWallet(walletId: String, address: String): WalletLiveStats = coroutineScope {
        val statsDef = async { fetchString("https://www.supportxmr.com/api/miner/$address/stats") }
        val paysDef = async { fetchString("https://www.supportxmr.com/api/miner/$address/payments") }

        val statsRaw = statsDef.await()
        val paysRaw = paysDef.await()

        var hash = 0.0
        var amtDue = 0.0
        var amtPaid = 0.0
        var validShares = 0L
        val payouts = mutableListOf<PayoutEntry>()

        if (statsRaw != null) {
            try {
                val obj = JSONObject(statsRaw)
                hash = obj.optDouble("hash", 0.0)
                // SupportXMR returns atomic units (1 XMR = 1e12 piconero)
                amtDue = obj.optDouble("amtDue", 0.0) / 1e12
                amtPaid = obj.optDouble("amtPaid", 0.0) / 1e12
                validShares = obj.optLong("validShares", 0L)
            } catch (_: Exception) {
            }
        }

        if (paysRaw != null) {
            try {
                val arr = JSONArray(paysRaw)
                for (i in 0 until minOf(arr.length(), 10)) {
                    val item = arr.optJSONObject(i) ?: continue
                    payouts.add(
                        PayoutEntry(
                            amountNative = item.optDouble("amount", 0.0) / 1e12,
                            timestampSec = item.optLong("ts", 0L),
                            txHash = item.optString("txnHash", "")
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }

        WalletLiveStats(
            walletId = walletId,
            currentHashrateHs = hash,
            averageHashrateHs = hash,
            unpaidBalanceNative = amtDue,
            totalPaidNative = amtPaid,
            validShares = validShares,
            activeWorkers = if (hash > 0) 1 else 0,
            payouts = payouts,
            statusNote = if (statsRaw == null) "SupportXMR returned no stats for this address." else "Live via SupportXMR API"
        )
    }

    private suspend fun fetchHashVaultWallet(walletId: String, address: String): WalletLiveStats {
        val raw = fetchString("https://api.hashvault.pro/v3/monero/wallet/$address/stats?workers=true")
        if (raw != null) {
            try {
                val obj = JSONObject(raw)
                val rev = obj.optJSONObject("revenue")
                val collective = obj.optJSONObject("collective")
                val hash = collective?.optDouble("hashRate", 0.0) ?: 0.0
                val avgHash = collective?.optDouble("avg24hashRate", hash) ?: hash
                val due = (rev?.optDouble("confirmedBalance", 0.0) ?: 0.0) / 1e12
                val paid = (rev?.optDouble("totalPaid", 0.0) ?: 0.0) / 1e12
                val validShares = collective?.optLong("validShares", 0L) ?: 0L
                val workersList = mutableListOf<WorkerTelemetry>()
                val workersArr = obj.optJSONArray("workers")
                if (workersArr != null) {
                    for (i in 0 until workersArr.length()) {
                        val w = workersArr.optJSONObject(i) ?: continue
                        val wh = w.optDouble("hashRate", 0.0)
                        workersList.add(
                            WorkerTelemetry(
                                name = w.optString("name", "worker-${i + 1}"),
                                hashrateHs = wh,
                                online = wh > 0.0
                            )
                        )
                    }
                }
                return WalletLiveStats(
                    walletId = walletId,
                    currentHashrateHs = hash,
                    averageHashrateHs = avgHash,
                    unpaidBalanceNative = due,
                    totalPaidNative = paid,
                    validShares = validShares,
                    activeWorkers = workersList.count { it.online },
                    workers = workersList,
                    statusNote = "Live via HashVault v3 API"
                )
            } catch (_: Exception) {
            }
        }
        return WalletLiveStats(
            walletId = walletId,
            statusNote = "HashVault returned no active data for this address."
        )
    }
}
