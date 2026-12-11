package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.PhaseSlideBanner
import com.example.ui.theme.*
import com.example.viewmodel.AiUiState
import com.example.viewmodel.TradingViewModel

@Composable
fun AiAssistantScreen(viewModel: TradingViewModel) {
    var promptInput by remember { mutableStateOf("") }
    val aiState by viewModel.aiUiState.collectAsStateWithLifecycle()
    val snapshot by viewModel.pipelineSnapshot.collectAsStateWithLifecycle()

    val quickPrompts = listOf(
        "Analyze ${snapshot.activeSymbol} Setup",
        "Summarize Agent & Reject Logs",
        "Audit 12 Gates & Risk Limits",
        "Evaluate NSE Accuracy Level"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TradingBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PhaseSlideBanner(
                slideNumber = "GEMINI AI",
                agentRange = "FIREBASE AI LOGIC · LIVE NSE QUANT COPILOT",
                title = "AI STRATEGY & LOG EXPLAINER",
                accentColor = TradingCyan,
                subtitle = "Reads live ${snapshot.activeSymbol} OHLC, ${snapshot.stats.accuracyLevel}% accuracy & Angel One telemetry"
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TradingSurface),
                border = BorderStroke(1.dp, TradingCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickPrompts.forEachIndexed { idx, chip ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(TradingBackground)
                                    .border(1.dp, TradingCyan.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .clickable {
                                        promptInput = chip
                                        viewModel.askAiAssistant(chip)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                                    .testTag("ai_quick_prompt_$idx")
                            ) {
                                Text(chip, color = TradingCyan, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = promptInput,
                        onValueChange = { promptInput = it },
                        label = { Text("Ask about NIFTY, BANKNIFTY, EMA signals, rejects, or risk...") },
                        modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TradingGreen,
                            unfocusedBorderColor = TradingCardBorder,
                            focusedLabelColor = TradingGreen,
                            unfocusedLabelColor = TradingTextSecondary,
                            focusedTextColor = TradingTextPrimary,
                            unfocusedTextColor = TradingTextPrimary
                        )
                    )

                    Button(
                        onClick = { if (promptInput.isNotBlank()) viewModel.askAiAssistant(promptInput) },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("ai_ask_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = TradingGreen),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = TradingBackground, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ask NSE AI Strategist", color = TradingBackground, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        item {
            when (val state = aiState) {
                is AiUiState.Idle -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = TradingSurface),
                        border = BorderStroke(1.dp, TradingCardBorder)
                    ) {
                        Text(
                            text = "Tap a quick prompt chip above or ask any question about your live NSE telemetry.",
                            color = TradingTextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
                is AiUiState.Loading -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = TradingSurface)
                    ) {
                        Row(modifier = Modifier.padding(20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = TradingGreen, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Streaming live NSE analysis...", color = TradingTextPrimary, fontFamily = JetBrainsMonoFont, fontSize = 12.sp)
                        }
                    }
                }
                is AiUiState.Streaming -> AiResponseCard(text = state.text + " ▊")
                is AiUiState.Success -> AiResponseCard(text = state.text)
                is AiUiState.Error -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = TradingRedDim),
                        border = BorderStroke(1.dp, TradingRed)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("AI Strategist Error", color = TradingRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(state.message, color = TradingTextPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiResponseCard(text: String) {
    val formatted = remember(text) { formatMarkdownToAnnotatedString(text) }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("ai_response_card"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = TradingSurface),
        border = BorderStroke(1.dp, TradingGreen.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("NSE STRATEGIST ANALYSIS", color = TradingGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = formatted, color = TradingTextPrimary, fontSize = 13.sp, lineHeight = 20.sp)
        }
    }
}

private fun formatMarkdownToAnnotatedString(raw: String): AnnotatedString {
    return buildAnnotatedString {
        val lines = raw.lines()
        lines.forEachIndexed { lineIdx, rawLine ->
            val trimmed = rawLine.trim()
            when {
                trimmed == "---" || trimmed == "***" -> {
                    withStyle(SpanStyle(color = TradingCardBorder)) {
                        append("────────────────────────")
                    }
                }
                trimmed.startsWith("#### ") -> {
                    withStyle(SpanStyle(color = TradingCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)) {
                        appendInlineFormatted(trimmed.removePrefix("#### ").trim())
                    }
                }
                trimmed.startsWith("### ") -> {
                    withStyle(SpanStyle(color = TradingGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp)) {
                        appendInlineFormatted(trimmed.removePrefix("### ").trim())
                    }
                }
                trimmed.startsWith("## ") -> {
                    withStyle(SpanStyle(color = TradingGreen, fontWeight = FontWeight.Bold, fontSize = 15.sp)) {
                        appendInlineFormatted(trimmed.removePrefix("## ").trim())
                    }
                }
                trimmed.startsWith("* ") || trimmed.startsWith("- ") -> {
                    withStyle(SpanStyle(color = TradingCyan, fontWeight = FontWeight.Bold)) {
                        append("• ")
                    }
                    appendInlineFormatted(trimmed.drop(2).trim())
                }
                else -> appendInlineFormatted(rawLine)
            }
            if (lineIdx < lines.lastIndex) append("\n")
        }
    }
}

private fun AnnotatedString.Builder.appendInlineFormatted(text: String) {
    var i = 0
    while (i < text.length) {
        if (i + 1 < text.length && text[i] == '*' && text[i + 1] == '*') {
            val end = text.indexOf("**", i + 2)
            if (end != -1) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TradingTextPrimary)) {
                    append(text.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
        }
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end != -1) {
                withStyle(SpanStyle(fontFamily = JetBrainsMonoFont, color = TradingCyan, background = TradingBackground)) {
                    append(" ${text.substring(i + 1, end)} ")
                }
                i = end + 1
                continue
            }
        }
        append(text[i])
        i++
    }
}
