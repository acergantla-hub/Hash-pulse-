package com.example.data.network

import com.example.data.model.CoinType
import java.util.Locale

object FormatUtils {

    fun formatHashrate(hs: Double): String {
        val v = hs.coerceAtLeast(0.0)
        return when {
            v >= 1e18 -> String.format(Locale.US, "%.2f EH/s", v / 1e18)
            v >= 1e15 -> String.format(Locale.US, "%.2f PH/s", v / 1e15)
            v >= 1e12 -> String.format(Locale.US, "%.2f TH/s", v / 1e12)
            v >= 1e9 -> String.format(Locale.US, "%.2f GH/s", v / 1e9)
            v >= 1e6 -> String.format(Locale.US, "%.2f MH/s", v / 1e6)
            v >= 1e3 -> String.format(Locale.US, "%.2f kH/s", v / 1e3)
            else -> String.format(Locale.US, "%.1f H/s", v)
        }
    }

    fun formatUsd(amount: Double): String {
        val abs = kotlin.math.abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            abs >= 1000.0 -> String.format(Locale.US, "%s$%,.2f", sign, abs)
            abs >= 1.0 -> String.format(Locale.US, "%s$%.2f", sign, abs)
            abs >= 0.01 -> String.format(Locale.US, "%s$%.3f", sign, abs)
            else -> String.format(Locale.US, "%s$%.5f", sign, abs)
        }
    }

    fun formatNative(amount: Double, coin: CoinType): String {
        return when (coin) {
            CoinType.BTC -> String.format(Locale.US, "%.8f BTC", amount)
            CoinType.XMR -> String.format(Locale.US, "%.6f XMR", amount)
        }
    }

    fun formatCompactCount(count: Long): String {
        return when {
            count >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", count / 1e9)
            count >= 1_000_000L -> String.format(Locale.US, "%.2fM", count / 1e6)
            count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1e3)
            else -> count.toString()
        }
    }

    fun formatUptime(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    fun formatDifficulty(diff: Double): String {
        return when {
            diff >= 1e12 -> String.format(Locale.US, "%.2fT", diff / 1e12)
            diff >= 1e9 -> String.format(Locale.US, "%.2fG", diff / 1e9)
            diff >= 1e6 -> String.format(Locale.US, "%.2fM", diff / 1e6)
            diff >= 1e3 -> String.format(Locale.US, "%.2fK", diff / 1e3)
            diff >= 1.0 -> String.format(Locale.US, "%.2f", diff)
            diff > 0.0 -> String.format(Locale.US, "%.6f", diff)
            else -> "--"
        }
    }

    fun buildRigCommand(
        coin: CoinType,
        host: String,
        port: Int,
        walletAddress: String,
        workerName: String
    ): String {
        val addr = walletAddress.trim().ifEmpty {
            if (coin == CoinType.BTC) "<YOUR_BTC_ADDRESS>" else "<YOUR_XMR_ADDRESS>"
        }
        val worker = workerName.trim().ifEmpty { "rig01" }
        return when (coin) {
            CoinType.XMR -> "xmrig -o $host:$port -u $addr.$worker -p x -a rx/0 --donate-level=1"
            CoinType.BTC -> "stratum+tcp://$host:$port  |  User: $addr.$worker  |  Pass: x"
        }
    }
}
