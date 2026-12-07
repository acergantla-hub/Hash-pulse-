package com.example.mining

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DeviceHealth(
    val tempCelsius: Float = 28.0f,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false
)

class DeviceThermalMonitor(private val context: Context) {

    private val _health = MutableStateFlow(readCurrentHealth())
    val health: StateFlow<DeviceHealth> = _health.asStateFlow()

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent != null) {
                _health.value = parseBatteryIntent(intent)
            }
        }
    }

    fun start() {
        if (registered) return
        try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val sticky = ContextCompat.registerReceiver(
                context.applicationContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            if (sticky != null) {
                _health.value = parseBatteryIntent(sticky)
            }
            registered = true
        } catch (_: Exception) {
            registered = false
        }
    }

    fun stop() {
        if (!registered) return
        try {
            context.applicationContext.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        registered = false
    }

    private fun readCurrentHealth(): DeviceHealth {
        return try {
            val sticky = context.applicationContext.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            if (sticky != null) parseBatteryIntent(sticky) else DeviceHealth()
        } catch (_: Exception) {
            DeviceHealth()
        }
    }

    private fun parseBatteryIntent(intent: Intent): DeviceHealth {
        val rawTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 280)
        val tempC = (rawTemp / 10f).coerceIn(0f, 95f)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = ((level * 100f) / scale).toInt().coerceIn(0, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return DeviceHealth(tempCelsius = tempC, batteryPercent = pct, isCharging = charging)
    }
}
