package com.example.ui.screens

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.AgentNetworkRadialCanvas
import com.example.ui.components.PhaseColors
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel

@Composable
fun OverviewScreen(
    viewModel: TradingViewModel,
    onNavigateToPhase: (Int) -> Unit,
    onOpenBrokerTab: () -> Unit
) {
    val snapshot by viewModel.pipelineSnapshot.collectAsStateWithLifecycle()
    val isArmed by viewModel.isArmed.collectAsStateWithLifecycle()
    val goLiveApproved by viewModel.goLiveApproved.collectAsStateWithLifecycle()
    val feedStatus by viewModel.feedStatus.collectAsStateWithLifecycle()
    val feedLatencyMs by viewModel.feedLatencyMs.collectAsStateWithLifecycle()
    val liveTicks by viewModel.liveTicks.collectAsStateWithLifecycle()
    val profile by viewModel.brokerProfile.collectAsStateWithLifecycle()
    val funds by viewModel.brokerFunds.collectAsStateWithLifecycle()
    val rateTelemetry by viewModel.rateTelemetry.collectAsStateWithLifecycle()
    val isCycleRunning by viewModel.isCycleRunning.collectAsStateWithLifecycle()
    val isBgRunning by viewModel.isBackgroundServiceRunning.collectAsStateWithLifecycle()
    val stats = snapshot.stats

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TradingBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PhaseSlideBanner(
                slideNumber = "01 / 08",
                agentRange = "96 AI AGENTS · NSE INDIA SYSTEM MAP",
                title = "96 AI AGENTS RUN THIS NSE SYSTEM",
                accentColor = TradingCyan,
                subtitle = "$feedStatus (${feedLatencyMs}ms) · Accuracy ${stats.accuracyLevel}% · Active: ${snapshot.activeSymbol}"
            )
        }

        // Action Bar: Run Cycle Now + Active Broker Pill
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.forceRunCycle() },
                    enabled = !isCycleRunning,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("run_cycle_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = TradingCyan),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (isCycleRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = TradingBackground, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = TradingBackground, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Process Live NSE Cycle", color = TradingBackground, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onOpenBrokerTab,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("overview_broker_button"),
                    border = BorderStroke(1.dp, if (profile.isAuthenticated) TradingGreen else TradingYellow),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (profile.isAuthenticated) "Angel: ₹${String.format("%,.0f", funds.netEquity)}" else "Angel Login",
                        color = if (profile.isAuthenticated) TradingGreen else TradingYellow,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        fontFamily = JetBrainsMonoFont
                    )
                }
            }
        }

        // Clickable Inputs Row
        item {
            val inputs = listOf(
                Triple("NSE Ticks (${liveTicks.size})", liveTicks.isNotEmpty()) { onNavigateToPhase(1) },
                Triple("15m Candles (${snapshot.activeCandles.size})", snapshot.activeCandles.isNotEmpty()) { onNavigateToPhase(1) },
                Triple(snapshot.currentSession, true) { onNavigateToPhase(3) },
                Triple("Rate: ${rateTelemetry.availableTokens} tok", true) { onNavigateToPhase(0) },
                Triple(if (isBgRunning) "24/7 Sync: ON" else "BG Sync: OFF", isBgRunning) { onOpenBrokerTab() },
                Triple("Angel One API", profile.isAuthenticated) { onOpenBrokerTab() },
                Triple("Journal (${snapshot.paperOrders.size})", true) { onNavigateToPhase(7) }
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                inputs.forEach { (label, active, onClick) ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(TradingSurface)
                            .border(1.dp, if (active) TradingCyan.copy(alpha = 0.45f) else TradingCardBorder, RoundedCornerShape(8.dp))
                            .clickable(onClick = onClick)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(if (active) TradingGreen else TradingTextMuted)
                        )
                        Text(label, color = TradingTextPrimary, fontSize = 10.sp, fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // Interactive 96-Agent Radial Network Map
        item {
            AgentNetworkRadialCanvas(
                agentGroups = viewModel.agentGroups,
                isArmed = isArmed,
                onPhaseClick = onNavigateToPhase,
                onAgentTap = { phaseIdx, agentIdx -> viewModel.inspectAgentNode(phaseIdx, agentIdx) },
                onCoreTap = {
                    viewModel.forceRunCycle()
                    viewModel.inspectCustomNode(
                        agentId = 0,
                        agentName = "96-AGENT QUANT CORE",
                        phaseName = "CENTRAL ORCHESTRATOR",
                        roleDescription = "Coordinates NSE live feeds, research ranking, 12 code gates, risk guardrails, and Angel One execution.",
                        liveInput = "${liveTicks.size} NSE ticks · Accuracy ${stats.accuracyLevel}%",
                        liveOutput = "Runs=${stats.agentRuns} · Validated=${stats.funnelValidated} · Orders=${stats.paperOrders}",
                        status = if (isArmed) "ARMED" else "HALTED",
                        targetTabPhase = 1
                    )
                },
                modifier = Modifier.testTag("agent_network_radial_canvas")
            )
        }

        // 8 Phase Cluster Cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("8 AGENT CLUSTERS (TAP TO OPEN)", color = TradingTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                viewModel.agentGroups.chunked(2).forEachIndexed { rowIdx, pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEachIndexed { colIdx, group ->
                            val idx = rowIdx * 2 + colIdx
                            val color = PhaseColors[idx % PhaseColors.size]
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onNavigateToPhase(idx) }
                                    .testTag("phase_cluster_card_${group.id}"),
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                                border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${group.phase} ${group.name.uppercase()}", color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(group.status, color = TradingTextMuted, fontSize = 8.sp, fontFamily = JetBrainsMonoFont)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    group.agentNames.take(3).forEach { agentName ->
                                        Text("• $agentName", color = TradingTextSecondary, fontSize = 10.sp, fontFamily = JetBrainsMonoFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // SCOREBOARD
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("SCOREBOARD (LIVE NSE TELEMETRY)", color = TradingTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text("ACCURACY ${stats.accuracyLevel}%", color = TradingGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScoreboardMetricTile("Agent runs", "${stats.agentRuns}", TradingCyan, Modifier.weight(1f))
                        ScoreboardMetricTile("Signals checked", "${stats.signalsChecked}", TradingBlue, Modifier.weight(1f))
                        ScoreboardMetricTile("Rejected rules", "${stats.rejectedByRules}", TradingRed, Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScoreboardMetricTile("Orders / Fills", "${stats.paperOrders}", TradingGreen, Modifier.weight(1f))
                        ScoreboardMetricTile("MTM P&L (INR)", "₹${String.format("%.0f", stats.totalPaperPnlInr)}", if (stats.totalPaperPnlInr >= 0) TradingGreen else TradingRed, Modifier.weight(1f))
                        ScoreboardMetricTile("Waiting YES", "${stats.waitingForYourYes}", TradingPurple, Modifier.weight(1f))
                    }
                }
            }
        }

        // NEEDS YOUR YES
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingCard),
                border = BorderStroke(1.dp, if (goLiveApproved) TradingGreen else TradingYellow.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("NEEDS YOUR YES (HUMAN SIGN-OFF)", color = TradingYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text(if (goLiveApproved) "ANGEL LIVE ARMED" else "PAPER ONLY", color = if (goLiveApproved) TradingGreen else TradingYellow, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.toggleGoLive() },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("overview_go_live_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = if (goLiveApproved) TradingGreen else TradingYellow),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = TradingBackground, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (goLiveApproved) "Live Approved" else "Go Live? Tap YES", color = TradingBackground, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { viewModel.toggleKillSwitch() },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("overview_kill_switch_button"),
                            border = BorderStroke(1.dp, if (isArmed) TradingGreen else TradingRed),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = if (isArmed) TradingGreen else TradingRed, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isArmed) "Ring: ARMED" else "Ring: HALTED", color = if (isArmed) TradingGreen else TradingRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // AGENT LOG
        item {
            Text("AGENT LOG (LIVE EXECUTION STREAM)", color = TradingTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }

        if (snapshot.agentLogs.isEmpty()) {
            item {
                Text("Streaming NSE prices into 96-agent pipeline...", color = TradingTextMuted, fontSize = 12.sp, fontFamily = JetBrainsMonoFont)
            }
        } else {
            items(snapshot.agentLogs.take(8)) { log ->
                val tagColor = when (log.tag) {
                    "done", "passed" -> TradingGreen
                    "flagged" -> TradingYellow
                    "blocked" -> TradingRed
                    else -> TradingCyan
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(TradingSurface)
                        .border(1.dp, TradingCardBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(log.timestamp, color = TradingTextMuted, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                    Text(log.agentName, color = TradingCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont, modifier = Modifier.width(96.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(log.message, color = TradingTextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Box(modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(tagColor.copy(alpha = 0.16f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(log.tag, color = tagColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreboardMetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(TradingBackground)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(8.dp))
            .padding(10.dp)
    ) {
        Text(label, color = TradingTextSecondary, fontSize = 9.sp, fontFamily = InterFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(modifier = Modifier.height(3.dp))
        Text(value, color = accent, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
    }
}
