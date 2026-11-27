package com.example.ui.games.baghchal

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
import androidx.compose.ui.platform.testTag
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class BaghHopAnimState(
    val side: Int,
    val fromRow: Float,
    val fromCol: Float,
    val toRow: Float,
    val toCol: Float,
    val progress: Float, // 0f..1f
    val isDropIn: Boolean = false,
)

private data class RenderedPiece(
    val idx: Int,
    val side: Int,
    val row: Float,
    val col: Float,
    val lift: Float,
    val isSelected: Boolean,
    val isMovableHint: Boolean,
)

@Composable
fun BaghChal3DBoard(
    state: BaghChalState,
    cameraPreset: BaghCameraPreset,
    selectedCell: Int?,
    placementTargets: Set<Int>,
    legalMovesFromSelected: List<BaghChalMove>,
    movablePieceIndices: Set<Int>,
    hopAnim: BaghHopAnimState?,
    captureBurstProgress: Float,
    canInteract: Boolean,
    onNodeTapped: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tiltDeg by animateFloatAsState(
        targetValue = cameraPreset.tiltDegrees,
        animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.78f),
        label = "bagh_tilt",
    )
    val yawDeg by animateFloatAsState(
        targetValue = cameraPreset.yawDegrees,
        animationSpec = spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.78f),
        label = "bagh_yaw",
    )

    val pulseTransition = rememberInfiniteTransition(label = "bagh_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(880, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    val gridN = if (state.variant == StrategyVariant.BAGH_CHAL) 5 else 3
    val moveByDest = legalMovesFromSelected.associateBy { it.toIdx }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val boardSize = minOf(maxWidth, maxHeight) * (if (tiltDeg > 0f) 0.94f else 0.97f)
        Canvas(
            modifier = Modifier
                .size(boardSize)
                .aspectRatio(1f)
                .testTag("baghchal_3d_board")
                .graphicsLayer {
                    cameraDistance = 20f * density
                    rotationX = tiltDeg
                    rotationZ = yawDeg
                    scaleX = if (tiltDeg > 20f) 0.95f else 1f
                    scaleY = if (tiltDeg > 20f) 0.95f else 1f
                }
                .pointerInput(state, gridN, canInteract) {
                    detectTapGestures { offset ->
                        if (!canInteract) return@detectTapGestures
                        val pad = size.width * 0.135f
                        val innerSpan = size.width - pad * 2f
                        val step = innerSpan / (gridN - 1).toFloat()

                        var bestIdx = -1
                        var bestDist = step * 0.52f
                        for (idx in 0 until (gridN * gridN)) {
                            val r = idx / gridN
                            val c = idx % gridN
                            val cx = pad + c * step
                            val cy = pad + r * step
                            val d = hypot(offset.x - cx, offset.y - cy)
                            if (d < bestDist) {
                                bestDist = d
                                bestIdx = idx
                            }
                        }
                        if (bestIdx != -1) {
                            onNodeTapped(bestIdx)
                        }
                    }
                },
        ) {
            val w = size.width
            val framePad = w * 0.055f
            val gridPad = w * 0.135f
            val innerSpan = w - gridPad * 2f
            val step = innerSpan / (gridN - 1).toFloat()
            val depthHeight = if (tiltDeg > 2f) w * 0.048f else w * 0.02f

            drawCarvedSalWoodSlab(w = w, framePad = framePad, depthHeight = depthHeight)
            drawEngravedBoardLines(
                variant = state.variant,
                gridN = gridN,
                gridPad = gridPad,
                step = step,
            )
            drawNodeSocketsAndTargets(
                state = state,
                gridN = gridN,
                gridPad = gridPad,
                step = step,
                placementTargets = placementTargets,
                moveByDest = moveByDest,
                canInteract = canInteract,
                pulse = pulse,
            )

            // Collect & depth-sort pieces back-to-front by row Y so overlapping 3D discs layer properly
            val pieces = mutableListOf<RenderedPiece>()
            for (idx in state.board.indices) {
                val side = state.board[idx]
                if (side == 0) continue
                val r = (idx / gridN).toFloat()
                val c = (idx % gridN).toFloat()
                val isAnimatingDest = hopAnim != null &&
                    idx == state.lastTo &&
                    side == hopAnim.side

                val drawRow = if (isAnimatingDest && hopAnim != null) {
                    hopAnim.fromRow + (hopAnim.toRow - hopAnim.fromRow) * hopAnim.progress
                } else r
                val drawCol = if (isAnimatingDest && hopAnim != null) {
                    hopAnim.fromCol + (hopAnim.toCol - hopAnim.fromCol) * hopAnim.progress
                } else c
                val lift = if (isAnimatingDest && hopAnim != null) {
                    val arc = sin(hopAnim.progress * PI).toFloat()
                    arc * step * (if (hopAnim.isDropIn) 0.55f else 0.72f)
                } else 0f

                pieces.add(
                    RenderedPiece(
                        idx = idx,
                        side = side,
                        row = drawRow,
                        col = drawCol,
                        lift = lift,
                        isSelected = selectedCell == idx,
                        isMovableHint = canInteract && idx in movablePieceIndices && selectedCell == null,
                    )
                )
            }

            pieces.sortedBy { it.row }.forEach { piece ->
                val cx = gridPad + piece.col * step
                val cy = gridPad + piece.row * step
                val radius = step * (if (gridN == 5) 0.34f else 0.27f)
                drawSculptedPiece(
                    variant = state.variant,
                    side = piece.side,
                    center = Offset(cx, cy),
                    radius = radius,
                    lift = piece.lift,
                    isSelected = piece.isSelected,
                    isMovableHint = piece.isMovableHint,
                    pulse = pulse,
                )
            }

            // Last move golden trail indicator
            if (state.lastFrom in state.board.indices && state.lastTo in state.board.indices && hopAnim == null) {
                val fr = state.lastFrom / gridN
                val fc = state.lastFrom % gridN
                val tr = state.lastTo / gridN
                val tc = state.lastTo % gridN
                drawLine(
                    color = Color(0x66FACC15),
                    start = Offset(gridPad + fc * step, gridPad + fr * step),
                    end = Offset(gridPad + tc * step, gridPad + tr * step),
                    strokeWidth = step * 0.08f,
                    cap = StrokeCap.Round,
                )
            }

            // Capture explosion burst at eaten goat's intersection
            if (captureBurstProgress > 0f && state.lastCapturedAt in state.board.indices) {
                val cr = state.lastCapturedAt / gridN
                val cc = state.lastCapturedAt % gridN
                val center = Offset(gridPad + cc * step, gridPad + cr * step)
                val alpha = (1f - captureBurstProgress).coerceIn(0f, 1f)
                val burstR = step * (0.3f + captureBurstProgress * 0.85f)
                drawCircle(
                    color = Color(0xFFFF5722).copy(alpha = alpha * 0.75f),
                    radius = burstR,
                    center = center,
                    style = Stroke(width = step * 0.1f),
                )
                for (i in 0 until 8) {
                    val ang = i * (PI / 4.0)
                    val pDist = burstR * 0.95f
                    drawCircle(
                        color = Color(0xFFFDE047).copy(alpha = alpha),
                        radius = step * 0.07f * (1f - captureBurstProgress * 0.5f),
                        center = Offset(
                            center.x + (cos(ang) * pDist).toFloat(),
                            center.y + (sin(ang) * pDist).toFloat(),
                        ),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawCarvedSalWoodSlab(w: Float, framePad: Float, depthHeight: Float) {
    val corner = w * 0.06f

    // Ground drop shadow
    drawRoundRect(
        color = Color(0x70000000),
        topLeft = Offset(w * 0.018f, depthHeight * 1.15f),
        size = Size(w * 0.97f, w * 0.97f),
        cornerRadius = CornerRadius(corner, corner),
    )

    // 3D front slab extrusion
    drawRoundRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF4E2A17), Color(0xFF281309)),
        ),
        topLeft = Offset(0f, depthHeight),
        size = Size(w, w - depthHeight * 0.15f),
        cornerRadius = CornerRadius(corner, corner),
    )

    // Top walnut / sal-wood frame
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF6B3C22), Color(0xFF472513), Color(0xFF5C3119)),
        ),
        topLeft = Offset.Zero,
        size = Size(w, w - depthHeight * 0.65f),
        cornerRadius = CornerRadius(corner, corner),
    )

    // Nepali Dhaka diamond inlay border around wood frame
    val dhakaInset = framePad * 0.45f
    val span = w - dhakaInset * 2f
    val diamondCount = 20
    val dStep = span / diamondCount
    for (i in 0 until diamondCount) {
        val color = if (i % 2 == 0) Color(0xFFC81E3A) else Color(0xFFF59E0B)
        drawDiamond(
            center = Offset(dhakaInset + (i + 0.5f) * dStep, dhakaInset),
            half = dStep * 0.25f,
            color = color.copy(alpha = 0.85f),
        )
        drawDiamond(
            center = Offset(dhakaInset + (i + 0.5f) * dStep, w - depthHeight * 0.65f - dhakaInset),
            half = dStep * 0.25f,
            color = color.copy(alpha = 0.85f),
        )
    }

    // Inner recessed polished teak playing surface
    val innerTopLeft = Offset(framePad, framePad)
    val innerSize = Size(w - framePad * 2f, w - framePad * 2f - depthHeight * 0.45f)
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFF6DEB6), Color(0xFFE7C088), Color(0xFFD29D5C)),
            center = Offset(w * 0.5f, w * 0.48f),
            radius = w * 0.65f,
        ),
        topLeft = innerTopLeft,
        size = innerSize,
        cornerRadius = CornerRadius(corner * 0.55f, corner * 0.55f),
    )

    // Subtle brass bevel border
    drawRoundRect(
        color = Color(0xFF9A6B2F),
        topLeft = innerTopLeft,
        size = innerSize,
        cornerRadius = CornerRadius(corner * 0.55f, corner * 0.55f),
        style = Stroke(width = w * 0.008f),
    )
}

private fun DrawScope.drawDiamond(center: Offset, half: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - half)
        lineTo(center.x + half, center.y)
        lineTo(center.x, center.y + half)
        lineTo(center.x - half, center.y)
        close()
    }
    drawPath(path, color = color)
}

private fun DrawScope.drawEngravedBoardLines(
    variant: StrategyVariant,
    gridN: Int,
    gridPad: Float,
    step: Float,
) {
    val total = gridN * gridN
    for (a in 0 until total) {
        val neighbors = if (variant == StrategyVariant.BAGH_CHAL) {
            BaghChalGraph.neighborsBaghChal(a)
        } else {
            BaghChalGraph.neighborsBuddhiChal(a)
        }
        val ar = a / gridN
        val ac = a % gridN
        val p1 = Offset(gridPad + ac * step, gridPad + ar * step)
        for (b in neighbors) {
            if (b <= a) continue
            val br = b / gridN
            val bc = b % gridN
            val p2 = Offset(gridPad + bc * step, gridPad + br * step)

            // Recessed shadow groove
            drawLine(
                color = Color(0x453E210F),
                start = p1 + Offset(0f, step * 0.018f),
                end = p2 + Offset(0f, step * 0.018f),
                strokeWidth = step * 0.068f,
                cap = StrokeCap.Round,
            )
            // Engraved dark mahogany + brass inlay line
            drawLine(
                color = Color(0xFF5D2F14),
                start = p1,
                end = p2,
                strokeWidth = step * 0.048f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color(0x88F59E0B),
                start = p1,
                end = p2,
                strokeWidth = step * 0.016f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawNodeSocketsAndTargets(
    state: BaghChalState,
    gridN: Int,
    gridPad: Float,
    step: Float,
    placementTargets: Set<Int>,
    moveByDest: Map<Int, BaghChalMove>,
    canInteract: Boolean,
    pulse: Float,
) {
    val total = gridN * gridN
    val centerNode = if (gridN == 5) 12 else 4
    for (idx in 0 until total) {
        val r = idx / gridN
        val c = idx % gridN
        val center = Offset(gridPad + c * step, gridPad + r * step)
        val socketR = step * (if (idx == centerNode) 0.14f else 0.11f)

        // Brass node socket
        drawCircle(
            color = Color(0xFF6C3D1A),
            radius = socketR,
            center = center,
        )
        drawCircle(
            color = if (idx == centerNode) Color(0xFFF59E0B) else Color(0xFFD97706).copy(alpha = 0.72f),
            radius = socketR * 0.65f,
            center = center,
        )

        if (!canInteract) continue

        val destMove = moveByDest[idx]
        if (destMove != null) {
            val isCapture = destMove.capturedIdx != null
            val targetColor = if (isCapture) Color(0xFFEF4444) else Color(0xFF10B981)
            val ringR = step * (if (isCapture) 0.36f else 0.30f) + pulse * step * 0.04f
            drawCircle(
                color = targetColor.copy(alpha = 0.25f + pulse * 0.18f),
                radius = ringR,
                center = center,
            )
            drawCircle(
                color = targetColor,
                radius = ringR,
                center = center,
                style = Stroke(width = step * 0.06f),
            )
        } else if (idx in placementTargets && state.board[idx] == 0) {
            val dotR = step * (0.19f + pulse * 0.03f)
            drawCircle(
                color = Color(0xFF10B981).copy(alpha = 0.30f + pulse * 0.18f),
                radius = dotR,
                center = center,
            )
            drawCircle(
                color = Color(0xFF047857),
                radius = dotR * 0.7f,
                center = center,
                style = Stroke(width = step * 0.035f),
            )
        }
    }
}

private fun DrawScope.drawSculptedPiece(
    variant: StrategyVariant,
    side: Int,
    center: Offset,
    radius: Float,
    lift: Float,
    isSelected: Boolean,
    isMovableHint: Boolean,
    pulse: Float,
) {
    // 3D ground shadow scales & fades slightly when piece lifts
    val shadowAlpha = (0.48f - lift / (radius * 4f)).coerceIn(0.18f, 0.48f)
    drawOval(
        color = Color.Black.copy(alpha = shadowAlpha),
        topLeft = Offset(center.x - radius * 0.96f, center.y - radius * 0.52f + radius * 0.32f),
        size = Size(radius * 1.92f, radius * 1.18f),
    )

    val raisedCenter = Offset(center.x, center.y - lift)

    if (isSelected) {
        drawCircle(
            color = Color(0xFF38BDF8).copy(alpha = 0.42f + pulse * 0.25f),
            radius = radius * (1.28f + pulse * 0.08f),
            center = raisedCenter,
        )
        drawCircle(
            color = Color(0xFF0EA5E9),
            radius = radius * 1.24f,
            center = raisedCenter,
            style = Stroke(width = radius * 0.14f),
        )
    } else if (isMovableHint) {
        drawCircle(
            color = Color(0xFFFDE047).copy(alpha = 0.28f + pulse * 0.24f),
            radius = radius * 1.16f,
            center = raisedCenter,
            style = Stroke(width = radius * 0.09f),
        )
    }

    if (variant == StrategyVariant.BAGH_CHAL) {
        if (side == 1) {
            // ROYAL BENGAL TIGER PIECE (बाघ)
            val baseDark = Color(0xFF7C1D0D)
            val topLight = Color(0xFFF97316)
            val midColor = Color(0xFFDC2626)

            // Cylindrical 3D pawn skirt
            drawOval(
                color = baseDark,
                topLeft = Offset(raisedCenter.x - radius, raisedCenter.y - radius * 0.55f),
                size = Size(radius * 2f, radius * 1.48f),
            )
            // Tiger ears peeking above rim
            val earPathL = Path().apply {
                moveTo(raisedCenter.x - radius * 0.72f, raisedCenter.y - radius * 0.42f)
                lineTo(raisedCenter.x - radius * 0.85f, raisedCenter.y - radius * 0.98f)
                lineTo(raisedCenter.x - radius * 0.28f, raisedCenter.y - radius * 0.68f)
                close()
            }
            val earPathR = Path().apply {
                moveTo(raisedCenter.x + radius * 0.72f, raisedCenter.y - radius * 0.42f)
                lineTo(raisedCenter.x + radius * 0.85f, raisedCenter.y - radius * 0.98f)
                lineTo(raisedCenter.x + radius * 0.28f, raisedCenter.y - radius * 0.68f)
                close()
            }
            drawPath(earPathL, color = Color(0xFFEA580C))
            drawPath(earPathR, color = Color(0xFFEA580C))

            // Main sculpted cap
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFDBA74), topLight, midColor, baseDark),
                    center = Offset(raisedCenter.x - radius * 0.25f, raisedCenter.y - radius * 0.35f),
                    radius = radius * 1.35f,
                ),
                radius = radius,
                center = Offset(raisedCenter.x, raisedCenter.y - radius * 0.14f),
            )
            // Tiger stripes & fierce eyes
            val faceCenter = Offset(raisedCenter.x, raisedCenter.y - radius * 0.14f)
            drawLine(
                color = Color(0xFF450A0A),
                start = Offset(faceCenter.x, faceCenter.y - radius * 0.66f),
                end = Offset(faceCenter.x, faceCenter.y - radius * 0.25f),
                strokeWidth = radius * 0.13f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color(0xFF450A0A),
                start = Offset(faceCenter.x - radius * 0.48f, faceCenter.y - radius * 0.45f),
                end = Offset(faceCenter.x - radius * 0.22f, faceCenter.y - radius * 0.24f),
                strokeWidth = radius * 0.11f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color(0xFF450A0A),
                start = Offset(faceCenter.x + radius * 0.48f, faceCenter.y - radius * 0.45f),
                end = Offset(faceCenter.x + radius * 0.22f, faceCenter.y - radius * 0.24f),
                strokeWidth = radius * 0.11f,
                cap = StrokeCap.Round,
            )
            // Glowing amber eyes + dark nose
            drawCircle(Color(0xFFFEF08A), radius = radius * 0.13f, center = Offset(faceCenter.x - radius * 0.30f, faceCenter.y - radius * 0.02f))
            drawCircle(Color(0xFFFEF08A), radius = radius * 0.13f, center = Offset(faceCenter.x + radius * 0.30f, faceCenter.y - radius * 0.02f))
            drawCircle(Color(0xFF1F2937), radius = radius * 0.12f, center = Offset(faceCenter.x, faceCenter.y + radius * 0.26f))
            // Gold rim highlight
            drawCircle(
                color = Color(0xFFFDE68A).copy(alpha = 0.55f),
                radius = radius * 0.88f,
                center = faceCenter,
                style = Stroke(width = radius * 0.08f),
            )
        } else {
            // HIMALAYAN GOAT PIECE (बाख्रा)
            val baseDark = Color(0xFF065F46)
            val faceCenter = Offset(raisedCenter.x, raisedCenter.y - radius * 0.14f)

            drawOval(
                color = baseDark,
                topLeft = Offset(raisedCenter.x - radius, raisedCenter.y - radius * 0.55f),
                size = Size(radius * 2f, radius * 1.48f),
            )
            // Curved golden goat horns
            val hornStroke = radius * 0.16f
            drawLine(
                color = Color(0xFFF59E0B),
                start = Offset(faceCenter.x - radius * 0.24f, faceCenter.y - radius * 0.55f),
                end = Offset(faceCenter.x - radius * 0.70f, faceCenter.y - radius * 0.96f),
                strokeWidth = hornStroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color(0xFFF59E0B),
                start = Offset(faceCenter.x + radius * 0.24f, faceCenter.y - radius * 0.55f),
                end = Offset(faceCenter.x + radius * 0.70f, faceCenter.y - radius * 0.96f),
                strokeWidth = hornStroke,
                cap = StrokeCap.Round,
            )

            // Ivory-emerald disc cap
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFFFFF), Color(0xFFECFDF5), Color(0xFF6EE7B7), Color(0xFF059669)),
                    center = Offset(faceCenter.x - radius * 0.25f, faceCenter.y - radius * 0.28f),
                    radius = radius * 1.3f,
                ),
                radius = radius,
                center = faceCenter,
            )
            // Goat eyes & muzzle
            drawCircle(Color(0xFF064E3B), radius = radius * 0.11f, center = Offset(faceCenter.x - radius * 0.28f, faceCenter.y - radius * 0.06f))
            drawCircle(Color(0xFF064E3B), radius = radius * 0.11f, center = Offset(faceCenter.x + radius * 0.28f, faceCenter.y - radius * 0.06f))
            drawCircle(Color(0xFFF59E0B), radius = radius * 0.13f, center = Offset(faceCenter.x, faceCenter.y + radius * 0.24f))
            drawCircle(
                color = Color(0xFFA7F3D0),
                radius = radius * 0.85f,
                center = faceCenter,
                style = Stroke(width = radius * 0.08f),
            )
        }
    } else {
        // BUDDHI CHAL 3-GOTI ROYAL GEM PIECES (Crimson Ruby vs Emerald Gold)
        val faceCenter = Offset(raisedCenter.x, raisedCenter.y - radius * 0.16f)
        val baseColor = if (side == 1) Color(0xFF7F1D1D) else Color(0xFF14532D)
        val rimColor = if (side == 1) Color(0xFFFCA5A5) else Color(0xFFFDE047)
        val grad = if (side == 1) {
            listOf(Color(0xFFFEE2E2), Color(0xFFEF4444), Color(0xFFB91C1C), Color(0xFF7F1D1D))
        } else {
            listOf(Color(0xFFFEF9C3), Color(0xFFFACC15), Color(0xFF16A34A), Color(0xFF14532D))
        }

        drawOval(
            color = baseColor,
            topLeft = Offset(raisedCenter.x - radius, raisedCenter.y - radius * 0.54f),
            size = Size(radius * 2f, radius * 1.48f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = grad,
                center = Offset(faceCenter.x - radius * 0.25f, faceCenter.y - radius * 0.30f),
                radius = radius * 1.3f,
            ),
            radius = radius,
            center = faceCenter,
        )
        drawCircle(
            color = rimColor.copy(alpha = 0.85f),
            radius = radius * 0.72f,
            center = faceCenter,
            style = Stroke(width = radius * 0.1f),
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.85f),
            radius = radius * 0.22f,
            center = faceCenter,
        )
    }
}
