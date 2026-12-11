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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.components.ValidationFunnelCanvas
import com.example.ui.theme.*
import com.example.viewmodel.TradingViewModel

@Composable
fun ValidationScreen(viewModel: TradingViewModel) {
    val snapshot by viewModel.pipelineSnapshot.collectAsStateWithLifecycle()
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
                slideNumber = "04 / 08",
                agentRange = "AGENTS 49–60 · DETERMINISTIC NSE VALIDATION",
                title = "AI SUGGESTS. YOUR CODE VALIDATES.",
                accentColor = TradingGreen,
                subtitle = "Tap any gate node on the funnel to inspect or toggle any of the 12 deterministic rules"
            )
        }

        item {
            ValidationFunnelCanvas(
                gates = snapshot.validationGates,
                suggested = stats.funnelSuggested,
                rejected = stats.funnelRejected,
                validated = stats.funnelValidated,
                onGateTap = { gate ->
                    viewModel.inspectCustomNode(
                        agentId = 48 + gate.id,
                        agentName = gate.name,
                        phaseName = "06 VALIDATION FUNNEL",
                        roleDescription = gate.description,
                        liveInput = "Symbol: ${snapshot.activeSymbol} · Enabled: ${gate.enabled}",
                        liveOutput = "Last: ${gate.lastReason} · Rejections: ${gate.rejectionCount}",
                        status = if (!gate.enabled) "BYPASSED" else if (gate.passedLast) "PASSED" else "REJECTED",
                        targetTabPhase = 5
                    )
                },
                modifier = Modifier.testTag("validation_funnel_canvas")
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("SUGGESTED", color = TradingTextSecondary, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                        Text("${stats.funnelSuggested}", color = TradingCyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    Column {
                        Text("REJECTED", color = TradingTextSecondary, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                        Text("${stats.funnelRejected}", color = TradingRed, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("VALIDATED", color = TradingTextSecondary, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                        Text("${stats.funnelValidated}", color = TradingGreen, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                    }
                }
            }
        }

        item {
            Text("12 DETERMINISTIC CODE GATES", color = TradingGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }

        items(snapshot.validationGates, key = { it.id }) { gate ->
            val accent = when {
                !gate.enabled -> TradingTextMuted
                !gate.passedLast -> TradingRed
                else -> TradingGreen
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.inspectAgentNode(5, gate.id - 1) }
                    .testTag("validation_gate_${gate.name}"),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${gate.id.toString().padStart(2, '0')}. ${gate.name}", color = TradingTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                            Text("Rej: ${gate.rejectionCount}", color = if (gate.rejectionCount > 0) TradingRed else TradingTextMuted, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                        }
                        Text("${gate.description} (${gate.lastReason})", color = TradingTextSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Switch(
                        checked = gate.enabled,
                        onCheckedChange = { viewModel.toggleValidationGate(gate.name) },
                        modifier = Modifier.testTag("toggle_gate_${gate.name}"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = TradingBackground,
                            checkedTrackColor = TradingGreen,
                            uncheckedThumbColor = TradingTextSecondary,
                            uncheckedTrackColor = TradingCard
                        )
                    )
                }
            }
        }

        if (snapshot.rejectLogs.isNotEmpty()) {
            item {
                Text("REJECT LOG (EVERY NO HAS A REASON)", color = TradingRed, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
            }
            items(snapshot.rejectLogs.take(6)) { rej ->
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(TradingRedDim.copy(alpha = 0.55f)).border(1.dp, TradingRed.copy(alpha = 0.35f), RoundedCornerShape(8.dp)).padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${rej.symbol} · ${rej.gateName}", color = TradingRed, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
                        Text(rej.reason, color = TradingTextPrimary, fontSize = 11.sp)
                    }
                    Text(rej.timestamp, color = TradingTextMuted, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                }
            }
        }
    }
}
