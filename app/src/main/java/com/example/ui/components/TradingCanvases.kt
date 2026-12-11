package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.broker.HistoricalCandle
import com.example.data.AgentGroup
import com.example.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

val PhaseColors = listOf(
    TradingPink,   // 01 Monitoring
    TradingCyan,   // 02 Market Data
    TradingBlue,   // 03 Research
    TradingYellow, // 04 Strategy
    TradingPurple, // 05 Backtest
    TradingGreen,  // 06 Validation
    TradingRed,    // 07 Risk
    TradingOrange  // 08 Paper Exec
)

@Composable
fun AgentNetworkRadialCanvas(
    agentGroups: List<AgentGroup>,
    isArmed: Boolean,
    onPhaseClick: (Int) -> Unit,
    onAgentTap: (Int, Int) -> Unit,
    onCoreTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "network_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "pulse"
    )

    var selectedPair by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(310.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(TradingSurface)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(14.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(agentGroups) {
                    detectTapGestures { tapOffset ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val center = Offset(w / 2f, h / 2f)
                        val minDim = minOf(w, h)
                        val innerRingR = minDim * 0.21f
                        val outerRingR = minDim * 0.41f

                        // Check center AI core tap
                        if (hypot(tapOffset.x - center.x, tapOffset.y - center.y) <= 26.dp.toPx()) {
                            onCoreTap()
                            return@detectTapGestures
                        }

                        // Find nearest agent dot or phase hub within 28dp
                        var bestDist = 28.dp.toPx()
                        var bestMatch: Pair<Int, Int>? = null
                        val phaseCount = agentGroups.size.coerceAtLeast(8)
                        val fanSpread = 0.34

                        for (pIdx in 0 until phaseCount) {
                            val baseAngle = (-90.0 + pIdx * (360.0 / phaseCount)) * PI / 180.0
                            val hub = Offset(
                                center.x + (innerRingR * cos(baseAngle)).toFloat(),
                                center.y + (innerRingR * sin(baseAngle)).toFloat()
                            )
                            val hubDist = hypot(tapOffset.x - hub.x, tapOffset.y - hub.y)
                            if (hubDist < bestDist) {
                                bestDist = hubDist
                                bestMatch = pIdx to 0
                            }
                            for (aIdx in 0 until 12) {
                                val offsetFactor = (aIdx - 5.5) / 5.5
                                val agentAngle = baseAngle + offsetFactor * fanSpread
                                val radiusJitter = outerRingR + (if (aIdx % 2 == 0) 6.dp.toPx() else -6.dp.toPx())
                                val agentPos = Offset(
                                    center.x + (radiusJitter * cos(agentAngle)).toFloat(),
                                    center.y + (radiusJitter * sin(agentAngle)).toFloat()
                                )
                                val d = hypot(tapOffset.x - agentPos.x, tapOffset.y - agentPos.y)
                                if (d < bestDist) {
                                    bestDist = d
                                    bestMatch = pIdx to aIdx
                                }
                            }
                        }
                        if (bestMatch != null) {
                            selectedPair = bestMatch
                            onAgentTap(bestMatch.first, bestMatch.second)
                        }
                    }
                }
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val minDim = minOf(size.width, size.height)
            val innerRingR = minDim * 0.21f
            val outerRingR = minDim * 0.41f

            drawCircle(
                color = TradingCardBorder.copy(alpha = 0.5f),
                radius = innerRingR,
                center = center,
                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            )
            drawCircle(
                color = TradingCardBorder.copy(alpha = 0.35f),
                radius = outerRingR,
                center = center,
                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)))
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (isArmed) TradingCyan else TradingRed).copy(alpha = 0.38f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = innerRingR * 0.7f
                ),
                radius = innerRingR * 0.7f,
                center = center
            )
            drawCircle(color = TradingCard, radius = 16.dp.toPx(), center = center)
            drawCircle(
                color = if (isArmed) TradingCyan else TradingRed,
                radius = 16.dp.toPx(),
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            val phaseCount = agentGroups.size.coerceAtLeast(8)
            for (pIdx in 0 until phaseCount) {
                val baseAngle = (-90.0 + pIdx * (360.0 / phaseCount)) * PI / 180.0
                val phaseColor = PhaseColors[pIdx % PhaseColors.size]
                val hub = Offset(
                    center.x + (innerRingR * cos(baseAngle)).toFloat(),
                    center.y + (innerRingR * sin(baseAngle)).toFloat()
                )

                drawLine(
                    color = phaseColor.copy(alpha = 0.45f),
                    start = center,
                    end = hub,
                    strokeWidth = 1.4.dp.toPx()
                )

                val fanSpread = 0.34
                for (aIdx in 0 until 12) {
                    val offsetFactor = (aIdx - 5.5) / 5.5
                    val agentAngle = baseAngle + offsetFactor * fanSpread
                    val radiusJitter = outerRingR + (if (aIdx % 2 == 0) 6.dp.toPx() else -6.dp.toPx())
                    val agentPos = Offset(
                        center.x + (radiusJitter * cos(agentAngle)).toFloat(),
                        center.y + (radiusJitter * sin(agentAngle)).toFloat()
                    )

                    val isSelected = selectedPair == (pIdx to aIdx)
                    drawLine(
                        color = phaseColor.copy(alpha = if (isSelected) 0.9f else 0.25f),
                        start = hub,
                        end = agentPos,
                        strokeWidth = if (isSelected) 1.8.dp.toPx() else 0.9.dp.toPx()
                    )

                    val t = (pulse + (pIdx * 0.12f) + (aIdx * 0.08f)) % 1f
                    val packetPos = Offset(
                        hub.x + (agentPos.x - hub.x) * t,
                        hub.y + (agentPos.y - hub.y) * t
                    )
                    drawCircle(color = phaseColor.copy(alpha = 0.9f), radius = 1.6.dp.toPx(), center = packetPos)

                    if (isSelected) {
                        drawCircle(color = Color.White, radius = 6.dp.toPx(), center = agentPos, style = Stroke(width = 1.5.dp.toPx()))
                    }
                    drawCircle(color = phaseColor, radius = if (isSelected) 4.dp.toPx() else 2.6.dp.toPx(), center = agentPos)
                }

                drawCircle(color = TradingBackground, radius = 10.dp.toPx(), center = hub)
                drawCircle(color = phaseColor, radius = 10.dp.toPx(), center = hub, style = Stroke(width = 2.dp.toPx()))
                drawCircle(color = phaseColor.copy(alpha = 0.85f), radius = 4.dp.toPx(), center = hub)
            }
        }

        val labels = listOf(
            "01 MONITOR" to Alignment.TopCenter,
            "02 DATA" to Alignment.TopEnd,
            "03 RESEARCH" to Alignment.CenterEnd,
            "04 STRATEGY" to Alignment.BottomEnd,
            "05 BACKTEST" to Alignment.BottomCenter,
            "06 VALIDATE" to Alignment.BottomStart,
            "07 RISK" to Alignment.CenterStart,
            "08 PAPER" to Alignment.TopStart
        )
        labels.forEachIndexed { idx, (label, align) ->
            val phaseColor = PhaseColors[idx % PhaseColors.size]
            Box(
                modifier = Modifier
                    .align(align)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(TradingBackground.copy(alpha = 0.85f))
                    .border(1.dp, phaseColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .clickable { onPhaseClick(idx) }
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Text(
                    text = label,
                    color = phaseColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFont
                )
            }
        }

        Text(
            text = "TAP ANY AGENT DOT OR CORE TO INSPECT",
            color = TradingTextMuted,
            fontSize = 8.sp,
            fontFamily = JetBrainsMonoFont,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)
        )
    }
}

@Composable
fun CandlestickChartCanvas(
    candles: List<HistoricalCandle>,
    symbol: String,
    sessionName: String,
    modifier: Modifier = Modifier
) {
    val visible = candles.takeLast(32)
    var selectedIdx by remember(symbol, visible.size) { mutableIntStateOf(-1) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(215.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(TradingBackground)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Fetching live NSE $symbol 15m OHLC candles...",
                    color = TradingTextSecondary,
                    fontSize = 12.sp,
                    fontFamily = JetBrainsMonoFont
                )
            }
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 22.dp, bottom = 16.dp)
                    .pointerInput(visible.size) {
                        detectTapGestures { offset ->
                            val idx = ((offset.x / size.width) * visible.size).toInt()
                                .coerceIn(0, visible.lastIndex)
                            selectedIdx = idx
                        }
                    }
            ) {
                val minLow = visible.minOf { it.low }
                val maxHigh = visible.maxOf { it.high }
                val range = max(0.0001, maxHigh - minLow)

                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(TradingCyan.copy(alpha = 0.14f), TradingCyan.copy(alpha = 0.03f))
                    ),
                    topLeft = Offset(size.width * 0.68f, 0f),
                    size = Size(size.width * 0.32f, size.height)
                )

                for (g in 0..3) {
                    val y = size.height * (g / 3f)
                    drawLine(
                        color = TradingCardBorder.copy(alpha = 0.45f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 0.8.dp.toPx()
                    )
                }

                val stepX = size.width / visible.size
                val bodyW = (stepX * 0.58f).coerceAtLeast(3.dp.toPx())

                visible.forEachIndexed { idx, c ->
                    val xCenter = idx * stepX + stepX / 2f
                    val yHigh = size.height - ((c.high - minLow) / range).toFloat() * size.height
                    val yLow = size.height - ((c.low - minLow) / range).toFloat() * size.height
                    val yOpen = size.height - ((c.open - minLow) / range).toFloat() * size.height
                    val yClose = size.height - ((c.close - minLow) / range).toFloat() * size.height

                    val bullish = c.close >= c.open
                    val candleColor = if (bullish) TradingCyan else TradingTextPrimary.copy(alpha = 0.78f)

                    if (idx == selectedIdx) {
                        drawLine(
                            color = TradingYellow.copy(alpha = 0.85f),
                            start = Offset(xCenter, 0f),
                            end = Offset(xCenter, size.height),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                        )
                    }

                    drawLine(
                        color = if (idx == selectedIdx) TradingYellow else candleColor,
                        start = Offset(xCenter, yHigh),
                        end = Offset(xCenter, yLow),
                        strokeWidth = 1.2.dp.toPx()
                    )
                    val topY = minOf(yOpen, yClose)
                    val bodyH = max(2.dp.toPx(), kotlin.math.abs(yClose - yOpen))
                    drawRoundRect(
                        color = if (idx == selectedIdx) TradingYellow else candleColor,
                        topLeft = Offset(xCenter - bodyW / 2f, topY),
                        size = Size(bodyW, bodyH),
                        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                    )
                }
            }

            val inspectedCandle = if (selectedIdx in visible.indices) visible[selectedIdx] else visible.last()
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopStart),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$symbol · M15 · O:${String.format("%.1f", inspectedCandle.open)} H:${String.format("%.1f", inspectedCandle.high)} L:${String.format("%.1f", inspectedCandle.low)} C:${String.format("%.1f", inspectedCandle.close)}",
                    color = if (selectedIdx >= 0) TradingYellow else TradingTextPrimary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFont
                )
                Text(
                    text = "● NSE",
                    color = TradingGreen,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFont
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomStart),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$sessionName · Tap candle to inspect OHLC",
                    color = TradingCyan,
                    fontSize = 9.sp,
                    fontFamily = JetBrainsMonoFont
                )
                Text(
                    text = "₹${String.format("%.2f", visible.last().close)}",
                    color = TradingTextSecondary,
                    fontSize = 9.sp,
                    fontFamily = JetBrainsMonoFont
                )
            }
        }
    }
}

@Composable
fun ResearchMeshCanvas(
    onMeshNodeTap: (Int, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "mesh_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing)),
        label = "pulse"
    )
    var selectedNode by remember { mutableIntStateOf(-1) }

    val nodes = listOf(
        "seasonality-check" to Offset(0.12f, 0.28f),
        "correlation-map" to Offset(0.38f, 0.16f),
        "regime-detector" to Offset(0.62f, 0.24f),
        "pattern-scanner" to Offset(0.86f, 0.18f),
        "news-reader" to Offset(0.14f, 0.60f),
        "idea-miner" to Offset(0.36f, 0.54f),
        "volatility-profiler" to Offset(0.58f, 0.50f),
        "feature-builder" to Offset(0.82f, 0.48f),
        "paper-digest" to Offset(0.18f, 0.86f),
        "research-log" to Offset(0.42f, 0.84f),
        "bias-checker" to Offset(0.66f, 0.84f),
        "edge-ranker" to Offset(0.88f, 0.78f)
    )
    val edges = listOf(
        0 to 1, 1 to 2, 2 to 3, 0 to 4, 1 to 5, 2 to 6, 3 to 7,
        4 to 5, 5 to 6, 6 to 7, 4 to 8, 5 to 9, 6 to 10, 7 to 11,
        9 to 10, 10 to 11, 5 to 10, 6 to 11
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(175.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(TradingBackground)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(12.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        var best = 30.dp.toPx()
                        var hit = -1
                        nodes.forEachIndexed { idx, (_, rel) ->
                            val pt = Offset(rel.x * size.width, rel.y * size.height)
                            val d = hypot(offset.x - pt.x, offset.y - pt.y)
                            if (d < best) {
                                best = d
                                hit = idx
                            }
                        }
                        if (hit >= 0) {
                            selectedNode = hit
                            onMeshNodeTap(hit, nodes[hit].first)
                        }
                    }
                }
        ) {
            edges.forEachIndexed { eIdx, (a, b) ->
                val pA = Offset(nodes[a].second.x * size.width, nodes[a].second.y * size.height)
                val pB = Offset(nodes[b].second.x * size.width, nodes[b].second.y * size.height)
                drawLine(
                    color = TradingBlue.copy(alpha = 0.35f),
                    start = pA,
                    end = pB,
                    strokeWidth = 1.2.dp.toPx()
                )
                val t = (pulse + eIdx * 0.11f) % 1f
                val dot = Offset(pA.x + (pB.x - pA.x) * t, pA.y + (pB.y - pA.y) * t)
                drawCircle(color = TradingCyan, radius = 2.dp.toPx(), center = dot)
            }
            nodes.forEachIndexed { idx, (_, rel) ->
                val pt = Offset(rel.x * size.width, rel.y * size.height)
                val c = if (idx == selectedNode) TradingYellow else if (idx == 11) TradingGreen else TradingBlue
                drawCircle(color = TradingBackground, radius = 7.dp.toPx(), center = pt)
                drawCircle(color = c, radius = 7.dp.toPx(), center = pt, style = Stroke(width = 1.8.dp.toPx()))
                drawCircle(color = c, radius = 2.5.dp.toPx(), center = pt)
            }
        }
        Text(
            text = "12 RESEARCH AGENTS · TAP NODE TO INSPECT",
            color = TradingPurple,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = JetBrainsMonoFont,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
        )
    }
}
