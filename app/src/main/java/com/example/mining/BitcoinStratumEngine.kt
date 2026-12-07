package com.example.mining

import com.example.data.model.LogSeverity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Pure-Kotlin educational Bitcoin Stratum v1 TCP client and multi-threaded Double-SHA-256 PoW engine.
 * Constructs authentic 80-byte Bitcoin block headers from live pool jobs, evaluates real hashes
 * against the pool's difficulty target, and submits valid low-difficulty shares via mining.submit.
 */
class BitcoinStratumEngine(
    private val onLog: (tag: String, msg: String, severity: LogSeverity) -> Unit,
    private val onSubscribed: () -> Unit,
    private val onMiningStarted: (jobId: String, difficulty: Double) -> Unit,
    private val onMetricsTick: (
        hashrateHs: Double,
        totalHashes: Long,
        bestDiff: Double,
        accepted: Int,
        rejected: Int,
        jobId: String,
        difficulty: Double
    ) -> Unit,
    private val onError: (String) -> Unit
) {

    data class StratumJob(
        val jobId: String,
        val prevHashHex: String,
        val coinb1Hex: String,
        val coinb2Hex: String,
        val merkleBranchesHex: List<String>,
        val versionHex: String,
        val nbitsHex: String,
        val ntimeHex: String
    )

    private val running = AtomicBoolean(false)
    private val totalHashes = AtomicLong(0L)
    private val windowHashes = AtomicLong(0L)
    private val acceptedShares = AtomicInteger(0)
    private val rejectedShares = AtomicInteger(0)
    private val rpcIdCounter = AtomicInteger(10)
    private val extranonce2Counter = AtomicInteger(1)
    private val currentDifficultyRef = AtomicReference(1.0)
    private val bestDifficultyRef = AtomicReference(0.0)
    private val currentJobIdRef = AtomicReference("--")
    private val currentTargetRef = AtomicReference(DIFF1_TARGET)
    private val pendingSubmits = ConcurrentHashMap<Int, String>()

    @Volatile
    private var socket: Socket? = null
    @Volatile
    private var writer: BufferedWriter? = null
    @Volatile
    private var activeThreadCount: Int = 2

    private val writeLock = Any()
    private var ioJob: Job? = null
    private var metricsJob: Job? = null
    private var workerJobs: List<Job> = emptyList()

    @Volatile
    private var extranonce1Hex: String = ""
    @Volatile
    private var extranonce2Size: Int = 4
    private var activeWorkerLogin: String = ""
    private var activeHost: String = ""
    private var retriedWithNerdMinerAgent: Boolean = false
    private var pendingJob: StratumJob? = null

    fun start(
        scope: CoroutineScope,
        host: String,
        port: Int,
        walletAddress: String,
        workerName: String,
        threads: Int
    ) {
        stop()
        running.set(true)
        activeThreadCount = threads.coerceIn(1, 16)
        totalHashes.set(0L)
        windowHashes.set(0L)
        acceptedShares.set(0)
        rejectedShares.set(0)
        bestDifficultyRef.set(0.0)
        currentDifficultyRef.set(1.0)
        currentJobIdRef.set("--")
        pendingSubmits.clear()

        val cleanWallet = walletAddress.trim()
        val cleanWorker = workerName.trim().ifEmpty { "android_lab" }
        activeWorkerLogin = if (cleanWallet.contains(".")) cleanWallet else "$cleanWallet.$cleanWorker"
        activeHost = host
        extranonce1Hex = ""
        extranonce2Size = 4
        retriedWithNerdMinerAgent = false
        pendingJob = null

        metricsJob = scope.launch(Dispatchers.Default) {
            var lastTickNs = System.nanoTime()
            while (isActive && running.get()) {
                delay(1000L)
                val nowNs = System.nanoTime()
                val elapsedSec = ((nowNs - lastTickNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                lastTickNs = nowNs
                val hashesInWindow = windowHashes.getAndSet(0L)
                val rateHs = hashesInWindow / elapsedSec
                onMetricsTick(
                    rateHs,
                    totalHashes.get(),
                    bestDifficultyRef.get(),
                    acceptedShares.get(),
                    rejectedShares.get(),
                    currentJobIdRef.get(),
                    currentDifficultyRef.get()
                )
            }
        }

        ioJob = scope.launch(Dispatchers.IO) {
            try {
                onLog("TCP", "Connecting to $host:$port ...", LogSeverity.INFO)
                val sock = Socket()
                sock.connect(InetSocketAddress(host, port), 10_000)
                sock.soTimeout = 0
                socket = sock

                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream()))

                onLog("TCP", "Connected to $host:$port", LogSeverity.SUCCESS)

                // 1. Send mining.subscribe (pool.nerdminers.org enforces NerdMinerV2 user agent)
                val initialAgent = if (host.contains("nerdminer", ignoreCase = true)) {
                    retriedWithNerdMinerAgent = true
                    "NerdMinerV2"
                } else {
                    "HashPulse/1.0"
                }
                sendJson(
                    JSONObject().apply {
                        put("id", 1)
                        put("method", "mining.subscribe")
                        put("params", JSONArray().put(initialAgent))
                    }
                )
                onLog("TX", "mining.subscribe ($initialAgent)", LogSeverity.INFO)

                // 2. Send mining.authorize
                sendJson(
                    JSONObject().apply {
                        put("id", 2)
                        put("method", "mining.authorize")
                        put("params", JSONArray().put(activeWorkerLogin).put("x"))
                    }
                )
                onLog("TX", "mining.authorize (${activeWorkerLogin.take(18)}...)", LogSeverity.INFO)

                while (isActive && running.get()) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    handleStratumLine(scope, line)
                }

                if (running.get()) {
                    onError("Pool closed TCP connection ($host:$port).")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (running.get()) {
                    val msg = e.localizedMessage ?: "Connection error"
                    onLog("ERR", "Stratum socket error: $msg", LogSeverity.ERROR)
                    onError("Stratum error: $msg")
                }
            } finally {
                stopWorkers()
                closeSocketQuietly()
            }
        }
    }

    fun updateThreadCount(newThreads: Int) {
        activeThreadCount = newThreads.coerceIn(1, 16)
    }

    fun stop() {
        running.set(false)
        stopWorkers()
        metricsJob?.cancel()
        metricsJob = null
        ioJob?.cancel()
        ioJob = null
        closeSocketQuietly()
    }

    private fun stopWorkers() {
        workerJobs.forEach { it.cancel() }
        workerJobs = emptyList()
    }

    private fun closeSocketQuietly() {
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        writer = null
        socket = null
    }

    private fun sendJson(json: JSONObject) {
        val line = json.toString() + "\n"
        synchronized(writeLock) {
            try {
                writer?.write(line)
                writer?.flush()
            } catch (e: Exception) {
                onLog("TX", "Write failed: ${e.message}", LogSeverity.WARN)
            }
        }
    }

    private fun handleStratumLine(scope: CoroutineScope, line: String) {
        val json = try {
            JSONObject(line)
        } catch (_: Exception) {
            return
        }

        val method = json.optString("method", "")
        if (method.isNotEmpty()) {
            when (method) {
                "mining.set_difficulty" -> {
                    val params = json.optJSONArray("params")
                    val diff = params?.optDouble(0, 1.0) ?: 1.0
                    if (diff > 0.0) {
                        currentDifficultyRef.set(diff)
                        currentTargetRef.set(difficultyToTarget(diff))
                        onLog("DIFF", "Pool difficulty set -> ${formatDiff(diff)}", LogSeverity.INFO)
                    }
                }
                "mining.notify" -> {
                    val params = json.optJSONArray("params") ?: return
                    if (params.length() < 8) return
                    val jobId = params.optString(0)
                    val prevHash = params.optString(1)
                    val coinb1 = params.optString(2)
                    val coinb2 = params.optString(3)
                    val merkleArray = params.optJSONArray(4)
                    val branches = buildList {
                        if (merkleArray != null) {
                            for (i in 0 until merkleArray.length()) {
                                add(merkleArray.optString(i))
                            }
                        }
                    }
                    val version = params.optString(5)
                    val nbits = params.optString(6)
                    val ntime = params.optString(7)
                    val cleanJobs = params.optBoolean(8, true)

                    val job = StratumJob(
                        jobId = jobId,
                        prevHashHex = prevHash,
                        coinb1Hex = coinb1,
                        coinb2Hex = coinb2,
                        merkleBranchesHex = branches,
                        versionHex = version,
                        nbitsHex = nbits,
                        ntimeHex = ntime
                    )
                    currentJobIdRef.set(jobId)
                    onLog(
                        "JOB",
                        "New block job #$jobId (nbits=$nbits, clean=$cleanJobs)",
                        LogSeverity.INFO
                    )
                    if (cleanJobs || workerJobs.isEmpty()) {
                        if (extranonce1Hex.isNotEmpty()) {
                            launchHashWorkers(scope, job)
                        } else {
                            pendingJob = job
                        }
                    }
                }
                "client.reconnect" -> {
                    onLog("POOL", "Pool requested reconnect", LogSeverity.WARN)
                }
            }
            return
        }

        // Handle RPC response (subscribe, authorize, submit)
        val id = json.optInt("id", -1)
        val errorObj = json.opt("error")
        val hasError = errorObj != null && errorObj != JSONObject.NULL

        when {
            id == 1 -> {
                val result = json.optJSONArray("result")
                if (result != null && result.length() >= 3) {
                    extranonce1Hex = result.optString(1, "")
                    extranonce2Size = result.optInt(2, 4).coerceIn(2, 8)
                    onLog(
                        "SUB",
                        "Subscribed! extranonce1=$extranonce1Hex (en2=${extranonce2Size}B)",
                        LogSeverity.SUCCESS
                    )
                    onSubscribed()
                    val queued = pendingJob
                    if (queued != null && workerJobs.isEmpty()) {
                        pendingJob = null
                        launchHashWorkers(scope, queued)
                    }
                } else {
                    val rawResult = json.opt("result")?.toString().orEmpty()
                    val reason = if (hasError) errorObj.toString() else rawResult.ifBlank { "Invalid subscribe response" }
                    if (!retriedWithNerdMinerAgent && reason.contains("user agent", ignoreCase = true)) {
                        retriedWithNerdMinerAgent = true
                        onLog("SUB", "Pool rejected agent ($reason) -> retrying as NerdMinerV2...", LogSeverity.WARN)
                        sendJson(
                            JSONObject().apply {
                                put("id", 1)
                                put("method", "mining.subscribe")
                                put("params", JSONArray().put("NerdMinerV2"))
                            }
                        )
                    } else {
                        onLog("SUB", "Subscribe rejected: $reason", LogSeverity.ERROR)
                        onError("Pool subscribe failed: $reason")
                    }
                }
            }
            id == 2 -> {
                val authorized = json.optBoolean("result", false)
                if (authorized && !hasError) {
                    onLog("AUTH", "Worker authorized on pool", LogSeverity.SUCCESS)
                } else {
                    onLog("AUTH", "Authorization warning: $errorObj", LogSeverity.WARN)
                }
            }
            pendingSubmits.containsKey(id) -> {
                val submittedJob = pendingSubmits.remove(id) ?: "?"
                val accepted = json.optBoolean("result", false) && !hasError
                if (accepted) {
                    val count = acceptedShares.incrementAndGet()
                    onLog("SHARE", "ACCEPTED #$count (job $submittedJob)", LogSeverity.SUCCESS)
                } else {
                    val count = rejectedShares.incrementAndGet()
                    onLog("SHARE", "REJECTED #$count ($errorObj)", LogSeverity.WARN)
                }
            }
        }
    }

    private fun launchHashWorkers(scope: CoroutineScope, job: StratumJob) {
        stopWorkers()
        if (!running.get()) return
        val threads = activeThreadCount.coerceIn(1, 16)
        onMiningStarted(job.jobId, currentDifficultyRef.get())

        workerJobs = (0 until threads).map { threadIndex ->
            scope.launch(Dispatchers.Default) {
                mineJobOnWorker(job, threadIndex)
            }
        }
    }

    private suspend fun mineJobOnWorker(job: StratumJob, threadIndex: Int) {
        val sha256 = MessageDigest.getInstance("SHA-256")
        val en2Value = extranonce2Counter.getAndIncrement()
        val extranonce2Hex = en2Value.toString(16).padStart(extranonce2Size * 2, '0').takeLast(extranonce2Size * 2)

        val header80 = try {
            buildBlockHeader80(job, extranonce1Hex, extranonce2Hex, sha256)
        } catch (e: Exception) {
            if (threadIndex == 0) {
                onLog("HDR", "Header build failed: ${e.message}", LogSeverity.ERROR)
            }
            return
        }

        val reversedHash = ByteArray(32)
        var nonce = (threadIndex.toLong() * 0x10000000L) and 0xFFFFFFFFL
        var localBatch = 0L

        while (running.get()) {
            // Write 4-byte little-endian nonce into header[76..79]
            header80[76] = (nonce and 0xFFL).toByte()
            header80[77] = ((nonce ushr 8) and 0xFFL).toByte()
            header80[78] = ((nonce ushr 16) and 0xFFL).toByte()
            header80[79] = ((nonce ushr 24) and 0xFFL).toByte()

            // Authentic Bitcoin Double-SHA-256: SHA256(SHA256(header80))
            sha256.reset()
            val first = sha256.digest(header80)
            sha256.reset()
            val second = sha256.digest(first)

            localBatch++

            // Quick leading-zero pre-filter: check last two bytes (most significant in little-endian hash)
            // Micro-miner pools can set diff as low as 0.0001 (target starts around 0x0003FFFF...)
            val msByte = second[31].toInt() and 0xFF
            val msByte2 = second[30].toInt() and 0xFF
            if (msByte == 0 && (msByte2 and 0xF0) == 0) {
                for (i in 0 until 32) {
                    reversedHash[i] = second[31 - i]
                }
                val hashValue = BigInteger(1, reversedHash)
                if (hashValue > BigInteger.ZERO) {
                    val hashDiff = BigDecimal(DIFF1_TARGET)
                        .divide(BigDecimal(hashValue), MathContext.DECIMAL64)
                        .toDouble()
                    updateBestDifficulty(hashDiff)

                    val target = currentTargetRef.get()
                    if (hashValue <= target) {
                        val nonceHex = nonce.toString(16).padStart(8, '0')
                        submitShare(job.jobId, extranonce2Hex, job.ntimeHex, nonceHex, hashDiff)
                    }
                }
            }

            if (localBatch >= 2048L) {
                totalHashes.addAndGet(localBatch)
                windowHashes.addAndGet(localBatch)
                localBatch = 0L
                if (!running.get() || !kotlin.coroutines.coroutineContext.isActive) break
            }

            nonce = (nonce + 1L) and 0xFFFFFFFFL
        }

        if (localBatch > 0L) {
            totalHashes.addAndGet(localBatch)
            windowHashes.addAndGet(localBatch)
        }
    }

    private fun updateBestDifficulty(candidate: Double) {
        while (true) {
            val current = bestDifficultyRef.get()
            if (candidate <= current) return
            if (bestDifficultyRef.compareAndSet(current, candidate)) return
        }
    }

    private fun submitShare(
        jobId: String,
        extranonce2Hex: String,
        ntimeHex: String,
        nonceHex: String,
        achievedDiff: Double
    ) {
        val reqId = rpcIdCounter.incrementAndGet()
        pendingSubmits[reqId] = jobId
        onLog(
            "SUBMIT",
            "Share found! diff=${formatDiff(achievedDiff)} nonce=$nonceHex -> submitting...",
            LogSeverity.SUCCESS
        )
        sendJson(
            JSONObject().apply {
                put("id", reqId)
                put("method", "mining.submit")
                put(
                    "params",
                    JSONArray()
                        .put(activeWorkerLogin)
                        .put(jobId)
                        .put(extranonce2Hex)
                        .put(ntimeHex)
                        .put(nonceHex)
                )
            }
        )
    }

    companion object {
        private val DIFF1_TARGET = BigInteger(
            "00000000FFFF0000000000000000000000000000000000000000000000000000",
            16
        )

        fun difficultyToTarget(difficulty: Double): BigInteger {
            val safeDiff = difficulty.coerceAtLeast(1e-8)
            return BigDecimal(DIFF1_TARGET)
                .divide(BigDecimal.valueOf(safeDiff), MathContext.DECIMAL128)
                .toBigInteger()
        }

        fun buildBlockHeader80(
            job: StratumJob,
            extranonce1Hex: String,
            extranonce2Hex: String,
            sha256: MessageDigest
        ): ByteArray {
            val coinbaseHex = job.coinb1Hex + extranonce1Hex + extranonce2Hex + job.coinb2Hex
            val coinbaseBytes = hexToBytes(coinbaseHex)
            var merkleRoot = doubleSha256(coinbaseBytes, sha256)

            for (branchHex in job.merkleBranchesHex) {
                val branchBytes = hexToBytes(branchHex)
                val combined = ByteArray(merkleRoot.size + branchBytes.size)
                System.arraycopy(merkleRoot, 0, combined, 0, merkleRoot.size)
                System.arraycopy(branchBytes, 0, combined, merkleRoot.size, branchBytes.size)
                merkleRoot = doubleSha256(combined, sha256)
            }

            val versionLE = hexToBytes(job.versionHex).reversedArray()
            val prevHashBytes = swapEach4Bytes(hexToBytes(job.prevHashHex))
            val ntimeLE = hexToBytes(job.ntimeHex).reversedArray()
            val nbitsLE = hexToBytes(job.nbitsHex).reversedArray()

            val header = ByteArray(80)
            System.arraycopy(versionLE, 0, header, 0, 4)
            System.arraycopy(prevHashBytes, 0, header, 4, 32)
            System.arraycopy(merkleRoot, 0, header, 36, 32)
            System.arraycopy(ntimeLE, 0, header, 68, 4)
            System.arraycopy(nbitsLE, 0, header, 72, 4)
            return header
        }

        private fun doubleSha256(input: ByteArray, sha256: MessageDigest): ByteArray {
            sha256.reset()
            val first = sha256.digest(input)
            sha256.reset()
            return sha256.digest(first)
        }

        private fun swapEach4Bytes(bytes: ByteArray): ByteArray {
            val out = ByteArray(bytes.size)
            var i = 0
            while (i + 3 < bytes.size) {
                out[i] = bytes[i + 3]
                out[i + 1] = bytes[i + 2]
                out[i + 2] = bytes[i + 1]
                out[i + 3] = bytes[i]
                i += 4
            }
            return out
        }

        fun hexToBytes(hex: String): ByteArray {
            val clean = hex.trim()
            val len = clean.length
            val out = ByteArray(len / 2)
            var i = 0
            while (i < len - 1) {
                val hi = Character.digit(clean[i], 16)
                val lo = Character.digit(clean[i + 1], 16)
                out[i / 2] = ((hi shl 4) + lo).toByte()
                i += 2
            }
            return out
        }

        private fun formatDiff(diff: Double): String = when {
            diff >= 1_000_000.0 -> String.format("%.2fM", diff / 1_000_000.0)
            diff >= 1_000.0 -> String.format("%.2fK", diff / 1_000.0)
            diff >= 1.0 -> String.format("%.3f", diff)
            else -> String.format("%.6f", diff)
        }
    }
}
