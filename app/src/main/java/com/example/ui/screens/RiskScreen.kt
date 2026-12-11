package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.HardLimitsRingCanvas
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel
import kotlin.math.roundToInt

@Composable
fun RiskScreen(viewModel: TradingViewModel) {
    val snapshot by viewModel.pipelineSnapshot.collectAsStateWithLifecycle()
    val isArmed by viewModel.isArmed.collectAsStateWithLifecycle()
    val riskConfig by viewModel.riskConfig.collectAsStateWithLifecycle()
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
                slideNumber = "05 / 08",
                agentRange = "AGENTS 61–72 · NSE HARD LIMITS & KILL SWITCH",
                title = "12 HARD LIMITS GUARD YOUR CAPITAL",
                accentColor = TradingRed,
                subtitle = "Tap any ring node to inspect guardrail rules or tap the center Kill Switch to halt orders"
            )
        }

        item {
            HardLimitsRingCanvas(
                isArmed = isArmed,
                stoppedCount = stats.stoppedAtRiskRing,
                passedCount = stats.passedToPaper,
                onToggleKillSwitch = { viewModel.toggleKillSwitch() },
                onLimitNodeTap = { nodeIdx -> viewModel.inspectAgentNode(6, nodeIdx) },
                modifier = Modifier.testTag("hard_limits_ring_canvas")
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("risk_sliders_card"),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingYellow.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("LIMITS YOU SET (LIVE INR ENFORCEMENT)", color = TradingYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)

                    RiskSliderRow(
                        label = "Risk per Trade",
                        valueLabel = "${String.format("%.1f", riskConfig.riskPerTradePct)}%",
                        value = riskConfig.riskPerTradePct.toFloat(),
                        valueRange = 0.5f..5.0f,
                        onValueChange = {
                            val rounded = (it * 10f).roundToInt() / 10.0
                            viewModel.updateRiskConfig(riskConfig.copy(riskPerTradePct = rounded))
                        },
                        testTag = "slider_risk_per_trade"
                    )
                    RiskSliderRow(
                        label = "Daily Drawdown Stop",
                        valueLabel = "-${String.format("%.1f", riskConfig.dailyDrawdownStopPct)}%",
                        value = riskConfig.dailyDrawdownStopPct.toFloat(),
                        valueRange = 1.0f..10.0f,
                        onValueChange = {
                            val rounded = (it * 10f).roundToInt() / 10.0
                            viewModel.updateRiskConfig(riskConfig.copy(dailyDrawdownStopPct = rounded))
                        },
                        testTag = "slider_daily_drawdown"
                    )
                    RiskSliderRow(
                        label = "Max Open Positions",
                        valueLabel = "${riskConfig.maxOpenPositions}",
                        value = riskConfig.maxOpenPositions.toFloat(),
                        valueRange = 1f..10f,
                        onValueChange = {
                            viewModel.updateRiskConfig(riskConfig.copy(maxOpenPositions = it.roundToInt().coerceAtLeast(1)))
                        },
                        testTag = "slider_max_positions"
                    )
                    RiskSliderRow(
                        label = "Max Spread Guard",
                        valueLabel = "${String.format("%.0f", riskConfig.maxSpreadBps)} bps",
                        value = riskConfig.maxSpreadBps.toFloat(),
                        valueRange = 5f..60f,
                        onValueChange = {
                            viewModel.updateRiskConfig(riskConfig.copy(maxSpreadBps = it.roundToInt().toDouble()))
                        },
                        testTag = "slider_max_spread"
                    )
                }
            }
        }

        item {
            Text("ACTIVE GUARDRAILS (TAP TO INSPECT)", color = TradingTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }

        items(snapshot.riskLimits, key = { it.id }) { limit ->
            val statusColor = when (limit.status) {
                "PASSED" -> TradingGreen
                "RESIZED" -> TradingYellow
                else -> TradingRed
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(TradingSurface)
                    .border(1.dp, TradingCardBorder, RoundedCornerShape(10.dp))
                    .clickable { viewModel.inspectAgentNode(6, limit.id - 1) }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${limit.name} (${limit.limitType})", color = TradingTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(limit.details, color = TradingTextSecondary, fontSize = 11.sp)
                }
                Box(modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(statusColor.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(limit.status, color = statusColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                }
            }
        }

        if (snapshot.riskLogs.isNotEmpty()) {
            item {
                Text("RISK LOG (AUDITED DECISIONS)", color = TradingRed, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
            }
            items(snapshot.riskLogs.take(6)) { log ->
                val c = when (log.verdict) {
                    "passed" -> TradingGreen
                    "resized" -> TradingYellow
                    else -> TradingRed
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(TradingSurface).border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(8.dp)).padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(log.agentName, color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text(log.message, color = TradingTextPrimary, fontSize = 11.sp)
                    }
                    Text(log.timestamp, color = TradingTextMuted, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                }
            }
        }
    }
}

@Composable
private fun RiskSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = TradingTextPrimary, fontSize = 12.sp)
            Text(valueLabel, color = TradingYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth().testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = TradingYellow,
                activeTrackColor = TradingYellow,
                inactiveTrackColor = TradingCardBorder
            )
        )
    }
}
