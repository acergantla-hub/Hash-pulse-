package com.example.mining

import com.example.data.model.LogSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class MoneroVirtualSandboxEngine(
    private val onLog: (tag: String, msg: String, severity: LogSeverity) -> Unit,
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
    private val running = AtomicBoolean(false)
    private val totalHashes = AtomicLong(0L)
    private val acceptedShares = AtomicInteger(0)
    private val rejectedShares = AtomicInteger(0)
    private var miningJob: Job? = null

    fun start(scope: CoroutineScope, walletAddress: String, poolName: String) {
        stop()
        running.set(true)
        totalHashes.set(0L)
        acceptedShares.set(0)
        rejectedShares.set(0)

        onLog("XMR-SANDBOX", "Connecting to virtual Monero pool ($poolName)...", LogSeverity.INFO)

        miningJob = scope.launch(Dispatchers.Default) {
            delay(800L)
            if (!running.get()) return@launch
            onLog("XMR-SANDBOX", "Authorized wallet: ${walletAddress.take(16)}...", LogSeverity.SUCCESS)
            onLog("XMR-SANDBOX", "RandomX Virtual Sandbox active (14.8 kH/s simulated Rig).", LogSeverity.INFO)

            var hashesInSec = 0L
            var shareCounter = 0
            val targetHs = 14_800.0 // 14.8 kH/s simulated Ryzen / EPYC rig

            while (isActive && running.get()) {
                delay(1000L)
                val chunk = (targetHs * (0.9 + Math.random() * 0.2)).toLong()
                totalHashes.addAndGet(chunk)
                hashesInSec = chunk

                shareCounter++
                if (shareCounter >= 12) {
                    shareCounter = 0
                    val acc = acceptedShares.incrementAndGet()
                    onLog("SHARE", "Virtual RandomX Share ACCEPTED #$acc (Diff 40000)", LogSeverity.SUCCESS)
                }

                onMetricsTick(
                    hashesInSec.toDouble(),
                    totalHashes.get(),
                    40000.0,
                    acceptedShares.get(),
                    rejectedShares.get(),
                    "xmr_job_${System.currentTimeMillis() % 100000}",
                    40000.0
                )
            }
        }
    }

    fun stop() {
        running.set(false)
        miningJob?.cancel()
        miningJob = null
    }
}
