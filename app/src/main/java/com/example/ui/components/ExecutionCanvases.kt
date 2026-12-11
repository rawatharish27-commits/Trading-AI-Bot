package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PaperOrder
import com.example.data.ServiceHealthTile
import com.example.data.ValidationGate
import com.example.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

@Composable
fun PhaseSlideBanner(
    slideNumber: String,
    agentRange: String,
    title: String,
    accentColor: Color,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TradingSurface)
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = agentRange,
                color = accentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = JetBrainsMonoFont
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(TradingCard)
                    .border(1.dp, TradingCardBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = slideNumber,
                    color = TradingTextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFont
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = title,
            color = TradingTextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = SpaceGroteskFont
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            color = TradingTextSecondary,
            fontSize = 11.sp,
            fontFamily = InterFont
        )
    }
}

@Composable
fun ValidationFunnelCanvas(
    gates: List<ValidationGate>,
    suggested: Int,
    rejected: Int,
    validated: Int,
    onGateTap: (ValidationGate) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "funnel_flow")
    val flow by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing)),
        label = "flow"
    )
    var selectedGateIdx by remember { mutableIntStateOf(-1) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(290.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(TradingBackground)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 28.dp, bottom = 22.dp)
                .pointerInput(gates) {
                    detectTapGestures { offset ->
                        val centerX = size.width / 2f
                        val topHalfW = size.width * 0.24f
                        val bottomHalfW = size.width * 0.08f
                        val count = max(1, gates.size)
                        var bestDist = 30.dp.toPx()
                        var hitIdx = -1
                        gates.forEachIndexed { idx, _ ->
                            val y = (idx + 0.5f) / count * size.height
                            val isLeft = idx % 2 == 0
                            val halfW = topHalfW - (topHalfW - bottomHalfW) * (y / size.height)
                            val gateX = if (isLeft) centerX - halfW - 18.dp.toPx() else centerX + halfW + 18.dp.toPx()
                            val d = hypot(offset.x - gateX, offset.y - y)
                            if (d < bestDist) {
                                bestDist = d
                                hitIdx = idx
                            }
                        }
                        if (hitIdx in gates.indices) {
                            selectedGateIdx = hitIdx
                            onGateTap(gates[hitIdx])
                        }
                    }
                }
        ) {
            val centerX = size.width / 2f
            val topHalfW = size.width * 0.24f
            val bottomHalfW = size.width * 0.08f

            drawLine(
                color = TradingGreen.copy(alpha = 0.22f),
                start = Offset(centerX - topHalfW, 0f),
                end = Offset(centerX - bottomHalfW, size.height),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )
            drawLine(
                color = TradingGreen.copy(alpha = 0.22f),
                start = Offset(centerX + topHalfW, 0f),
                end = Offset(centerX + bottomHalfW, size.height),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )
            drawLine(
                color = TradingCyan.copy(alpha = 0.25f),
                start = Offset(centerX, 0f),
                end = Offset(centerX, size.height),
                strokeWidth = 1.5.dp.toPx()
            )

            val count = max(1, gates.size)
            gates.forEachIndexed { idx, gate ->
                val y = (idx + 0.5f) / count * size.height
                val isLeft = idx % 2 == 0
                val halfW = topHalfW - (topHalfW - bottomHalfW) * (y / size.height)
                val gateX = if (isLeft) centerX - halfW - 18.dp.toPx() else centerX + halfW + 18.dp.toPx()
                val anchorX = if (isLeft) centerX - halfW else centerX + halfW

                val nodeColor = when {
                    idx == selectedGateIdx -> TradingYellow
                    !gate.enabled -> TradingTextMuted
                    !gate.passedLast || gate.rejectionCount > 0 -> TradingRed
                    else -> TradingGreen
                }

                drawLine(
                    color = nodeColor.copy(alpha = 0.55f),
                    start = Offset(anchorX, y),
                    end = Offset(gateX, y),
                    strokeWidth = 1.1.dp.toPx()
                )
                drawCircle(color = TradingBackground, radius = 6.dp.toPx(), center = Offset(gateX, y))
                drawCircle(color = nodeColor, radius = 6.dp.toPx(), center = Offset(gateX, y), style = Stroke(width = 1.8.dp.toPx()))
                drawCircle(color = nodeColor, radius = 2.4.dp.toPx(), center = Offset(gateX, y))
            }

            for (p in 0 until 7) {
                val t = (flow + p * 0.14f) % 1f
                val py = t * size.height
                val jitter = sin((t * 10f + p).toDouble()).toFloat() * (bottomHalfW * 0.5f)
                drawCircle(color = TradingGreen, radius = 2.6.dp.toPx(), center = Offset(centerX + jitter, py))
            }

            for (r in 0 until 6) {
                val t = (flow + r * 0.17f + 0.08f) % 1f
                val gateIdx = (r * 2) % max(1, count)
                val deflectY = (gateIdx + 0.5f) / count * size.height
                val py = minOf(t * size.height, deflectY)
                val isLeft = gateIdx % 2 == 0
                val deflectProgress = ((t * size.height - deflectY) / (size.height * 0.18f)).coerceIn(0f, 1f)
                val px = if (deflectProgress <= 0f) centerX else centerX + (if (isLeft) -1f else 1f) * deflectProgress * (size.width * 0.32f)
                val alpha = (1f - deflectProgress * 0.85f).coerceIn(0.15f, 1f)
                drawCircle(color = TradingRed.copy(alpha = alpha), radius = 2.5.dp.toPx(), center = Offset(px, py))
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .clip(RoundedCornerShape(8.dp))
                .background(TradingCard)
                .border(1.dp, TradingCyan.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp)
        ) {
            Text(
                text = "NSE SIGNALS IN: $suggested · TAP GATE NODE",
                color = TradingCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = JetBrainsMonoFont
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("REJECTED: $rejected", color = TradingRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
            Text("PASSED 12 GATES: $validated", color = TradingGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }
    }
}

@Composable
fun HardLimitsRingCanvas(
    isArmed: Boolean,
    stoppedCount: Int,
    passedCount: Int,
    onToggleKillSwitch: () -> Unit,
    onLimitNodeTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ring_guard")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "pulse"
    )
    var selectedRingNode by remember { mutableIntStateOf(-1) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(TradingBackground)
            .border(1.dp, if (isArmed) TradingRed.copy(alpha = 0.45f) else TradingRed, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val minDim = minOf(size.width, size.height)
                        val outerRing = minDim * 0.42f
                        var bestDist = 28.dp.toPx()
                        var hit = -1
                        for (i in 0 until 12) {
                            val angle = (-90.0 + i * 30.0) * PI / 180.0
                            val pt = Offset(
                                center.x + (outerRing * cos(angle)).toFloat(),
                                center.y + (outerRing * sin(angle)).toFloat()
                            )
                            val d = hypot(offset.x - pt.x, offset.y - pt.y)
                            if (d < bestDist) {
                                bestDist = d
                                hit = i
                            }
                        }
                        if (hit >= 0) {
                            selectedRingNode = hit
                            onLimitNodeTap(hit)
                        }
                    }
                }
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val minDim = minOf(size.width, size.height)
            val outerRing = minDim * 0.42f
            val innerRing = minDim * 0.25f

            drawCircle(
                color = if (isArmed) TradingYellow.copy(alpha = 0.35f) else TradingRed.copy(alpha = 0.7f),
                radius = outerRing,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = (if (isArmed) TradingGreen else TradingRed).copy(alpha = 0.25f),
                radius = innerRing,
                center = center,
                style = Stroke(width = 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)))
            )

            for (i in 0 until 12) {
                val angle = (-90.0 + i * 30.0) * PI / 180.0
                val pt = Offset(
                    center.x + (outerRing * cos(angle)).toFloat(),
                    center.y + (outerRing * sin(angle)).toFloat()
                )
                val nodeColor = when {
                    i == selectedRingNode -> TradingCyan
                    !isArmed && i == 7 -> TradingRed
                    i % 3 == 0 -> TradingYellow
                    else -> TradingRed
                }
                drawCircle(color = TradingBackground, radius = 6.dp.toPx(), center = pt)
                drawCircle(color = nodeColor, radius = 6.dp.toPx(), center = pt, style = Stroke(width = 1.8.dp.toPx()))
                drawCircle(color = nodeColor, radius = 2.4.dp.toPx(), center = pt)

                val pAngle = angle + 0.12
                val startR = minDim * 0.50f
                val t = (pulse + i * 0.08f) % 1f
                val blocked = !isArmed || i % 4 == 2
                val targetR = if (blocked) outerRing + 5.dp.toPx() else innerRing + 4.dp.toPx()
                val curR = startR - (startR - targetR) * t
                val pPos = Offset(
                    center.x + (curR * cos(pAngle)).toFloat(),
                    center.y + (curR * sin(pAngle)).toFloat()
                )
                drawCircle(color = if (blocked) TradingRed else TradingGreen, radius = 2.2.dp.toPx(), center = pPos)
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(92.dp)
                .clip(CircleShape)
                .background(if (isArmed) TradingGreenDim else TradingRedDim)
                .border(2.dp, if (isArmed) TradingGreen else TradingRed, CircleShape)
                .clickable(onClick = onToggleKillSwitch)
                .testTag("kill_switch_ring_button"),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = "Kill Switch",
                    tint = if (isArmed) TradingGreen else TradingRed,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isArmed) "ARMED" else "HALTED",
                    color = if (isArmed) TradingGreen else TradingRed,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFont
                )
                Text("KILL SWITCH", color = TradingTextSecondary, fontSize = 7.sp, fontFamily = JetBrainsMonoFont)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("STOPPED: $stoppedCount", color = TradingRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
            Text("TAP RING NODE", color = TradingTextMuted, fontSize = 8.sp, fontFamily = JetBrainsMonoFont)
            Text("PASSED: $passedCount", color = TradingGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }
    }
}

@Composable
fun PaperExecutionLaneCanvas(
    orders: List<PaperOrder>,
    goLiveApproved: Boolean,
    onToggleGoLive: () -> Unit,
    onStageTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "paper_lane")
    val progress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "progress"
    )
    var selectedStage by remember { mutableIntStateOf(-1) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(245.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(TradingBackground)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 22.dp, horizontal = 8.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val y1 = size.height * 0.16f
                        val y2 = size.height * 0.50f
                        val y3 = size.height * 0.84f
                        val stagePoints = listOf(
                            Offset(size.width * 0.16f, y1),
                            Offset(size.width * 0.48f, y1),
                            Offset(size.width * 0.80f, y1),
                            Offset(size.width * 0.68f, y2),
                            Offset(size.width * 0.26f, y2),
                            Offset(size.width * 0.24f, y3)
                        )
                        var bestDist = 34.dp.toPx()
                        var hit = -1
                        stagePoints.forEachIndexed { idx, pt ->
                            val d = hypot(offset.x - pt.x, offset.y - pt.y)
                            if (d < bestDist) {
                                bestDist = d
                                hit = idx
                            }
                        }
                        if (hit >= 0) {
                            selectedStage = hit
                            onStageTap(hit)
                        }
                    }
                }
        ) {
            val y1 = size.height * 0.16f
            val y2 = size.height * 0.50f
            val y3 = size.height * 0.84f
            val leftX = size.width * 0.10f
            val rightX = size.width * 0.88f

            val lanePath = Path().apply {
                moveTo(leftX, y1)
                lineTo(rightX, y1)
                cubicTo(size.width * 0.99f, y1, size.width * 0.99f, y2, rightX, y2)
                lineTo(leftX, y2)
                cubicTo(size.width * 0.01f, y2, size.width * 0.01f, y3, leftX, y3)
                lineTo(size.width * 0.72f, y3)
            }

            drawPath(
                path = lanePath,
                color = TradingCardBorder,
                style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = lanePath,
                color = TradingOrange.copy(alpha = 0.45f),
                style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            )

            val stagePoints = listOf(
                Offset(size.width * 0.16f, y1),
                Offset(size.width * 0.48f, y1),
                Offset(size.width * 0.80f, y1),
                Offset(size.width * 0.68f, y2),
                Offset(size.width * 0.26f, y2),
                Offset(size.width * 0.24f, y3)
            )
            stagePoints.forEachIndexed { idx, pt ->
                val c = if (idx == selectedStage) TradingYellow else if (idx >= 4) TradingGreen else TradingOrange
                drawCircle(color = TradingBackground, radius = 9.dp.toPx(), center = pt)
                drawCircle(color = c, radius = 9.dp.toPx(), center = pt, style = Stroke(width = 2.dp.toPx()))
                drawCircle(color = c, radius = 3.5.dp.toPx(), center = pt)
            }

            val packetCount = max(2, orders.take(4).size)
            for (k in 0 until packetCount) {
                val t = (progress + k * (1f / packetCount)) % 1f
                val px: Float
                val py: Float
                val pColor: Color
                when {
                    t < 0.35f -> {
                        val lt = t / 0.35f
                        px = leftX + (rightX - leftX) * lt
                        py = y1
                        pColor = TradingOrange
                    }
                    t < 0.70f -> {
                        val lt = (t - 0.35f) / 0.35f
                        px = rightX - (rightX - leftX) * lt
                        py = y2
                        pColor = TradingCyan
                    }
                    else -> {
                        val lt = (t - 0.70f) / 0.30f
                        px = leftX + (size.width * 0.66f - leftX) * lt
                        py = y3
                        pColor = TradingGreen
                    }
                }
                drawRoundRect(
                    color = pColor,
                    topLeft = Offset(px - 10.dp.toPx(), py - 4.dp.toPx()),
                    size = Size(20.dp.toPx(), 8.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("01 BUILD", color = TradingOrange, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
            Text("02 ROUTE", color = TradingOrange, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
            Text("03 ANGEL / DEMO", color = TradingCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFont)
        }

        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "04 FILL → 05 RECONCILE → 06 JOURNAL",
                color = TradingGreen,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = JetBrainsMonoFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (goLiveApproved) TradingGreenDim else TradingYellowDim)
                    .border(1.dp, if (goLiveApproved) TradingGreen else TradingYellow, RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleGoLive)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("go_live_canvas_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (goLiveApproved) Icons.Default.LockOpen else Icons.Default.Lock,
                    contentDescription = "Go Live Status",
                    tint = if (goLiveApproved) TradingGreen else TradingYellow,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (goLiveApproved) "LIVE: YES" else "GO LIVE?",
                    color = if (goLiveApproved) TradingGreen else TradingYellow,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFont
                )
            }
        }
    }
}

@Composable
fun WatchdogRadarCanvas(
    healthTiles: List<ServiceHealthTile>,
    onSensorTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "radar_sweep")
    val angle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing)),
        label = "angle"
    )
    var selectedSensor by remember { mutableIntStateOf(-1) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(TradingBackground)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(healthTiles) {
                    detectTapGestures { offset ->
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxR = minOf(size.width, size.height) * 0.44f
                        val count = max(12, healthTiles.size)
                        var bestDist = 30.dp.toPx()
                        var hit = -1
                        for (i in 0 until count) {
                            val rad = (-90.0 + i * (360.0 / count)) * PI / 180.0
                            val pt = Offset(
                                center.x + (maxR * cos(rad)).toFloat(),
                                center.y + (maxR * sin(rad)).toFloat()
                            )
                            val d = hypot(offset.x - pt.x, offset.y - pt.y)
                            if (d < bestDist) {
                                bestDist = d
                                hit = i
                            }
                        }
                        if (hit >= 0) {
                            selectedSensor = hit
                            onSensorTap(hit)
                        }
                    }
                }
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = minOf(size.width, size.height) * 0.44f

            listOf(0.35f, 0.68f, 1.0f).forEach { factor ->
                drawCircle(
                    color = TradingCardBorder.copy(alpha = 0.55f),
                    radius = maxR * factor,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            drawLine(TradingCardBorder.copy(alpha = 0.4f), Offset(center.x - maxR, center.y), Offset(center.x + maxR, center.y))
            drawLine(TradingCardBorder.copy(alpha = 0.4f), Offset(center.x, center.y - maxR), Offset(center.x, center.y + maxR))

            rotate(degrees = angle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.75f to Color.Transparent,
                        0.98f to TradingGreen.copy(alpha = 0.28f),
                        1.0f to TradingCyan.copy(alpha = 0.55f),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = true,
                    topLeft = Offset(center.x - maxR, center.y - maxR),
                    size = Size(maxR * 2, maxR * 2)
                )
                drawLine(color = TradingGreen, start = center, end = Offset(center.x + maxR, center.y), strokeWidth = 1.6.dp.toPx())
            }

            val count = max(12, healthTiles.size)
            for (i in 0 until count) {
                val rad = (-90.0 + i * (360.0 / count)) * PI / 180.0
                val pt = Offset(
                    center.x + (maxR * cos(rad)).toFloat(),
                    center.y + (maxR * sin(rad)).toFloat()
                )
                val healthy = healthTiles.getOrNull(i)?.healthy ?: true
                val dotColor = if (i == selectedSensor) TradingYellow else if (healthy) TradingGreen else TradingRed
                drawCircle(color = TradingBackground, radius = 5.dp.toPx(), center = pt)
                drawCircle(color = dotColor, radius = 5.dp.toPx(), center = pt, style = Stroke(width = 1.6.dp.toPx()))
                drawCircle(color = dotColor, radius = 2.2.dp.toPx(), center = pt)
            }

            for (j in 0 until 24) {
                val rad = (j * 15.0) * PI / 180.0
                val r = maxR * (if (j % 2 == 0) 0.52f else 0.72f)
                val pt = Offset(center.x + (r * cos(rad)).toFloat(), center.y + (r * sin(rad)).toFloat())
                drawCircle(color = TradingCyan.copy(alpha = 0.7f), radius = 1.8.dp.toPx(), center = pt)
            }
        }

        val healthyCount = healthTiles.count { it.healthy }
        Text(
            text = "WATCHDOG RADAR · $healthyCount/${healthTiles.size} ONLINE · TAP SENSOR",
            color = if (healthyCount == healthTiles.size) TradingGreen else TradingYellow,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = JetBrainsMonoFont,
            modifier = Modifier.align(Alignment.TopStart)
        )
    }
}

@Composable
fun DriftCheckChartCanvas(
    expectedSeries: List<Float>,
    paperSeries: List<Float>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TradingSurface)
            .border(1.dp, TradingCardBorder, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DRIFT CHECK (OOS EXPECTED vs PAPER)",
                color = TradingTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = JetBrainsMonoFont
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("● Expected", color = TradingCyan, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
                Text("● Paper", color = TradingGreen, fontSize = 10.sp, fontFamily = JetBrainsMonoFont)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (expectedSeries.size < 2 || paperSeries.size < 2) {
            Box(
                modifier = Modifier.fillMaxWidth().height(90.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Sampling live NSE cycle drift telemetry...", color = TradingTextSecondary, fontSize = 11.sp, fontFamily = JetBrainsMonoFont)
            }
        } else {
            Canvas(modifier = Modifier.fillMaxWidth().height(90.dp)) {
                val all = expectedSeries + paperSeries
                val minV = (all.minOrNull() ?: 0f) - 2f
                val maxV = (all.maxOrNull() ?: 100f) + 2f
                val span = max(1f, maxV - minV)

                val expPath = Path()
                val papPath = Path()
                expectedSeries.forEachIndexed { idx, v ->
                    val x = idx.toFloat() / max(1, expectedSeries.size - 1) * size.width
                    val y = size.height - ((v - minV) / span) * size.height
                    if (idx == 0) expPath.moveTo(x, y) else expPath.lineTo(x, y)
                }
                paperSeries.forEachIndexed { idx, v ->
                    val x = idx.toFloat() / max(1, paperSeries.size - 1) * size.width
                    val y = size.height - ((v - minV) / span) * size.height
                    if (idx == 0) papPath.moveTo(x, y) else papPath.lineTo(x, y)
                }

                drawPath(expPath, color = TradingCyan, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                drawPath(papPath, color = TradingGreen, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}
