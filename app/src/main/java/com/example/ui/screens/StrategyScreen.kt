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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel

@Composable
fun StrategyScreen(viewModel: TradingViewModel) {
    val snapshot by viewModel.pipelineSnapshot.collectAsStateWithLifecycle()
    val spec = snapshot.strategySpec
    val wf = snapshot.walkForward

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TradingBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PhaseSlideBanner(
                slideNumber = "03 / 08",
                agentRange = "AGENTS 25–48 · NSE STRATEGY & WALK-FORWARD",
                title = "ONE IDEA BECOMES TESTED, REVIEWED CODE",
                accentColor = TradingYellow,
                subtitle = "Live NSE rules for ${spec.symbol}, 40 unit invariants, 70/30 OOS walk-forward & direct order test"
            )
        }

        // RULES SPEC + Interactive Signal Execution Buttons
        item {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("rules_spec_card"),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingYellow.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("03 STRATEGY · RULES SPEC", color = TradingYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text(spec.symbol, color = TradingCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    Text(spec.ideaTitle, color = TradingTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    RuleRow("IF", spec.ifCondition, TradingCyan)
                    RuleRow("AND", spec.andCondition, TradingBlue)
                    RuleRow("THEN", spec.thenAction, TradingGreen)
                    RuleRow("EXIT", spec.exitRule, TradingYellow)

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.placeManualStrategyOrder(spec.symbol, "BUY") },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp).testTag("strategy_eval_buy"),
                            colors = ButtonDefaults.buttonColors(containerColor = TradingGreen),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Run BUY Signal", color = TradingBackground, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Button(
                            onClick = { viewModel.placeManualStrategyOrder(spec.symbol, "SELL") },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp).testTag("strategy_eval_sell"),
                            colors = ButtonDefaults.buttonColors(containerColor = TradingRed),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Run SELL Signal", color = TradingTextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // strategy.py Live Parameters Box
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingBackground),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("nse_strategy.py", color = TradingTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text("${spec.symbol} · ${spec.activeSession}", color = TradingTextMuted, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = """
PARAMS = {
  "symbol": "${spec.symbol}",
  "atr_mult": ${spec.atrMult},
  "ema_9": ₹${String.format("%.2f", spec.emaFast)},
  "ema_21": ₹${String.format("%.2f", spec.emaSlow)},
  "sma_50": ₹${String.format("%.2f", spec.sma50)},
  "rsi_14": ${String.format("%.1f", spec.rsiValue)}
}
                        """.trimIndent(),
                        color = TradingCyan,
                        fontSize = 11.sp,
                        fontFamily = JetBrainsMonoFont,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        // UNIT TESTS (40 Cells Grid — clickable)
        item {
            val passedCount = snapshot.unitTests.count { it.passed }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.inspectAgentNode(3, 7) },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("UNIT TESTS (40 NSE INVARIANTS)", color = TradingTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text("$passedCount / ${snapshot.unitTests.size} PASS", color = if (passedCount == snapshot.unitTests.size) TradingGreen else TradingYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    snapshot.unitTests.chunked(10).forEach { rowCells ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowCells.forEach { cell ->
                                Box(modifier = Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(3.dp)).background(if (cell.passed) TradingGreen else TradingYellow))
                            }
                        }
                    }
                }
            }
        }

        // 04 BACKTEST FARM (Clickable NSE workers)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingPurple.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("04 BACKTEST FARM · TAP WORKER TO FOCUS SYMBOL", color = TradingPurple, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    if (snapshot.backtestWorkers.isEmpty()) {
                        Text("Loading 15m NSE history for walk-forward backtest...", color = TradingTextSecondary, fontSize = 12.sp)
                    } else {
                        snapshot.backtestWorkers.chunked(3).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { worker ->
                                    val c = if (worker.status == "PASS") TradingGreen else TradingYellow
                                    val isSel = worker.symbol == spec.symbol
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSel) TradingCard else TradingBackground)
                                            .border(1.dp, if (isSel) TradingCyan else TradingCardBorder, RoundedCornerShape(8.dp))
                                            .clickable { viewModel.selectSymbol(worker.symbol) }
                                            .padding(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(38.dp)) {
                                            CircularProgressIndicator(progress = { worker.progress }, color = c, trackColor = TradingCardBorder, strokeWidth = 3.dp, modifier = Modifier.fillMaxSize())
                                            Text("${worker.winRate.toInt()}%", color = TradingTextPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(worker.symbol, color = TradingTextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${worker.trades} trades", color = c, fontSize = 8.sp, fontFamily = JetBrainsMonoFont)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // WALK-FORWARD & VERDICT BOARD
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("WALK-FORWARD (70/30 OOS SPLIT) & VERDICT", color = TradingTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("In-Sample Train (70%)", color = TradingTextSecondary, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                            Text("${String.format("%.1f", wf.trainWinRate)}%", color = TradingCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        }
                        LinearProgressIndicator(progress = { (wf.trainWinRate / 100.0).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = TradingCyan, trackColor = TradingCardBorder)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Out-of-Sample Test (30%)", color = TradingTextSecondary, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                            Text("${String.format("%.1f", wf.testWinRate)}%", color = TradingGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        }
                        LinearProgressIndicator(progress = { (wf.testWinRate / 100.0).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = TradingGreen, trackColor = TradingCardBorder)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(TradingGreenDim).border(1.dp, TradingGreen.copy(alpha = 0.4f), RoundedCornerShape(8.dp)).padding(10.dp)) {
                            Text("PASSED", color = TradingGreen, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                            Text("${wf.runsPassed}", color = TradingGreen, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        }
                        Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(TradingRedDim).border(1.dp, TradingRed.copy(alpha = 0.4f), RoundedCornerShape(8.dp)).padding(10.dp)) {
                            Text("FAILED", color = TradingRed, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                            Text("${wf.runsFailed}", color = TradingRed, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        }
                        Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(TradingBackground).border(1.dp, TradingCardBorder, RoundedCornerShape(8.dp)).padding(10.dp)) {
                            Text("PROFIT F.", color = TradingYellow, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                            Text(String.format("%.2f", wf.profitFactor), color = TradingYellow, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleRow(keyword: String, text: String, color: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(TradingBackground).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.18f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
            Text(keyword, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }
        Text(text, color = TradingTextPrimary, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
    }
}
