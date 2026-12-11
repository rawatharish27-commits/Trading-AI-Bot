package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.PaperExecutionLaneCanvas
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel

@Composable
fun PaperScreen(viewModel: TradingViewModel) {
    val snapshot by viewModel.pipelineSnapshot.collectAsStateWithLifecycle()
    val goLiveApproved by viewModel.goLiveApproved.collectAsStateWithLifecycle()
    val profile by viewModel.brokerProfile.collectAsStateWithLifecycle()
    val selectedSymbol by viewModel.selectedSymbol.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TradingBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PhaseSlideBanner(
                slideNumber = "06 / 08",
                agentRange = "AGENTS 73–84 · NSE PAPER & ANGEL ONE LIVE",
                title = "PAPER FIRST. LIVE ONLY AFTER YOUR YES",
                accentColor = TradingOrange,
                subtitle = "Tap any lane stage (01–06) to inspect order flow, or route $selectedSymbol directly"
            )
        }

        item {
            PaperExecutionLaneCanvas(
                orders = snapshot.paperOrders,
                goLiveApproved = goLiveApproved,
                onToggleGoLive = { viewModel.toggleGoLive() },
                onStageTap = { stageIdx -> viewModel.inspectAgentNode(7, stageIdx) },
                modifier = Modifier.testTag("paper_execution_lane_canvas")
            )
        }

        // Go-Live Toggle + Direct Execution Test Row
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, if (goLiveApproved) TradingGreen else TradingYellow.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (goLiveApproved) "ANGEL ONE LIVE ROUTING ARMED" else "NSE PAPER SANDBOX ACTIVE",
                                color = if (goLiveApproved) TradingGreen else TradingYellow,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFont
                            )
                            Text(
                                text = if (profile.isAuthenticated) "Angel One linked: ${profile.userId} (NSE/NFO)" else "Connect Angel One in Connect tab for real broker orders",
                                color = TradingTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = goLiveApproved,
                            onCheckedChange = { viewModel.toggleGoLive() },
                            modifier = Modifier.testTag("paper_go_live_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TradingBackground,
                                checkedTrackColor = TradingGreen,
                                uncheckedThumbColor = TradingTextSecondary,
                                uncheckedTrackColor = TradingCard
                            )
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.placeManualStrategyOrder(selectedSymbol, "BUY") },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp).testTag("paper_test_buy"),
                            colors = ButtonDefaults.buttonColors(containerColor = TradingGreen),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Test BUY $selectedSymbol", color = TradingBackground, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                        Button(
                            onClick = { viewModel.placeManualStrategyOrder(selectedSymbol, "SELL") },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp).testTag("paper_test_sell"),
                            colors = ButtonDefaults.buttonColors(containerColor = TradingRed),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Test SELL $selectedSymbol", color = TradingTextPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // NSE ORDER BOOK WITH LIVE MTM P&L IN INR
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("NSE ORDER BOOK (${snapshot.paperOrders.size})", color = TradingTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                val pnl = snapshot.stats.totalPaperPnlInr
                Text(
                    text = "MTM: ${if (pnl >= 0) "+" else ""}₹${String.format("%.2f", pnl)}",
                    color = if (pnl >= 0) TradingGreen else TradingRed,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFont
                )
            }
        }

        if (snapshot.paperOrders.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = TradingSurface),
                    border = BorderStroke(1.dp, TradingCardBorder)
                ) {
                    Text(
                        text = "Tap 'Test BUY $selectedSymbol' above or wait for an NSE signal to clear all 12 Validation Gates and 12 Risk Limits.",
                        color = TradingTextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(snapshot.paperOrders, key = { it.orderId }) { order ->
                val sideColor = if (order.action == "BUY") TradingGreen else TradingRed
                val statusColor = if (order.isLiveBrokerOrder) TradingCyan else TradingGreen
                val pnlColor = if (order.pnlInr >= 0) TradingGreen else TradingRed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(TradingSurface)
                        .border(1.dp, TradingCardBorder, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(order.orderId, color = TradingTextMuted, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                            Text(order.symbol, color = TradingTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                            Text(order.action, color = sideColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                            Text(order.lots, color = TradingTextSecondary, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "${order.note} · LTP ₹${String.format("%.2f", order.currentLtp)}",
                            color = TradingTextSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${if (order.pnlInr >= 0) "+" else ""}₹${String.format("%.2f", order.pnlInr)}",
                            color = pnlColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFont
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(statusColor.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                            Text(order.status, color = statusColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        }
                    }
                }
            }
        }
    }
}
