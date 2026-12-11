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
import com.example.broker.NseWatchlist
import com.example.data.TradingIdea
import com.example.ui.components.CandlestickChartCanvas
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.components.ResearchMeshCanvas
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel

@Composable
fun ResearchScreen(viewModel: TradingViewModel) {
    val snapshot by viewModel.pipelineSnapshot.collectAsStateWithLifecycle()
    val feedStatus by viewModel.feedStatus.collectAsStateWithLifecycle()
    val selectedSymbol by viewModel.selectedSymbol.collectAsStateWithLifecycle()
    val liveTicks by viewModel.liveTicks.collectAsStateWithLifecycle()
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
                slideNumber = "02 / 08",
                agentRange = "AGENTS 01–24 · NSE DATA & RESEARCH",
                title = "24 AGENTS FEED IT CLEAN NSE DATA",
                accentColor = TradingCyan,
                subtitle = "Tap any NSE stock/index below to switch OHLC candles, indicators, and ranked setups"
            )
        }

        // Interactive NSE Watchlist Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NseWatchlist.instruments.forEach { inst ->
                    val isSel = selectedSymbol == inst.displaySymbol
                    val tick = liveTicks[inst.displaySymbol]
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) TradingCyanDim else TradingSurface)
                            .border(1.dp, if (isSel) TradingCyan else TradingCardBorder, RoundedCornerShape(10.dp))
                            .clickable { viewModel.selectSymbol(inst.displaySymbol) }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                            .testTag("nse_symbol_chip_${inst.displaySymbol}")
                    ) {
                        Text(inst.displaySymbol, color = if (isSel) TradingCyan else TradingTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text(
                            text = if (tick != null) "₹${String.format("%.1f", tick.ltp)}" else "Loading...",
                            color = TradingTextSecondary,
                            fontSize = 10.sp,
                            fontFamily = JetBrainsMonoFont
                        )
                    }
                }
            }
        }

        // 01 MARKET DATA: 3-Track Hygiene Pipeline + Quarantine Zone
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("01 MARKET DATA · NSE CLEANING TRACKS", color = TradingCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text(feedStatus, color = TradingGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }

                    DataTrackRow("PRICE", listOf("tick-collector", "candle-builder", "gap-fixer", "data-validator"), TradingCyan) { agentIdx ->
                        viewModel.inspectAgentNode(1, agentIdx)
                    }
                    DataTrackRow("CONTEXT", listOf("session-tagger", "timezone-sync", "news-calendar", "symbol-mapper"), TradingBlue) { agentIdx ->
                        viewModel.inspectAgentNode(1, 4 + agentIdx)
                    }
                    DataTrackRow("QUALITY", listOf("spread-watcher", "volume-profiler", "feed-failover", "archive-writer"), TradingPurple) { agentIdx ->
                        viewModel.inspectAgentNode(1, 8 + agentIdx)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(TradingRedDim.copy(alpha = 0.65f))
                            .border(1.dp, TradingRed.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("QUARANTINE: ${stats.quarantinedTicks} toxic ticks blocked", color = TradingRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text("GAPS: ${stats.candleGaps} · IST", color = TradingCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                }
            }
        }

        // Interactive NSE Candlestick Chart
        item {
            CandlestickChartCanvas(
                candles = snapshot.activeCandles,
                symbol = snapshot.activeSymbol,
                sessionName = snapshot.currentSession,
                modifier = Modifier.testTag("live_candlestick_chart")
            )
        }

        // Interactive 12-Agent Research Mesh
        item {
            ResearchMeshCanvas(
                onMeshNodeTap = { nodeIdx, nodeName ->
                    viewModel.inspectAgentNode(2, nodeIdx)
                },
                modifier = Modifier.testTag("research_mesh_canvas")
            )
        }

        item {
            Text("RANKED NSE IDEAS (TAP ANY STOCK TO FOCUS)", color = TradingPurple, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }

        if (snapshot.rankedIdeas.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = TradingSurface),
                    border = BorderStroke(1.dp, TradingCardBorder)
                ) {
                    Text("Fetching NSE historical 15m candles...", color = TradingTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
                }
            }
        } else {
            items(snapshot.rankedIdeas, key = { "${it.rank}_${it.symbol}" }) { idea ->
                RankedIdeaCard(
                    idea = idea,
                    isFocused = idea.symbol == selectedSymbol,
                    onClick = { viewModel.selectSymbol(idea.symbol) }
                )
            }
        }
    }
}

@Composable
private fun DataTrackRow(
    trackName: String,
    nodes: List<String>,
    color: androidx.compose.ui.graphics.Color,
    onNodeTap: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(TradingBackground)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(trackName, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont, modifier = Modifier.width(56.dp))
        nodes.forEachIndexed { idx, n ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(5.dp))
                    .background(TradingSurface)
                    .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
                    .clickable { onNodeTap(idx) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(n.substringBefore("-"), color = TradingTextPrimary, fontSize = 8.sp, fontFamily = JetBrainsMonoFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun RankedIdeaCard(
    idea: TradingIdea,
    isFocused: Boolean,
    onClick: () -> Unit
) {
    val badgeColor = when (idea.status) {
        "TO STRATEGY" -> TradingGreen
        "QUEUED" -> TradingCyan
        "NEEDS DATA" -> TradingYellow
        else -> TradingRed
    }
    val filledSegments = ((idea.evidenceScore / 100f) * 6f).toInt().coerceIn(1, 6)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("ranked_idea_${idea.rank}"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = if (isFocused) TradingCard else TradingSurface),
        border = BorderStroke(1.dp, if (isFocused) TradingCyan else TradingCardBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    Text("#${idea.rank}", color = TradingPurple, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    Column {
                        Text(idea.title, color = TradingTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${idea.symbol} · ₹${String.format("%.2f", idea.currentLtp)} · ${idea.signalSide}", color = TradingTextSecondary, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor.copy(alpha = 0.16f))
                        .border(1.dp, badgeColor.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(idea.status, color = badgeColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("EVIDENCE ${idea.evidenceScore}%", color = TradingTextSecondary, fontSize = 9.sp, fontFamily = JetBrainsMonoFont, modifier = Modifier.width(86.dp))
                for (seg in 1..6) {
                    Box(modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(2.dp)).background(if (seg <= filledSegments) badgeColor else TradingCardBorder))
                }
            }
            Text(idea.description, color = TradingTextSecondary, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
        }
    }
}
