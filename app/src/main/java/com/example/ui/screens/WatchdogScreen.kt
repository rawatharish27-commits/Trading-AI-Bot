package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.DriftCheckChartCanvas
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.components.WatchdogRadarCanvas
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel

@Composable
fun WatchdogScreen(viewModel: TradingViewModel) {
    val snapshot by viewModel.pipelineSnapshot.collectAsStateWithLifecycle()
    val rateTelemetry by viewModel.rateTelemetry.collectAsStateWithLifecycle()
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
                slideNumber = "07 / 08",
                agentRange = "AGENTS 85–96 · NSE MONITORING & WATCHDOG",
                title = "96 AGENTS. BUILT TO CATCH MISTAKES.",
                accentColor = TradingPink,
                subtitle = "Tap any radar sensor or health tile to inspect live Angel One, NSE feed, and buffer telemetry"
            )
        }

        item {
            WatchdogRadarCanvas(
                healthTiles = snapshot.serviceHealth,
                onSensorTap = { idx -> viewModel.inspectAgentNode(0, idx) },
                modifier = Modifier.testTag("watchdog_radar_canvas")
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("SERVICE HEALTH (TAP TILE TO INSPECT)", color = TradingTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text("${stats.serviceHealthCount}/${stats.serviceHealthTotal}", color = TradingGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    snapshot.serviceHealth.chunked(3).forEachIndexed { rIdx, rowTiles ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowTiles.forEachIndexed { cIdx, tile ->
                                val tileIdx = rIdx * 3 + cIdx
                                val c = if (tile.healthy) TradingGreen else TradingRed
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (tile.healthy) TradingGreenDim.copy(alpha = 0.55f) else TradingRedDim)
                                        .border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                        .clickable {
                                            viewModel.inspectCustomNode(
                                                agentId = 85 + tileIdx,
                                                agentName = tile.name,
                                                phaseName = "01 WATCHDOG HEALTH",
                                                roleDescription = "Monitors real-time uptime and latency of ${tile.name} subsystem.",
                                                liveInput = "Service: ${tile.name.uppercase()}",
                                                liveOutput = "Status: ${tile.detail}",
                                                status = if (tile.healthy) "HEALTHY" else "ALERT",
                                                targetTabPhase = 0
                                            )
                                        }
                                        .padding(8.dp)
                                ) {
                                    Text(tile.name.uppercase(), color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                                    Text(tile.detail, color = TradingTextPrimary, fontSize = 9.sp, fontFamily = JetBrainsMonoFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            DriftCheckChartCanvas(
                expectedSeries = stats.expectedDriftSeries,
                paperSeries = stats.paperDriftSeries,
                modifier = Modifier.testTag("drift_check_chart")
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCyan.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("RATE LIMITER & BACKPRESSURE BUFFER FLOW", color = TradingCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text(
                            text = if (isBgRunning) "BG SYNC ON" else "UI LOOP",
                            color = if (isBgRunning) TradingGreen else TradingYellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFont
                        )
                    }
                    rateTelemetry.buckets.forEach { b ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(b.label, color = TradingTextSecondary, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
                            Text(
                                "${b.available}/${b.capacity} tok · ${b.requestsServed} ok · ${b.throttled} wait",
                                color = TradingGreen,
                                fontSize = 10.sp,
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    HorizontalDivider(color = TradingCardBorder, modifier = Modifier.padding(vertical = 2.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("429 Backoffs / Buffer Drops", color = TradingTextSecondary, fontSize = 11.sp)
                        Text(
                            "${rateTelemetry.backoffEvents} backoffs · ${rateTelemetry.bufferDropCount} drops",
                            color = if (rateTelemetry.backoffEvents > 0 || rateTelemetry.bufferDropCount > 0) TradingYellow else TradingCyan,
                            fontSize = 11.sp,
                            fontFamily = JetBrainsMonoFont
                        )
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingCard),
                border = BorderStroke(1.dp, TradingPink.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("MORNING ONE-PAGER · NSE SYSTEM SUMMARY", color = TradingPink, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    Text("Accuracy: ${stats.accuracyLevel}% | Top Setup: ${snapshot.strategySpec.ideaTitle}", color = TradingTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Checked ${stats.signalsChecked} live NSE setups (${stats.rejectedByRules} blocked by gates, ${stats.stoppedAtRiskRing} stopped by risk limits, ${stats.paperOrders} orders placed, MTM ₹${String.format("%.2f", stats.totalPaperPnlInr)}).", color = TradingTextSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}
