package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.broker.BrokerCredentials
import com.example.broker.BrokerType
import com.example.broker.TotpGenerator
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel
import kotlinx.coroutines.delay

@Composable
fun BrokerConnectScreen(viewModel: TradingViewModel) {
    val context = LocalContext.current
    val savedCreds by viewModel.savedCredentials.collectAsStateWithLifecycle()
    val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
    val profile by viewModel.brokerProfile.collectAsStateWithLifecycle()
    val funds by viewModel.brokerFunds.collectAsStateWithLifecycle()
    val positions by viewModel.brokerPositions.collectAsStateWithLifecycle()
    val liveTicks by viewModel.liveTicks.collectAsStateWithLifecycle()
    val rateTelemetry by viewModel.rateTelemetry.collectAsStateWithLifecycle()
    val feedStatus by viewModel.feedStatus.collectAsStateWithLifecycle()
    val feedLatencyMs by viewModel.feedLatencyMs.collectAsStateWithLifecycle()
    val isBgRunning by viewModel.isBackgroundServiceRunning.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isCycleRunning.collectAsStateWithLifecycle()

    var selectedBroker by remember(savedCreds) { mutableStateOf(savedCreds.brokerType) }
    var clientId by remember(savedCreds) { mutableStateOf(savedCreds.clientId) }
    var apiKey by remember(savedCreds) { mutableStateOf(savedCreds.apiKey) }
    var apiSecret by remember(savedCreds) { mutableStateOf(savedCreds.apiSecret) }
    var pin by remember(savedCreds) { mutableStateOf(savedCreds.pin) }
    var totpKey by remember(savedCreds) { mutableStateOf(savedCreds.totpKey) }
    var customEndpoint by remember(savedCreds) { mutableStateOf(savedCreds.customEndpoint) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.startBackgroundEngine()
    }

    var currentTotp by remember { mutableStateOf("------") }
    var secondsRemaining by remember { mutableIntStateOf(30) }
    LaunchedEffect(totpKey) {
        while (true) {
            currentTotp = if (totpKey.isNotBlank()) TotpGenerator.resolveOtp(totpKey).ifBlank { "------" } else "------"
            secondsRemaining = TotpGenerator.secondsRemaining()
            delay(1000L)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TradingBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PhaseSlideBanner(
                slideNumber = "NSE BROKER",
                agentRange = "ANGEL ONE SMARTAPI · AES-256-GCM ENCRYPTED",
                title = "ANGEL ONE & NSE LIVE CONNECTION",
                accentColor = TradingGreen,
                subtitle = "Enter Client ID, SmartAPI Key, MPIN & TOTP Secret (or 6-digit OTP) to sync RMS funds & SmartStream"
            )
        }

        // Credentials & Connection Form
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.VpnKey, contentDescription = "Broker Key", tint = TradingGreen)
                        Text(
                            text = connectionStatus,
                            color = if (profile.isAuthenticated) TradingGreen else TradingYellow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFont
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BrokerType.entries.forEach { broker ->
                            val isSelected = selectedBroker == broker
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) TradingGreenDim else TradingBackground)
                                    .border(1.dp, if (isSelected) TradingGreen else TradingCardBorder, RoundedCornerShape(8.dp))
                                    .clickable { selectedBroker = broker }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                                    .testTag("broker_chip_${broker.name}")
                            ) {
                                Text(
                                    text = broker.displayName,
                                    color = if (isSelected) TradingGreen else TradingTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = JetBrainsMonoFont
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = clientId,
                        onValueChange = { clientId = it },
                        label = { Text(if (selectedBroker == BrokerType.ANGEL_ONE) "Angel One Client ID (e.g. A123456)" else "Client ID / Account ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("broker_client_id_input")
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(if (selectedBroker == BrokerType.ANGEL_ONE) "SmartAPI Key (X-PrivateKey)" else "API Key / App Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("broker_api_key_input")
                    )
                    if (selectedBroker != BrokerType.ANGEL_ONE) {
                        OutlinedTextField(
                            value = apiSecret,
                            onValueChange = { apiSecret = it },
                            label = { Text("API Secret / Access Token") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("broker_api_secret_input")
                        )
                    }
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it },
                        label = { Text(if (selectedBroker == BrokerType.ANGEL_ONE) "Angel One MPIN (4-digit PIN)" else "PIN / Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("broker_pin_input")
                    )
                    OutlinedTextField(
                        value = totpKey,
                        onValueChange = { totpKey = it },
                        label = { Text("TOTP Base32 Secret Key OR 6-Digit OTP") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("broker_totp_input")
                    )
                    if (selectedBroker == BrokerType.CUSTOM) {
                        OutlinedTextField(
                            value = customEndpoint,
                            onValueChange = { customEndpoint = it },
                            label = { Text("Custom HTTPS Broker Base URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("broker_custom_endpoint_input")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(TradingBackground)
                            .border(1.dp, TradingCyan.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Lock, contentDescription = "RFC 6238 TOTP", tint = TradingCyan, modifier = Modifier.size(16.dp))
                            Text("ACTIVE OTP:", color = TradingTextSecondary, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                            Text(currentTotp, color = TradingCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        }
                        Text("${secondsRemaining}s", color = TradingYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.connectBroker(
                                    BrokerCredentials(
                                        brokerType = selectedBroker,
                                        brokerName = selectedBroker.displayName,
                                        clientId = clientId.trim(),
                                        apiKey = apiKey.trim(),
                                        apiSecret = apiSecret.trim(),
                                        pin = pin.trim(),
                                        totpKey = totpKey.trim(),
                                        customEndpoint = customEndpoint.trim()
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("broker_connect_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = TradingGreen),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = TradingBackground, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Connect & Sync", color = TradingBackground, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        if (profile.isAuthenticated || savedCreds.clientId.isNotBlank()) {
                            OutlinedButton(
                                onClick = { viewModel.disconnectBroker() },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("broker_disconnect_button"),
                                border = BorderStroke(1.dp, TradingRed),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Disconnect", color = TradingRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // 24/7 Background Trading Sync Foreground Service Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, if (isBgRunning) TradingGreen else TradingCyan.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = "Background Sync",
                                tint = if (isBgRunning) TradingGreen else TradingCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                "24/7 BACKGROUND ENGINE",
                                color = if (isBgRunning) TradingGreen else TradingCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFont
                            )
                        }
                        Text(
                            text = if (isBgRunning) {
                                "Foreground dataSync service active — Angel SmartStream & 96 agents stay synced when minimized."
                            } else {
                                "Keep NSE feeds, rate limiters & 96-agent processing running in background."
                            },
                            color = TradingTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = isBgRunning,
                        onCheckedChange = { enable ->
                            if (enable) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.startBackgroundEngine()
                                }
                            } else {
                                viewModel.stopBackgroundEngine()
                            }
                        },
                        modifier = Modifier.testTag("background_engine_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = TradingBackground,
                            checkedTrackColor = TradingGreen
                        )
                    )
                }
            }
        }

        // Synced Profile, Account RMS Funds & Sync Button
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("ACCOUNT PROFILE & RMS FUNDS", color = TradingGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text("Sync: ${profile.lastSyncTime}", color = TradingTextMuted, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                    }
                    Text("Broker: ${profile.broker} | User: ${profile.userName} (${profile.userId})", color = TradingTextPrimary, fontSize = 12.sp)
                    if (profile.exchanges.isNotEmpty()) {
                        Text("Exchanges: ${profile.exchanges.joinToString(", ")}", color = TradingCyan, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
                    }
                    if (profile.lastApiMessage.isNotBlank()) {
                        Text("API Response: ${profile.lastApiMessage}", color = TradingYellow, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                    }
                    HorizontalDivider(color = TradingCardBorder, modifier = Modifier.padding(vertical = 4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Available Cash", color = TradingTextSecondary, fontSize = 12.sp)
                        Text("₹${String.format("%,.2f", funds.availableCash)}", color = TradingGreen, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Utilized Margin", color = TradingTextSecondary, fontSize = 12.sp)
                        Text("₹${String.format("%,.2f", funds.utilizedMargin)}", color = TradingYellow, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Net Equity (M2M ₹${String.format("%.2f", funds.m2mUnrealized)})", color = TradingTextSecondary, fontSize = 12.sp)
                        Text("₹${String.format("%,.2f", funds.netEquity)}", color = TradingTextPrimary, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    if (profile.isAuthenticated) {
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { viewModel.syncAccountNow() },
                            enabled = !isSyncing,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).testTag("sync_rms_button"),
                            border = BorderStroke(1.dp, TradingCyan),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, tint = TradingCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sync Profile, RMS & Positions Now", color = TradingCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Angel One Per-Endpoint Rate Limiter Buckets
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCyan.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("ANGEL ONE API RATE LIMITERS", color = TradingCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text("429 Backoffs: ${rateTelemetry.backoffEvents}", color = if (rateTelemetry.backoffEvents > 0) TradingRed else TradingGreen, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                    }
                    rateTelemetry.buckets.forEach { bucket ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(bucket.label, color = TradingTextSecondary, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
                            Text(
                                "${bucket.available}/${bucket.capacity} tok · ${bucket.requestsServed} req · ${bucket.throttled} wait",
                                color = TradingTextPrimary,
                                fontSize = 10.sp,
                                fontFamily = JetBrainsMonoFont
                            )
                        }
                    }
                }
            }
        }

        // Open Angel One Live Positions
        if (positions.isNotEmpty() || profile.isAuthenticated) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = TradingSurface),
                    border = BorderStroke(1.dp, TradingCardBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("OPEN ANGEL ONE POSITIONS (${positions.size})", color = TradingGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        if (positions.isEmpty()) {
                            Text("No open intraday/delivery positions in Angel One account.", color = TradingTextMuted, fontSize = 11.sp)
                        } else {
                            positions.forEach { pos ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column {
                                        Text("${pos.tradingSymbol} (${pos.productType})", color = TradingTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                                        Text("Qty: ${pos.netQty} · Avg ₹${String.format("%.2f", pos.avgPrice)}", color = TradingTextSecondary, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                                    }
                                    val pnlColor = if (pos.pnl >= 0) TradingGreen else TradingRed
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("LTP ₹${String.format("%.2f", pos.ltp)}", color = TradingTextPrimary, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
                                        Text("₹${String.format("%.2f", pos.pnl)}", color = pnlColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Live NSE Tick-by-Tick Feed
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("LIVE NSE TICK STREAM (TAP TO FOCUS)", color = TradingCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                Text("$feedStatus · ${feedLatencyMs}ms", color = TradingGreen, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
            }
        }

        if (liveTicks.isEmpty()) {
            item {
                Text("Connecting live NSE exchange feed / Angel SmartStream...", color = TradingTextSecondary, fontSize = 12.sp)
            }
        } else {
            items(liveTicks.values.toList(), key = { it.displaySymbol }) { tick ->
                val chgColor = if (tick.changePercent >= 0) TradingGreen else TradingRed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(TradingSurface)
                        .border(1.dp, TradingCardBorder, RoundedCornerShape(10.dp))
                        .clickable { viewModel.selectSymbol(tick.displaySymbol) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(tick.displaySymbol, color = TradingTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                            Text(tick.source, color = TradingCyan, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                        }
                        Text(
                            text = if (tick.isSyntheticSpread) {
                                "LTP-Only NSE Feed (Depth N/A)"
                            } else {
                                "Bid ₹${String.format("%.2f", tick.bid)} · Ask ₹${String.format("%.2f", tick.ask)} · ${String.format("%.1f", tick.spreadBps)} bps"
                            },
                            color = TradingTextSecondary,
                            fontSize = 10.sp,
                            fontFamily = JetBrainsMonoFont
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("₹${String.format("%,.2f", tick.ltp)}", color = TradingTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text(
                            text = "${if (tick.changePercent >= 0) "+" else ""}${String.format("%.2f", tick.changePercent)}%",
                            color = chgColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFont
                        )
                    }
                }
            }
        }
    }
}
