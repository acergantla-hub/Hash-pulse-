package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.CoinType
import com.example.data.model.PoolProvider
import com.example.data.network.FormatUtils
import com.example.ui.theme.BitcoinAmber
import com.example.ui.theme.BitcoinAmberDim
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ElevatedGraphite
import com.example.ui.theme.MatrixEmerald
import com.example.ui.theme.MoneroOrange
import com.example.ui.theme.MoneroOrangeDim
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RimOutline
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalRed

@Composable
fun TelemetryCard(
    modifier: Modifier = Modifier,
    borderColor: Color = RimOutline,
    containerColor: Color = CarbonSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun CoinBadge(coin: CoinType, modifier: Modifier = Modifier) {
    val (bg, fg) = if (coin == CoinType.BTC) {
        BitcoinAmberDim to BitcoinAmber
    } else {
        MoneroOrangeDim to MoneroOrange
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = "${coin.symbol} · ${coin.algorithm}",
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun PulsingStatusDot(
    color: Color,
    isPulsing: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = if (isPulsing) 0.25f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    Box(
        modifier = modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = if (isPulsing) alpha else 1f))
    )
}

@Composable
fun NeonHashrateChart(
    samples: List<Double>,
    lineColor: Color = TelemetryCyan,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(104.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Subtle horizontal gridlines
        val gridRows = 3
        for (i in 1..gridRows) {
            val y = h * (i.toFloat() / (gridRows + 1))
            drawLine(
                color = RimOutline.copy(alpha = 0.55f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f
            )
        }

        if (samples.size < 2) {
            drawLine(
                color = lineColor.copy(alpha = 0.28f),
                start = Offset(0f, h * 0.72f),
                end = Offset(w, h * 0.72f),
                strokeWidth = 2f
            )
            return@Canvas
        }

        val maxVal = (samples.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
        val minVal = (samples.minOrNull() ?: 0.0).coerceAtLeast(0.0)
        val span = (maxVal - minVal).coerceAtLeast(maxVal * 0.25).coerceAtLeast(1.0)

        val stepX = w / (samples.size - 1).coerceAtLeast(1)
        val strokePath = Path()
        val fillPath = Path()
        var lastPoint = Offset.Zero

        samples.forEachIndexed { idx, v ->
            val x = idx * stepX
            val normalized = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
            val y = h - (normalized * (h * 0.78f)) - (h * 0.1f)
            lastPoint = Offset(x, y)
            if (idx == 0) {
                strokePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                strokePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(lastPoint.x, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.34f),
                    lineColor.copy(alpha = 0.02f)
                )
            )
        )
        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(width = 4f, cap = StrokeCap.Round)
        )
        drawCircle(
            color = lineColor.copy(alpha = 0.3f),
            radius = 12f,
            center = lastPoint
        )
        drawCircle(
            color = lineColor,
            radius = 5f,
            center = lastPoint
        )
    }
}

@Composable
fun ProfitMarginGauge(
    marginRatio: Float,
    isProfitable: Boolean,
    label: String,
    modifier: Modifier = Modifier.size(128.dp)
) {
    val activeColor = if (isProfitable) MatrixEmerald else ThermalRed
    val sweep = (marginRatio.coerceIn(0f, 1f)) * 240f

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val strokeW = 14f
            val arcSize = Size(size.width - strokeW, size.height - strokeW)
            val topLeft = Offset(strokeW / 2f, strokeW / 2f)
            drawArc(
                color = RimOutline,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
            drawArc(
                color = activeColor,
                startAngle = 150f,
                sweepAngle = sweep.coerceAtLeast(6f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = activeColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isProfitable) "MARGIN" else "LOSS",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddWalletDialog(
    onDismiss: () -> Unit,
    onSave: (
        label: String,
        coin: CoinType,
        poolProvider: PoolProvider,
        address: String,
        watts: Long,
        customHost: String?,
        customPort: Int?
    ) -> Unit
) {
    var selectedCoin by remember { mutableStateOf(CoinType.BTC) }
    var selectedPool by remember { mutableStateOf(PoolProvider.NERDMINER) }
    var label by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var wattsText by remember { mutableStateOf("15") }
    var customHost by remember { mutableStateOf("") }
    var customPort by remember { mutableStateOf("3333") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val availablePools = remember(selectedCoin) { PoolProvider.forCoin(selectedCoin) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface,
        title = {
            Text(
                text = "Add Mining Wallet",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Select Coin", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CoinType.entries.forEach { coin ->
                        FilterChip(
                            selected = selectedCoin == coin,
                            onClick = {
                                selectedCoin = coin
                                selectedPool = if (coin == CoinType.BTC) PoolProvider.NERDMINER else PoolProvider.KRYPTEX
                            },
                            label = { Text("${coin.displayName} (${coin.symbol})") },
                            modifier = Modifier.testTag("dialog_coin_${coin.symbol.lowercase()}")
                        )
                    }
                }

                Text("Mining Pool", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availablePools.forEach { pool ->
                        FilterChip(
                            selected = selectedPool == pool,
                            onClick = { selectedPool = pool },
                            label = { Text(pool.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TelemetryCyan.copy(alpha = 0.2f),
                                selectedLabelColor = TelemetryCyan
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(60) },
                    label = { Text("Rig / Wallet Label") },
                    placeholder = { Text(if (selectedCoin == CoinType.BTC) "Android BTC Lab" else "Ryzen 9 XMR Rig") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("wallet_label_input")
                )

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.take(140) },
                    label = { Text("${selectedCoin.symbol} Public Wallet Address") },
                    placeholder = {
                        Text(if (selectedCoin == CoinType.BTC) "bc1q... or 1..." else "4... or 8...")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("wallet_address_input")
                )

                OutlinedTextField(
                    value = wattsText,
                    onValueChange = { wattsText = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text("Estimated Rig Power (Watts)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedPool == PoolProvider.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customHost,
                            onValueChange = { customHost = it.take(160) },
                            label = { Text("Stratum Host") },
                            placeholder = { Text("pool.nerdminer.io") },
                            singleLine = true,
                            modifier = Modifier.weight(1.7f)
                        )
                        OutlinedTextField(
                            value = customPort,
                            onValueChange = { customPort = it.filter { c -> c.isDigit() }.take(5) },
                            label = { Text("Port") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                validationError?.let {
                    Text(it, color = ThermalRed, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanLabel = label.trim()
                    val cleanAddr = address.trim()
                    val watts = wattsText.toLongOrNull() ?: 15L
                    val portInt = customPort.toIntOrNull()
                    when {
                        cleanLabel.isEmpty() -> validationError = "Please enter a label."
                        cleanAddr.length < 16 -> validationError = "Wallet address must be at least 16 characters."
                        watts !in 1L..50000L -> validationError = "Power must be between 1 and 50,000 W."
                        selectedPool == PoolProvider.CUSTOM && customHost.isBlank() ->
                            validationError = "Enter a custom Stratum host."
                        selectedPool == PoolProvider.CUSTOM && (portInt == null || portInt !in 1..65535) ->
                            validationError = "Enter a valid TCP port (1-65535)."
                        else -> {
                            onSave(
                                cleanLabel,
                                selectedCoin,
                                selectedPool,
                                cleanAddr,
                                watts,
                                if (selectedPool == PoolProvider.CUSTOM) customHost.trim() else null,
                                if (selectedPool == PoolProvider.CUSTOM) portInt else null
                            )
                        }
                    }
                },
                modifier = Modifier.testTag("confirm_save_wallet_button")
            ) {
                Text("Save to Cloud")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun StratumConfigDialog(
    coin: CoinType,
    poolName: String,
    host: String,
    port: Int,
    walletAddress: String,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var workerName by remember { mutableStateOf("rig01") }
    val commandText = remember(coin, host, port, walletAddress, workerName) {
        FormatUtils.buildRigCommand(coin, host, port, walletAddress, workerName)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Terminal,
                        contentDescription = null,
                        tint = TelemetryCyan
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Rig Stratum Setup", style = MaterialTheme.typography.titleLarge)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close dialog")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CoinBadge(coin)
                Text(
                    text = "$poolName ($host:$port)",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = if (coin == CoinType.XMR) {
                        "Run this command with XMRig on any Linux/Windows/macOS CPU rig to mine real Monero directly into $poolName:"
                    } else {
                        "Enter these Stratum v1 parameters into your Bitcoin ASIC, Bitaxe, or NerdMiner firmware:"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = workerName,
                    onValueChange = { workerName = it.take(24) },
                    label = { Text("Worker Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    color = ObsidianBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, RimOutline)
                ) {
                    Text(
                        text = commandText,
                        style = MonoCodeStyle,
                        color = TelemetryCyan,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(commandText))
                    onCopied("Copied Stratum rig config to clipboard.")
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = TelemetryCyan),
                modifier = Modifier.testTag("copy_stratum_command_button")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy Config")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
