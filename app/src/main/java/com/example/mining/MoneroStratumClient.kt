package com.example.mining

import com.example.data.model.LogSeverity
import com.example.data.model.XmrJobSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure-Kotlin Monero (CryptoNote) Stratum JSON-RPC client that connects live to real XMR pools
 * (Kryptex XMR, SupportXMR, HashVault), receives authentic RandomX block jobs (job_id, blob,
 * target, seed_hash, height), and runs a transparent local CPU hash benchmark without loading
 * external native binaries.
 */
class MoneroStratumClient(
    private val onLog: (tag: String, msg: String, severity: LogSeverity) -> Unit,
    private val onJobReceived: (XmrJobSnapshot, Double) -> Unit,
    private val onBenchmarkTick: (hashrateHs: Double, totalHashes: Long) -> Unit,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val totalHashes = AtomicLong(0L)
    private val windowHashes = AtomicLong(0L)

    @Volatile
    private var socket: Socket? = null
    @Volatile
    private var writer: BufferedWriter? = null
    @Volatile
    private var activeThreadCount: Int = 2
    @Volatile
    private var latestBlobBytes: ByteArray = ByteArray(76)

    private var ioJob: Job? = null
    private var metricsJob: Job? = null
    private var benchJobs: List<Job> = emptyList()

    fun start(
        scope: CoroutineScope,
        host: String,
        port: Int,
        xmrWalletAddress: String,
        workerName: String,
        threads: Int
    ) {
        stop()
        running.set(true)
        activeThreadCount = threads.coerceIn(1, 16)
        totalHashes.set(0L)
        windowHashes.set(0L)

        val cleanWallet = xmrWalletAddress.trim()
        val cleanWorker = workerName.trim().ifEmpty { "android_lab" }
        val loginId = if (host.contains("kryptex", ignoreCase = true)) {
            "$cleanWallet.$cleanWorker"
        } else {
            cleanWallet
        }

        metricsJob = scope.launch(Dispatchers.Default) {
            var lastNs = System.nanoTime()
            while (isActive && running.get()) {
                delay(1000L)
                val nowNs = System.nanoTime()
                val sec = ((nowNs - lastNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                lastNs = nowNs
                val count = windowHashes.getAndSet(0L)
                onBenchmarkTick(count / sec, totalHashes.get())
            }
        }

        ioJob = scope.launch(Dispatchers.IO) {
            try {
                onLog("XMR", "Connecting to Monero Stratum $host:$port ...", LogSeverity.INFO)
                val sock = Socket()
                sock.connect(InetSocketAddress(host, port), 10_000)
                socket = sock

                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val bw = BufferedWriter(OutputStreamWriter(sock.getOutputStream()))
                writer = bw

                val loginPayload = JSONObject().apply {
                    put("id", 1)
                    put("jsonrpc", "2.0")
                    put("method", "login")
                    put(
                        "params",
                        JSONObject().apply {
                            put("login", loginId)
                            put("pass", cleanWorker)
                            put("agent", "HashPulse-Android-Lab/1.0")
                        }
                    )
                }
                bw.write(loginPayload.toString() + "\n")
                bw.flush()
                onLog("TX", "CryptoNote login sent (${cleanWallet.take(14)}...)", LogSeverity.INFO)

                while (isActive && running.get()) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    handleXmrLine(scope, line)
                }

                if (running.get()) {
                    onError("Monero pool closed connection ($host:$port).")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (running.get()) {
                    val msg = e.localizedMessage ?: "XMR Stratum error"
                    onLog("ERR", "Monero Stratum error: $msg", LogSeverity.ERROR)
                    onError("Monero Stratum error: $msg")
                }
            } finally {
                stopBenchWorkers()
                closeSocketQuietly()
            }
        }
    }

    fun updateThreadCount(newThreads: Int) {
        activeThreadCount = newThreads.coerceIn(1, 16)
    }

    fun stop() {
        running.set(false)
        stopBenchWorkers()
        metricsJob?.cancel()
        metricsJob = null
        ioJob?.cancel()
        ioJob = null
        closeSocketQuietly()
    }

    private fun handleXmrLine(scope: CoroutineScope, line: String) {
        val json = try {
            JSONObject(line)
        } catch (_: Exception) {
            return
        }

        val errorObj = json.opt("error")
        if (errorObj != null && errorObj != JSONObject.NULL) {
            onLog("ERR", "Pool rejected login/request: $errorObj", LogSeverity.ERROR)
            return
        }

        val method = json.optString("method", "")
        val jobObj: JSONObject? = when {
            method == "job" -> json.optJSONObject("params")
            json.has("result") -> json.optJSONObject("result")?.optJSONObject("job")
            else -> null
        }

        if (jobObj != null) {
            val jobId = jobObj.optString("job_id", "--")
            val blob = jobObj.optString("blob", "")
            val target = jobObj.optString("target", "")
            val seedHash = jobObj.optString("seed_hash", "")
            val height = jobObj.optLong("height", 0L)
            val diff = estimateXmrDifficulty(target)

            val snapshot = XmrJobSnapshot(
                jobId = jobId,
                height = height,
                targetHex = target,
                seedHashPrefix = seedHash.take(16),
                blobPrefix = blob.take(24)
            )
            if (blob.length >= 16) {
                latestBlobBytes = BitcoinStratumEngine.hexToBytes(blob.take(152))
            }
            onLog(
                "XMR-JOB",
                "Live RandomX job #$jobId | height=$height | diff=${diff.toLong()}",
                LogSeverity.SUCCESS
            )
            onJobReceived(snapshot, diff)
            if (benchJobs.isEmpty()) {
                onLog(
                    "NOTE",
                    "Streaming live XMR jobs + local SHA-512 CPU bench (native RandomX needs desktop XMRig)",
                    LogSeverity.WARN
                )
                startBenchWorkers(scope)
            }
        }
    }

    private fun startBenchWorkers(scope: CoroutineScope) {
        stopBenchWorkers()
        val threads = activeThreadCount.coerceIn(1, 16)
        benchJobs = (0 until threads).map { idx ->
            scope.launch(Dispatchers.Default) {
                val digest = MessageDigest.getInstance("SHA-512")
                val buf = ByteArray(80)
                var nonce = idx.toLong() * 100_000L
                var local = 0L
                while (isActive && running.get()) {
                    val src = latestBlobBytes
                    val copyLen = minOf(src.size, 76)
                    System.arraycopy(src, 0, buf, 0, copyLen)
                    buf[76] = (nonce and 0xFF).toByte()
                    buf[77] = ((nonce ushr 8) and 0xFF).toByte()
                    buf[78] = ((nonce ushr 16) and 0xFF).toByte()
                    buf[79] = ((nonce ushr 24) and 0xFF).toByte()
                    digest.reset()
                    digest.digest(buf)
                    local++
                    if (local >= 1024L) {
                        totalHashes.addAndGet(local)
                        windowHashes.addAndGet(local)
                        local = 0L
                    }
                    nonce++
                }
            }
        }
    }

    private fun stopBenchWorkers() {
        benchJobs.forEach { it.cancel() }
        benchJobs = emptyList()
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

    private fun estimateXmrDifficulty(targetHex: String): Double {
        if (targetHex.length != 8) return 0.0
        return try {
            val bytes = BitcoinStratumEngine.hexToBytes(targetHex)
            val leVal = ((bytes[3].toLong() and 0xFFL) shl 24) or
                ((bytes[2].toLong() and 0xFFL) shl 16) or
                ((bytes[1].toLong() and 0xFFL) shl 8) or
                (bytes[0].toLong() and 0xFFL)
            if (leVal > 0L) (0xFFFFFFFFL.toDouble() / leVal.toDouble()) else 0.0
        } catch (_: Exception) {
            0.0
        }
    }
}
