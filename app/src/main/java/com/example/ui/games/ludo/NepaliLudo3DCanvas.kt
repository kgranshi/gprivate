package com.example.ui.games.ludo

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

data class LudoHopAnimationState(
    val seatIdx: Int,
    val tokenIdx: Int,
    val row: Float,
    val col: Float,
    val hopFraction: Float, // 0f..1f within current step
)

private data class RenderedToken(
    val seatIdx: Int,
    val tokenIdx: Int,
    val row: Float,
    val col: Float,
    val elevation: Float,
    val isLegal: Boolean,
)

@Composable
fun NepaliLudo3DBoard(
    state: NepaliLudoState,
    legalTokenIndices: Set<Int>,
    cameraPreset: LudoCameraPreset,
    hopAnim: LudoHopAnimationState?,
    cutBurstProgress: Float,
    canLocalTapToken: Boolean,
    onTokenTapped: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tiltDeg by animateFloatAsState(
        targetValue = cameraPreset.tiltDegrees,
        animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.78f),
        label = "board_tilt",
    )
    val yawDeg by animateFloatAsState(
        targetValue = cameraPreset.yawDegrees,
        animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.78f),
        label = "board_yaw",
    )

    val pulseTransition = rememberInfiniteTransition(label = "ludo_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val boardSize = minOf(maxWidth, maxHeight) * (if (tiltDeg > 0f) 0.94f else 0.97f)
        Canvas(
            modifier = Modifier
                .size(boardSize)
                .aspectRatio(1f)
                .graphicsLayer {
                    cameraDistance = 20f * density
                    rotationX = tiltDeg
                    rotationZ = yawDeg
                    scaleX = if (tiltDeg > 20f) 0.96f else 1f
                    scaleY = if (tiltDeg > 20f) 0.96f else 1f
                }
                .pointerInput(state, legalTokenIndices, canLocalTapToken) {
                    detectTapGestures { offset ->
                        if (!canLocalTapToken || legalTokenIndices.isEmpty() || !state.rolled) return@detectTapGestures
                        val pad = size.width * 0.048f
                        val gridPx = size.width - pad * 2f
                        val cell = gridPx / 15f
                        val activeSeat = state.seats.getOrNull(state.turnSeat) ?: return@detectTapGestures

                        var bestToken = -1
                        var bestDist = cell * 1.35f
                        for (idx in legalTokenIndices) {
                            val (r, c) = NepaliLudoBoard.tokenCellCenter(
                                activeSeat.seatIdx,
                                idx,
                                activeSeat.tokens[idx],
                            )
                            val cx = pad + c * cell
                            val cy = pad + r * cell
                            val d = hypot(offset.x - cx, offset.y - cy)
                            if (d < bestDist) {
                                bestDist = d
                                bestToken = idx
                            }
                        }
                        if (bestToken != -1) {
                            onTokenTapped(bestToken)
                        }
                    }
                },
        ) {
            val w = size.width
            val framePad = w * 0.048f
            val boardSpan = w - framePad * 2f
            val cell = boardSpan / 15f
            val depthHeight = if (tiltDeg > 2f) w * 0.045f else w * 0.018f

            drawWoodenChassis(w = w, framePad = framePad, depthHeight = depthHeight)
            drawPlayableGrid(framePad = framePad, cell = cell, state = state, pulse = pulse)
            drawCenterHomeTemple(framePad = framePad, cell = cell, pulse = pulse)
            drawAllYards(framePad = framePad, cell = cell, state = state, pulse = pulse)

            // Collect & depth-sort all active tokens (back-to-front by Y row!)
            val rendered = mutableListOf<RenderedToken>()
            state.seats.filter { it.active }.forEach { seat ->
                for (i in 0 until 4) {
                    val animatingThis = hopAnim != null &&
                        hopAnim.seatIdx == seat.seatIdx &&
                        hopAnim.tokenIdx == i
                    val (r, c) = if (animatingThis && hopAnim != null) {
                        hopAnim.row to hopAnim.col
                    } else {
                        NepaliLudoBoard.tokenCellCenter(seat.seatIdx, i, seat.tokens[i])
                    }
                    val lift = if (animatingThis && hopAnim != null) {
                        sin(hopAnim.hopFraction * PI).toFloat() * cell * 0.85f
                    } else 0f
                    val isLegal = canLocalTapToken &&
                        seat.seatIdx == state.turnSeat &&
                        i in legalTokenIndices &&
                        hopAnim == null

                    rendered.add(
                        RenderedToken(
                            seatIdx = seat.seatIdx,
                            tokenIdx = i,
                            row = r,
                            col = c,
                            elevation = lift,
                            isLegal = isLegal,
                        )
                    )
                }
            }

            // Group tokens sharing same approximate square
            val grouped = rendered.groupBy { "${(it.row * 4).toInt()}_${(it.col * 4).toInt()}" }
            val ordered = grouped.values
                .sortedBy { group -> group.first().row }

            ordered.forEach { group ->
                group.forEachIndexed { idxInGroup, tok ->
                    val (dx, dy) = if (group.size == 1) {
                        0f to 0f
                    } else {
                        val angle = (idxInGroup.toFloat() / group.size) * (2f * PI.toFloat()) + 0.4f
                        cos(angle) * cell * 0.17f to sin(angle) * cell * 0.17f
                    }
                    val scale = if (group.size > 1) 0.78f else 1f
                    val px = framePad + tok.col * cell + dx
                    val py = framePad + tok.row * cell + dy
                    draw3DGoti(
                        center = Offset(px, py),
                        cell = cell * scale,
                        house = LudoHouseColor.forSeat(tok.seatIdx),
                        elevation = tok.elevation,
                        isLegal = tok.isLegal,
                        pulse = pulse,
                        stackCount = if (group.size > 1 && idxInGroup == 0) group.size else 0,
                    )
                }
            }

            if (cutBurstProgress in 0.01f..0.99f && state.lastCutRow >= 0f && state.lastCutCol >= 0f) {
                val burstCenter = Offset(
                    framePad + state.lastCutCol * cell,
                    framePad + state.lastCutRow * cell,
                )
                drawCaptureSparks(burstCenter, cell, cutBurstProgress)
            }
        }
    }
}

private fun DrawScope.drawWoodenChassis(w: Float, framePad: Float, depthHeight: Float) {
    val radius = CornerRadius(w * 0.055f, w * 0.055f)

    // Table ambient shadow
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.48f),
        topLeft = Offset(w * 0.015f, depthHeight * 1.45f),
        size = Size(w * 0.99f, w * 0.99f),
        cornerRadius = radius,
    )

    // Extruded 3D bottom slab (walnut wood depth wall)
    drawRoundRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF3E1F0D), Color(0xFF231006))
        ),
        topLeft = Offset(0f, depthHeight),
        size = Size(w, w),
        cornerRadius = radius,
    )

    // Main carved wooden bezel
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF7B4423), Color(0xFF532A12), Color(0xFF3E1E0B)),
            start = Offset.Zero,
            end = Offset(w, w),
        ),
        topLeft = Offset.Zero,
        size = Size(w, w),
        cornerRadius = radius,
    )

    // Traditional Nepali Dhaka geometric diamond trim on wooden rim
    val dhakaInset = framePad * 0.34f
    val diamondSpan = w * 0.028f
    val count = ((w - framePad * 2f) / diamondSpan).toInt().coerceAtLeast(8)
    val step = (w - framePad * 2f) / count
    for (i in 0 until count) {
        val pos = framePad + (i + 0.5f) * step
        val color = if (i % 2 == 0) Color(0xFFDC2626) else Color(0xFFFBBF24)
        // Top & bottom rim diamonds
        drawDiamond(Offset(pos, dhakaInset), diamondSpan * 0.36f, color.copy(alpha = 0.85f))
        drawDiamond(Offset(pos, w - dhakaInset), diamondSpan * 0.36f, color.copy(alpha = 0.85f))
        // Left & right rim diamonds
        drawDiamond(Offset(dhakaInset, pos), diamondSpan * 0.36f, color.copy(alpha = 0.85f))
        drawDiamond(Offset(w - dhakaInset, pos), diamondSpan * 0.36f, color.copy(alpha = 0.85f))
    }

    // 4 Golden Brass Corner Rivets
    val rivetOff = framePad * 0.52f
    listOf(
        Offset(rivetOff, rivetOff),
        Offset(w - rivetOff, rivetOff),
        Offset(rivetOff, w - rivetOff),
        Offset(w - rivetOff, w - rivetOff),
    ).forEach { pt ->
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFEF08A), Color(0xFFD97706), Color(0xFF78350F)),
                center = pt - Offset(2f, 2f),
                radius = framePad * 0.32f,
            ),
            radius = framePad * 0.22f,
            center = pt,
        )
    }

    // Recessed ivory inner board surface
    drawRoundRect(
        color = Color(0xFFF3ECE0),
        topLeft = Offset(framePad - 2f, framePad - 2f),
        size = Size(w - framePad * 2f + 4f, w - framePad * 2f + 4f),
        cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
    )
}

private fun DrawScope.drawDiamond(center: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - r)
        lineTo(center.x + r, center.y)
        lineTo(center.x, center.y + r)
        lineTo(center.x - r, center.y)
        close()
    }
    drawPath(path, color = color)
}

private fun DrawScope.drawPlayableGrid(
    framePad: Float,
    cell: Float,
    state: NepaliLudoState,
    pulse: Float,
) {
    // Draw outer 52 cells with subtle 3D bevel
    NepaliLudoBoard.OUTER.forEachIndexed { idx, (r, c) ->
        val houseStart = LudoHouseColor.entries.firstOrNull { it.startOuterIdx == idx }
        val isSafe = idx in NepaliLudoBoard.SAFE_OUTER_INDICES
        val bg = when {
            houseStart != null -> houseStart.primary.copy(alpha = 0.88f)
            isSafe -> Color(0xFFCCFBF1)
            else -> Color(0xFFFDFBF7)
        }
        draw3DCell(framePad, cell, r, c, bg)
        if (isSafe) {
            drawNepaliStar(
                center = Offset(framePad + (c + 0.5f) * cell, framePad + (r + 0.5f) * cell),
                radius = cell * 0.33f,
                color = if (houseStart != null) Color.White.copy(alpha = 0.92f) else Color(0xFF0F766E),
            )
        }
    }

    // Draw 4 Home Stretches
    LudoHouseColor.entries.forEach { house ->
        val seat = state.seats[house.seatIdx]
        val isLockedByNepaliPro = state.ruleMode == LudoRuleMode.NEPALI_PRO && seat.active && seat.cuts < 1
        NepaliLudoBoard.HOME_STRETCHES[house.seatIdx].take(5).forEachIndexed { idx, (r, c) ->
            val tint = if (isLockedByNepaliPro) house.primary.copy(alpha = 0.35f) else house.primary.copy(alpha = 0.85f)
            draw3DCell(framePad, cell, r, c, tint)
            if (idx == 0) {
                // Entry arrow toward center
                val center = Offset(framePad + (c + 0.5f) * cell, framePad + (r + 0.5f) * cell)
                val angle = when (house) {
                    LudoHouseColor.RED -> -90f
                    LudoHouseColor.GREEN -> 0f
                    LudoHouseColor.YELLOW -> 90f
                    LudoHouseColor.BLUE -> 180f
                }
                val rad = angle * PI.toFloat() / 180f
                val tip = center + Offset(cos(rad) * cell * 0.24f, sin(rad) * cell * 0.24f)
                val left = center + Offset(cos(rad + 2.3f) * cell * 0.22f, sin(rad + 2.3f) * cell * 0.22f)
                val right = center + Offset(cos(rad - 2.3f) * cell * 0.22f, sin(rad - 2.3f) * cell * 0.22f)
                val arrow = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(left.x, left.y)
                    lineTo(right.x, right.y)
                    close()
                }
                drawPath(arrow, color = Color.White.copy(alpha = if (isLockedByNepaliPro) 0.45f else 0.9f))
            }
        }
    }

    // Active turn highlight along entry cell
    val activeHouse = LudoHouseColor.forSeat(state.turnSeat)
    val (sr, sc) = NepaliLudoBoard.OUTER[activeHouse.startOuterIdx]
    drawRect(
        color = Color.White.copy(alpha = 0.3f + 0.35f * pulse),
        topLeft = Offset(framePad + sc * cell + 1f, framePad + sr * cell + 1f),
        size = Size(cell - 2f, cell - 2f),
        style = Stroke(width = 2.4f),
    )
}

private fun DrawScope.draw3DCell(
    framePad: Float,
    cell: Float,
    row: Int,
    col: Int,
    fillColor: Color,
) {
    val left = framePad + col * cell
    val top = framePad + row * cell
    drawRect(
        color = fillColor,
        topLeft = Offset(left + 0.8f, top + 0.8f),
        size = Size(cell - 1.6f, cell - 1.6f),
    )
    // Specular top-left inner highlight + bottom-right bevel shadow
    drawLine(
        color = Color.White.copy(alpha = 0.55f),
        start = Offset(left + 1.5f, top + 1.5f),
        end = Offset(left + cell - 2f, top + 1.5f),
        strokeWidth = 1.4f,
    )
    drawRect(
        color = Color(0xFFC2B29B),
        topLeft = Offset(left, top),
        size = Size(cell, cell),
        style = Stroke(width = 1.0f),
    )
}

private fun DrawScope.drawCenterHomeTemple(framePad: Float, cell: Float, pulse: Float) {
    val left = framePad + 6f * cell
    val top = framePad + 6f * cell
    val span = 3f * cell
    val center = Offset(left + span / 2f, top + span / 2f)

    // 4 colored prism triangles: Bottom=Red, Left=Green, Top=Yellow, Right=Blue
    val triangles = listOf(
        LudoHouseColor.RED to listOf(Offset(left, top + span), Offset(left + span, top + span), center),
        LudoHouseColor.GREEN to listOf(Offset(left, top), Offset(left, top + span), center),
        LudoHouseColor.YELLOW to listOf(Offset(left, top), Offset(left + span, top), center),
        LudoHouseColor.BLUE to listOf(Offset(left + span, top), Offset(left + span, top + span), center),
    )
    triangles.forEach { (house, pts) ->
        val path = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            lineTo(pts[1].x, pts[1].y)
            lineTo(pts[2].x, pts[2].y)
            close()
        }
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                listOf(house.primary, house.darkShadow),
                start = pts[0],
                end = center,
            ),
        )
        drawPath(path, color = Color(0xFF1F2937).copy(alpha = 0.5f), style = Stroke(width = 1.4f))
    }

    // Center Golden Crest Medallion
    val crestRadius = cell * 0.56f
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFFFEF08A), Color(0xFFF59E0B), Color(0xFF92400E)),
            center = center - Offset(crestRadius * 0.25f, crestRadius * 0.25f),
            radius = crestRadius * 1.4f,
        ),
        radius = crestRadius,
        center = center,
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.45f + 0.35f * pulse),
        radius = crestRadius,
        center = center,
        style = Stroke(width = 2.2f),
    )
    drawNepaliStar(center = center, radius = crestRadius * 0.62f, color = Color(0xFF451A03))
}

private fun DrawScope.drawAllYards(
    framePad: Float,
    cell: Float,
    state: NepaliLudoState,
    pulse: Float,
) {
    val yardTopLefts = listOf(
        0 to (9f to 0f),  // Red Bottom-Left
        1 to (0f to 0f),  // Green Top-Left
        2 to (0f to 9f),  // Yellow Top-Right
        3 to (9f to 9f),  // Blue Bottom-Right
    )
    yardTopLefts.forEach { (seatIdx, pos) ->
        val house = LudoHouseColor.forSeat(seatIdx)
        val seat = state.seats[seatIdx]
        val isTurn = seat.active && state.turnSeat == seatIdx
        val left = framePad + pos.second * cell
        val top = framePad + pos.first * cell
        val span = 6f * cell

        // Colored house tray
        drawRect(
            brush = Brush.linearGradient(
                listOf(
                    house.primary.copy(alpha = if (seat.active) 0.95f else 0.38f),
                    house.darkShadow.copy(alpha = if (seat.active) 0.98f else 0.42f),
                ),
                start = Offset(left, top),
                end = Offset(left + span, top + span),
            ),
            topLeft = Offset(left, top),
            size = Size(span, span),
        )

        if (isTurn) {
            drawRect(
                color = Color(0xFFFEF08A).copy(alpha = 0.45f + 0.45f * pulse),
                topLeft = Offset(left + 2f, top + 2f),
                size = Size(span - 4f, span - 4f),
                style = Stroke(width = 3.2f),
            )
        }

        // Recessed cream inner yard platform
        val pad = cell * 0.85f
        val innerSize = span - pad * 2f
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.25f),
            topLeft = Offset(left + pad + 2f, top + pad + 3f),
            size = Size(innerSize, innerSize),
            cornerRadius = CornerRadius(cell * 0.55f, cell * 0.55f),
        )
        drawRoundRect(
            color = Color(0xFFFAF6EE),
            topLeft = Offset(left + pad, top + pad),
            size = Size(innerSize, innerSize),
            cornerRadius = CornerRadius(cell * 0.55f, cell * 0.55f),
        )

        // 4 Circular 3D Base Pads
        NepaliLudoBoard.YARDS[seatIdx].forEach { (yr, yc) ->
            val pt = Offset(framePad + yc * cell, framePad + yr * cell)
            drawCircle(
                color = house.primary.copy(alpha = 0.22f),
                radius = cell * 0.52f,
                center = pt,
            )
            drawCircle(
                color = house.primary.copy(alpha = if (seat.active) 0.9f else 0.35f),
                radius = cell * 0.48f,
                center = pt,
                style = Stroke(width = 2.2f),
            )
        }
    }
}

private fun DrawScope.draw3DGoti(
    center: Offset,
    cell: Float,
    house: LudoHouseColor,
    elevation: Float,
    isLegal: Boolean,
    pulse: Float,
    stackCount: Int,
) {
    val baseRadius = cell * 0.37f
    val airScale = (1f - (elevation / (cell * 2.2f))).coerceIn(0.65f, 1f)
    val liftedCenter = Offset(center.x, center.y - elevation - cell * 0.08f)

    // 1. Ambient shadow on ground
    drawOval(
        color = Color.Black.copy(alpha = 0.36f * airScale),
        topLeft = Offset(center.x - baseRadius * 0.95f * airScale, center.y - baseRadius * 0.35f * airScale + cell * 0.1f),
        size = Size(baseRadius * 1.9f * airScale, baseRadius * 0.9f * airScale),
    )

    // 2. Pulsing legal selection ring on board surface
    if (isLegal) {
        drawCircle(
            color = Color(0xFFFEF08A).copy(alpha = 0.55f + 0.45f * pulse),
            radius = baseRadius * (1.28f + 0.16f * pulse),
            center = center,
            style = Stroke(width = cell * 0.12f),
        )
    }

    // 3. Lower 3D Pedestal Rim
    drawCircle(
        color = house.darkShadow,
        radius = baseRadius,
        center = Offset(liftedCenter.x, liftedCenter.y + cell * 0.12f),
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.65f),
        radius = baseRadius * 0.95f,
        center = Offset(liftedCenter.x, liftedCenter.y + cell * 0.08f),
        style = Stroke(width = 1.6f),
    )

    // 4. Sculpted Conical Jewel Body
    val domeCenter = Offset(liftedCenter.x, liftedCenter.y - cell * 0.08f)
    val domeRadius = baseRadius * 0.86f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(house.highlight, house.primary, house.darkShadow),
            center = domeCenter - Offset(domeRadius * 0.32f, domeRadius * 0.35f),
            radius = domeRadius * 1.35f,
        ),
        radius = domeRadius,
        center = domeCenter,
    )
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.55f),
        radius = domeRadius,
        center = domeCenter,
        style = Stroke(width = 1.4f),
    )

    // 5. Inner crown cap + specular gleam
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.92f), house.highlight.copy(alpha = 0.85f)),
            center = domeCenter - Offset(domeRadius * 0.15f, domeRadius * 0.15f),
            radius = domeRadius * 0.55f,
        ),
        radius = domeRadius * 0.38f,
        center = domeCenter - Offset(0f, domeRadius * 0.06f),
    )

    if (stackCount > 1) {
        drawCircle(
            color = Color(0xFF111827),
            radius = baseRadius * 0.42f,
            center = Offset(liftedCenter.x + baseRadius * 0.68f, liftedCenter.y - baseRadius * 0.65f),
        )
        drawCircle(
            color = Color(0xFFFBBF24),
            radius = baseRadius * 0.42f,
            center = Offset(liftedCenter.x + baseRadius * 0.68f, liftedCenter.y - baseRadius * 0.65f),
            style = Stroke(width = 1.5f),
        )
    }
}

private fun DrawScope.drawNepaliStar(center: Offset, radius: Float, color: Color) {
    val points = 8
    val path = Path()
    for (i in 0 until points * 2) {
        val r = if (i % 2 == 0) radius else radius * 0.44f
        val angle = (i * PI / points).toFloat() - (PI / 2f).toFloat()
        val x = center.x + cos(angle) * r
        val y = center.y + sin(angle) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color = color)
}

private fun DrawScope.drawCaptureSparks(center: Offset, cell: Float, progress: Float) {
    val rays = 12
    val maxDist = cell * 1.9f * progress
    val alpha = (1f - progress).coerceIn(0f, 1f)
    for (i in 0 until rays) {
        val angle = (i.toFloat() / rays) * 2f * PI.toFloat()
        val p1 = center + Offset(cos(angle) * maxDist * 0.45f, sin(angle) * maxDist * 0.45f)
        val p2 = center + Offset(cos(angle) * maxDist, sin(angle) * maxDist)
        val sparkColor = if (i % 2 == 0) Color(0xFFFBBF24) else Color(0xFFEF4444)
        drawLine(
            color = sparkColor.copy(alpha = alpha),
            start = p1,
            end = p2,
            strokeWidth = 4.2f * (1f - progress * 0.5f),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun NepaliLudo3DDice(
    value: Int,
    rolling: Boolean,
    enabled: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val tumble by animateFloatAsState(
        targetValue = if (rolling) 360f else 0f,
        animationSpec = if (rolling) {
            tween(durationMillis = 420, easing = FastOutSlowInEasing)
        } else {
            spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
        },
        label = "dice_tumble",
    )

    Canvas(
        modifier = modifier
            .size(56.dp)
            .padding(2.dp)
            .graphicsLayer {
                cameraDistance = 12f * density
                rotationX = if (rolling) tumble else 14f
                rotationY = if (rolling) tumble * 1.25f else -14f
                rotationZ = if (rolling) tumble * 0.4f else 0f
                scaleX = if (rolling) 1.14f else 1f
                scaleY = if (rolling) 1.14f else 1f
            },
    ) {
        val s = size.minDimension
        val cubeSize = s * 0.82f
        val depth = s * 0.12f

        // 3D cube extruded sides (right + bottom ivory shadow)
        drawRoundRect(
            color = Color(0xFFB4A48A),
            topLeft = Offset(depth, depth),
            size = Size(cubeSize, cubeSize),
            cornerRadius = CornerRadius(s * 0.2f, s * 0.2f),
        )

        // Top ivory face
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = if (enabled) listOf(Color(0xFFFFFFFF), Color(0xFFF3E8D2)) else listOf(Color(0xFFE5E7EB), Color(0xFFCBD5E1)),
                start = Offset.Zero,
                end = Offset(cubeSize, cubeSize),
            ),
            topLeft = Offset.Zero,
            size = Size(cubeSize, cubeSize),
            cornerRadius = CornerRadius(s * 0.2f, s * 0.2f),
        )
        drawRoundRect(
            color = if (enabled) accentColor else Color(0xFF94A3B8),
            topLeft = Offset.Zero,
            size = Size(cubeSize, cubeSize),
            cornerRadius = CornerRadius(s * 0.2f, s * 0.2f),
            style = Stroke(width = 2.6f),
        )

        val pips = when (value.coerceIn(1, 6)) {
            1 -> listOf(0.5f to 0.5f)
            2 -> listOf(0.28f to 0.28f, 0.72f to 0.72f)
            3 -> listOf(0.26f to 0.26f, 0.5f to 0.5f, 0.74f to 0.74f)
            4 -> listOf(0.28f to 0.28f, 0.72f to 0.28f, 0.28f to 0.72f, 0.72f to 0.72f)
            5 -> listOf(0.26f to 0.26f, 0.74f to 0.26f, 0.5f to 0.5f, 0.26f to 0.74f, 0.74f to 0.74f)
            else -> listOf(
                0.28f to 0.24f, 0.72f to 0.24f,
                0.28f to 0.5f, 0.72f to 0.5f,
                0.28f to 0.76f, 0.72f to 0.76f,
            )
        }
        val pipColor = if (value == 6 || value == 1) Color(0xFFDC2626) else Color(0xFF1E293B)
        val pipR = cubeSize * (if (value == 1) 0.12f else 0.085f)
        pips.forEach { (px, py) ->
            drawCircle(
                color = pipColor,
                radius = pipR,
                center = Offset(cubeSize * px, cubeSize * py),
            )
        }
    }
}
