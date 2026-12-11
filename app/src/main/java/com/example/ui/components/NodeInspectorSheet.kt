package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AgentInspection
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeInspectorSheet(
    inspection: AgentInspection,
    onDismiss: () -> Unit,
    onRunCycle: () -> Unit,
    onOpenPhase: (Int) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = TradingSurface,
        contentColor = TradingTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null, tint = TradingCyan)
                    Column {
                        Text(
                            text = "AGENT #${inspection.agentId.toString().padStart(2, '0')} · ${inspection.agentName.uppercase()}",
                            color = TradingCyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFont
                        )
                        Text(
                            text = inspection.phaseName,
                            color = TradingTextSecondary,
                            fontSize = 11.sp,
                            fontFamily = JetBrainsMonoFont
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(TradingGreenDim)
                        .border(1.dp, TradingGreen, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = inspection.status,
                        color = TradingGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JetBrainsMonoFont
                    )
                }
            }

            Text(
                text = inspection.roleDescription,
                color = TradingTextSecondary,
                fontSize = 12.sp
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(TradingBackground)
                    .border(1.dp, TradingCardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("LIVE INPUT DATA", color = TradingTextMuted, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                Text(inspection.liveInput, color = TradingTextPrimary, fontSize = 12.sp, fontFamily = JetBrainsMonoFont)
                HorizontalDivider(color = TradingCardBorder)
                Text("COMPUTED OUTPUT / VERDICT", color = TradingTextMuted, fontSize = 9.sp, fontFamily = JetBrainsMonoFont)
                Text(inspection.liveOutput, color = TradingGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        onRunCycle()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("inspector_run_cycle_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = TradingGreen),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = TradingBackground, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Process Live Cycle", color = TradingBackground, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = {
                        onOpenPhase(inspection.targetTabPhase)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("inspector_open_module_btn"),
                    border = BorderStroke(1.dp, TradingCyan),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = TradingCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Module", color = TradingCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
