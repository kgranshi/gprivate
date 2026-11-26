package com.example.ui.room

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.theme.ResolvedRoomTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class AmbientParticle(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val speed: Float,
    val phase: Float,
    val colorSlot: Int,
)

@Composable
fun RoomThemeBackdrop(
    theme: ResolvedRoomTheme,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(theme.ambientGlowTop, theme.background, theme.ambientGlowBottom)
                )
            )
    ) {
        if (theme.wallpaperUrl.startsWith("https://")) {
            AsyncImage(
                model = theme.wallpaperUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Crisp wallpaper stays clear (no blur), just a subtle edge contrast scrim for readable text
            val scrimBase = if (theme.isDark) Color.Black else Color.White
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to scrimBase.copy(alpha = 0.34f),
                                0.35f to scrimBase.copy(alpha = 0.14f),
                                0.72f to scrimBase.copy(alpha = 0.16f),
                                1.0f to scrimBase.copy(alpha = 0.38f),
                            )
                        )
                    )
            )
        }

        if (theme.ambientEffect != "NONE" && theme.ambientEffect.isNotBlank()) {
            RoomAmbientParticlesOverlay(
                effect = theme.ambientEffect,
                primary = theme.primary,
                secondary = theme.secondary,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun RoomAmbientParticlesOverlay(
    effect: String,
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier,
) {
    val particles = remember(effect) {
        val count = if (effect == "FESTIVAL_LIGHTS") 32 else 26
        List(count) { i ->
            val seed1 = ((i * 73 + 19) % 100) / 100f
            val seed2 = ((i * 41 + 7) % 100) / 100f
            val seed3 = 2.4f + ((i * 29) % 7) * 0.65f
            AmbientParticle(
                xFrac = seed1,
                yFrac = seed2,
                radiusDp = seed3,
                speed = 0.4f + ((i * 17) % 5) * 0.22f,
                phase = (i * 0.63f),
                colorSlot = i % 3,
            )
        }
    }

    val transition = rememberInfiniteTransition(label = "room_ambient_fx")
    val animProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambient_cycle",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val festivalGold = Color(0xFFFFD166)

        particles.forEach { p ->
            val baseColor = when (effect) {
                "FESTIVAL_LIGHTS" -> when (p.colorSlot) {
                    0 -> festivalGold
                    1 -> primary
                    else -> secondary
                }
                "SNOW" -> Color(0xFFF8FAFC)
                "HEARTS" -> if (p.colorSlot == 0) secondary else primary
                else -> if (p.colorSlot == 0) festivalGold else primary
            }

            val cycle = (animProgress * p.speed + p.phase) % 1f
            val twinkle = 0.25f + 0.75f * abs(sin((cycle * 2.0 * PI).toFloat()))
            val radius = p.radiusDp.dp.toPx()

            when (effect) {
                "SNOW" -> {
                    val y = ((p.yFrac + animProgress * p.speed) % 1.05f) * h
                    val sway = sin((animProgress * 2.0 * PI + p.phase).toDouble()).toFloat() * 14.dp.toPx()
                    val x = (p.xFrac * w + sway).coerceIn(0f, w)
                    drawCircle(
                        color = baseColor.copy(alpha = 0.45f * twinkle + 0.25f),
                        radius = radius,
                        center = Offset(x, y),
                    )
                }

                "HEARTS" -> {
                    val y = (1.02f - ((p.yFrac + animProgress * p.speed * 0.75f) % 1.05f)) * h
                    val sway = cos((animProgress * 2.0 * PI + p.phase).toDouble()).toFloat() * 12.dp.toPx()
                    val x = (p.xFrac * w + sway).coerceIn(radius * 2, w - radius * 2)
                    drawMiniHeart(
                        center = Offset(x, y),
                        sizePx = radius * 2.4f,
                        color = baseColor.copy(alpha = 0.42f * twinkle),
                    )
                }

                "FESTIVAL_LIGHTS" -> {
                    val x = p.xFrac * w
                    val y = (p.yFrac * 0.85f + 0.04f) * h
                    drawCircle(
                        color = baseColor.copy(alpha = 0.16f * twinkle),
                        radius = radius * 3.4f,
                        center = Offset(x, y),
                    )
                    drawSparkleStar(
                        center = Offset(x, y),
                        armPx = radius * (1.2f + twinkle * 0.9f),
                        color = baseColor.copy(alpha = 0.78f * twinkle),
                    )
                }

                else -> {
                    val x = p.xFrac * w
                    val y = p.yFrac * h
                    drawCircle(
                        color = baseColor.copy(alpha = 0.14f * twinkle),
                        radius = radius * 2.6f,
                        center = Offset(x, y),
                    )
                    drawSparkleStar(
                        center = Offset(x, y),
                        armPx = radius * (1.0f + twinkle * 0.8f),
                        color = baseColor.copy(alpha = 0.72f * twinkle),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawSparkleStar(
    center: Offset,
    armPx: Float,
    color: Color,
) {
    drawLine(
        color = color,
        start = Offset(center.x - armPx, center.y),
        end = Offset(center.x + armPx, center.y),
        strokeWidth = 1.4.dp.toPx(),
    )
    drawLine(
        color = color,
        start = Offset(center.x, center.y - armPx),
        end = Offset(center.x, center.y + armPx),
        strokeWidth = 1.4.dp.toPx(),
    )
    drawCircle(
        color = Color.White.copy(alpha = color.alpha * 0.85f),
        radius = armPx * 0.28f,
        center = center,
    )
}

private fun DrawScope.drawMiniHeart(
    center: Offset,
    sizePx: Float,
    color: Color,
) {
    val half = sizePx / 2f
    val path = Path().apply {
        moveTo(center.x, center.y + half * 0.85f)
        cubicTo(
            center.x - sizePx, center.y + half * 0.15f,
            center.x - sizePx * 0.65f, center.y - sizePx * 0.65f,
            center.x, center.y - half * 0.25f,
        )
        cubicTo(
            center.x + sizePx * 0.65f, center.y - sizePx * 0.65f,
            center.x + sizePx, center.y + half * 0.15f,
            center.x, center.y + half * 0.85f,
        )
        close()
    }
    drawPath(path = path, color = color)
}
