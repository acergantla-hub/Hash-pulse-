package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.CoinType
import com.example.data.model.MinerPreferences
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.MatrixEmerald
import com.example.ui.theme.RimOutline
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextOnNeon
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalRed
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    userEmail: String,
    userDisplayName: String,
    preferences: MinerPreferences,
    maxAvailableThreads: Int,
    onSavePreferences: (Double, Long, Long, Long, CoinType) -> Unit,
    onSignOut: () -> Unit,
    isCloudSyncEnabled: Boolean = true
) {
    var electricityText by remember(preferences.electricityCostPerKwh) {
        mutableStateOf(String.format("%.2f", preferences.electricityCostPerKwh))
    }
    var maxTemp by remember(preferences.maxTempCelsius) {
        mutableFloatStateOf(preferences.maxTempCelsius.toFloat().coerceIn(35f, 55f))
    }
    var minBattery by remember(preferences.minBatteryPercent) {
        mutableFloatStateOf(preferences.minBatteryPercent.toFloat().coerceIn(5f, 80f))
    }
    var defaultThreads by remember(preferences.threadCount) {
        mutableFloatStateOf(preferences.threadCount.toFloat().coerceIn(1f, maxAvailableThreads.coerceAtLeast(1).toFloat()))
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
            item {
                TelemetryCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Google account",
                            tint = TelemetryCyan,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userDisplayName.ifBlank { "Google Account" },
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = userEmail.ifBlank { "Cloud Sync Active" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.CloudDone,
                            contentDescription = "Synced to Firestore",
                            tint = MatrixEmerald
                        )
                    }
                }
            }

            item {
                TelemetryCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "Safety guardrails",
                            tint = MatrixEmerald,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Device Thermal & Power Guardrails",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Max Battery Temp Cutoff", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        Text("${maxTemp.roundToInt()}°C", style = MaterialTheme.typography.labelMedium, color = TelemetryCyan)
                    }
                    Slider(
                        value = maxTemp,
                        onValueChange = { maxTemp = it },
                        valueRange = 35f..50f,
                        steps = 14,
                        colors = SliderDefaults.colors(
                            thumbColor = TelemetryCyan,
                            activeTrackColor = TelemetryCyan,
                            inactiveTrackColor = RimOutline
                        )
                    )

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Min Battery Guard (Unplugged)", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        Text("${minBattery.roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = TelemetryCyan)
                    }
                    Slider(
                        value = minBattery,
                        onValueChange = { minBattery = it },
                        valueRange = 10f..60f,
                        steps = 9,
                        colors = SliderDefaults.colors(
                            thumbColor = TelemetryCyan,
                            activeTrackColor = TelemetryCyan,
                            inactiveTrackColor = RimOutline
                        )
                    )

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Default CPU Mining Threads", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        Text("${defaultThreads.roundToInt()} cores", style = MaterialTheme.typography.labelMedium, color = TelemetryCyan)
                    }
                    Slider(
                        value = defaultThreads,
                        onValueChange = { defaultThreads = it },
                        enabled = maxAvailableThreads > 1,
                        valueRange = 1f..maxAvailableThreads.coerceAtLeast(2).toFloat(),
                        steps = (maxAvailableThreads - 2).coerceAtLeast(0),
                        colors = SliderDefaults.colors(
                            thumbColor = TelemetryCyan,
                            activeTrackColor = TelemetryCyan,
                            inactiveTrackColor = RimOutline
                        )
                    )

                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = electricityText,
                        onValueChange = { electricityText = it },
                        label = { Text("Default Electricity Rate ($/kWh)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_kwh_input")
                    )

                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            val rate = (electricityText.toDoubleOrNull() ?: 0.12).coerceIn(0.0, 5.0)
                            onSavePreferences(
                                rate,
                                maxTemp.roundToInt().toLong(),
                                minBattery.roundToInt().toLong(),
                                defaultThreads.roundToInt().toLong(),
                                preferences.defaultCoinEnum()
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TelemetryCyan,
                            contentColor = TextOnNeon
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_settings_button")
                    ) {
                        Text(
                            text = if (isCloudSyncEnabled) "Sync Settings to Cloud" else "Save Guardrail Settings",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            item {
                TelemetryCard {
                    Text(
                        text = "About Educational Mining Mode",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "HashPulse performs authentic pure-Kotlin Bitcoin Stratum v1 Double-SHA-256 hashing over live TCP sockets and streams live Monero CryptoNote block templates without downloading external native binaries. Built strictly for learning, protocol testing, and monitoring real BTC/XMR pools.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    if (isCloudSyncEnabled) {
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = onSignOut,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ThermalRed),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sign out",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out", fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Signing out stops any active Stratum mining threads before clearing your session.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}
