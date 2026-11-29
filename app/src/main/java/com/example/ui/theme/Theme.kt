package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.data.CatalogTheme
import com.example.shared.GChatLayoutTokens

data class ResolvedRoomTheme(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val seasonTag: String,
    val wallpaperUrl: String,
    val ambientEffect: String,
    val isDark: Boolean,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val background: Color,
    val surface: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val onBackground: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val ambientGlowTop: Color,
    val ambientGlowBottom: Color,
    val myBubbleColor: Color,
    val myTextColor: Color,
    val partnerBubbleColor: Color,
    val partnerTextColor: Color,
    val inputBarColor: Color,
) {
    companion object {
        fun fromPreset(preset: RoomThemePreset): ResolvedRoomTheme {
            return ResolvedRoomTheme(
                id = preset.id,
                displayName = preset.displayName,
                subtitle = preset.subtitle,
                seasonTag = "Built-in",
                wallpaperUrl = "",
                ambientEffect = "NONE",
                isDark = preset.isDark,
                primary = preset.primary,
                onPrimary = preset.onPrimary,
                primaryContainer = preset.primaryContainer,
                onPrimaryContainer = preset.onPrimaryContainer,
                secondary = preset.secondary,
                onSecondary = preset.onSecondary,
                secondaryContainer = preset.secondaryContainer,
                onSecondaryContainer = preset.onSecondaryContainer,
                tertiary = preset.tertiary,
                background = preset.background,
                surface = preset.surface,
                surfaceContainer = preset.surfaceContainer,
                surfaceContainerHigh = preset.surfaceContainerHigh,
                onBackground = preset.onBackground,
                onSurface = preset.onSurface,
                onSurfaceVariant = preset.onSurfaceVariant,
                outline = preset.outline,
                ambientGlowTop = preset.ambientGlowTop,
                ambientGlowBottom = preset.ambientGlowBottom,
                myBubbleColor = preset.primaryContainer,
                myTextColor = preset.onPrimaryContainer,
                partnerBubbleColor = preset.surfaceContainerHigh,
                partnerTextColor = preset.onSurface,
                inputBarColor = preset.surfaceContainer,
            )
        }

        fun fromCatalogTheme(theme: CatalogTheme): ResolvedRoomTheme {
            val isDark = theme.isDark
            val bg = parseHexColor(theme.bgHex, if (isDark) Color(0xFF0B0D14) else Color(0xFFF5F7FB))
            val glow = parseHexColor(theme.bgGlowHex, if (isDark) Color(0xFF281C3A) else Color(0xFFE3ECFA))
            val primary = parseHexColor(theme.primaryHex, if (isDark) Color(0xFFE5B97E) else Color(0xFF2B59C3))
            val secondary = parseHexColor(theme.secondaryHex, if (isDark) Color(0xFFF472B6) else Color(0xFFC94B6D))
            val myBubble = parseHexColor(theme.myBubbleHex, if (isDark) Color(0xFF4C1D95) else Color(0xFFDCE5FF))
            val myText = parseHexColor(theme.myTextHex, if (myBubble.luminance() > 0.45f) Color(0xFF10131C) else Color.White)
            val partnerBubble = parseHexColor(theme.partnerBubbleHex, if (isDark) Color(0xFF1E2235) else Color(0xFFFFFFFF))
            val partnerText = parseHexColor(theme.partnerTextHex, if (partnerBubble.luminance() > 0.45f) Color(0xFF141824) else Color(0xFFF5F7FC))
            val inputBar = parseHexColor(theme.inputBarHex, if (isDark) Color(0xFF151824) else Color(0xFFEAEFF7))

            val onBg = if (isDark) Color(0xFFF6F5FA) else Color(0xFF141824)
            val onSurfaceVar = if (isDark) Color(0xFFC4C8D6) else Color(0xFF4F576B)
            val surfContainer = blendColor(bg, if (isDark) Color.White else Color.Black, 0.08f)
            val surfContainerHigh = blendColor(bg, if (isDark) Color.White else Color.Black, 0.14f)
            val onPrim = if (primary.luminance() > 0.5f) Color(0xFF1A1200) else Color.White
            val onSec = if (secondary.luminance() > 0.5f) Color(0xFF260916) else Color.White
            val primCont = blendColor(bg, primary, 0.34f)
            val secCont = blendColor(bg, secondary, 0.32f)
            val onPrimCont = if (primCont.luminance() > 0.45f) Color(0xFF141824) else Color.White
            val onSecCont = if (secCont.luminance() > 0.45f) Color(0xFF141824) else Color.White

            return ResolvedRoomTheme(
                id = theme.themeId,
                displayName = theme.name.ifBlank { "Custom Theme" },
                subtitle = theme.subtitle.ifBlank { theme.seasonTag },
                seasonTag = theme.seasonTag.ifBlank { "Festival" },
                wallpaperUrl = theme.wallpaperUrl.trim(),
                ambientEffect = theme.ambientEffect.ifBlank { "SPARKLES" },
                isDark = isDark,
                primary = primary,
                onPrimary = onPrim,
                primaryContainer = primCont,
                onPrimaryContainer = onPrimCont,
                secondary = secondary,
                onSecondary = onSec,
                secondaryContainer = secCont,
                onSecondaryContainer = onSecCont,
                tertiary = secondary,
                background = bg,
                surface = blendColor(bg, if (isDark) Color.White else Color.Black, 0.04f),
                surfaceContainer = surfContainer,
                surfaceContainerHigh = surfContainerHigh,
                onBackground = onBg,
                onSurface = onBg,
                onSurfaceVariant = onSurfaceVar,
                outline = blendColor(bg, onBg, 0.28f),
                ambientGlowTop = glow,
                ambientGlowBottom = bg,
                myBubbleColor = myBubble,
                myTextColor = myText,
                partnerBubbleColor = partnerBubble,
                partnerTextColor = partnerText,
                inputBarColor = inputBar,
            )
        }

        fun resolve(themeId: String?, catalogThemes: List<CatalogTheme>): ResolvedRoomTheme {
            val id = themeId?.trim().orEmpty()
            val catalogMatch = catalogThemes.firstOrNull { it.themeId == id }
            if (catalogMatch != null) {
                return fromCatalogTheme(catalogMatch)
            }
            return fromPreset(RoomThemePreset.fromId(id))
        }

        fun parseHexColor(raw: String?, fallback: Color): Color {
            val cleaned = raw?.trim()?.removePrefix("#").orEmpty()
            if (cleaned.length != 6 && cleaned.length != 8) return fallback
            return try {
                val parsed = cleaned.toLong(16)
                if (cleaned.length == 6) {
                    Color((0xFF000000L or parsed).toInt())
                } else {
                    Color(parsed.toInt())
                }
            } catch (_: Throwable) {
                fallback
            }
        }

        private fun blendColor(base: Color, overlay: Color, ratio: Float): Color {
            val r = ratio.coerceIn(0f, 1f)
            return Color(
                red = base.red + (overlay.red - base.red) * r,
                green = base.green + (overlay.green - base.green) * r,
                blue = base.blue + (overlay.blue - base.blue) * r,
                alpha = 1f,
            )
        }
    }
}

val LocalRoomThemePreset = staticCompositionLocalOf { RoomThemePreset.MIDNIGHT_OBSIDIAN }
val LocalResolvedRoomTheme = staticCompositionLocalOf {
    ResolvedRoomTheme.fromPreset(RoomThemePreset.MIDNIGHT_OBSIDIAN)
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(GChatLayoutTokens.ShapeSmallDp),
    medium = RoundedCornerShape(GChatLayoutTokens.ShapeMediumDp),
    large = RoundedCornerShape(GChatLayoutTokens.ShapeLargeDp),
    extraLarge = RoundedCornerShape(GChatLayoutTokens.ShapeExtraLargeDp),
)

@Composable
fun GPrivateRoomTheme(
    preset: RoomThemePreset = RoomThemePreset.MIDNIGHT_OBSIDIAN,
    resolvedTheme: ResolvedRoomTheme = ResolvedRoomTheme.fromPreset(preset),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (resolvedTheme.isDark) {
        darkColorScheme(
            primary = resolvedTheme.primary,
            onPrimary = resolvedTheme.onPrimary,
            primaryContainer = resolvedTheme.primaryContainer,
            onPrimaryContainer = resolvedTheme.onPrimaryContainer,
            secondary = resolvedTheme.secondary,
            onSecondary = resolvedTheme.onSecondary,
            secondaryContainer = resolvedTheme.secondaryContainer,
            onSecondaryContainer = resolvedTheme.onSecondaryContainer,
            tertiary = resolvedTheme.tertiary,
            background = resolvedTheme.background,
            onBackground = resolvedTheme.onBackground,
            surface = resolvedTheme.surface,
            onSurface = resolvedTheme.onSurface,
            surfaceContainer = resolvedTheme.surfaceContainer,
            surfaceContainerHigh = resolvedTheme.surfaceContainerHigh,
            onSurfaceVariant = resolvedTheme.onSurfaceVariant,
            outline = resolvedTheme.outline,
            error = Color(0xFFFF6B6B),
            onError = Color(0xFF370007),
        )
    } else {
        lightColorScheme(
            primary = resolvedTheme.primary,
            onPrimary = resolvedTheme.onPrimary,
            primaryContainer = resolvedTheme.primaryContainer,
            onPrimaryContainer = resolvedTheme.onPrimaryContainer,
            secondary = resolvedTheme.secondary,
            onSecondary = resolvedTheme.onSecondary,
            secondaryContainer = resolvedTheme.secondaryContainer,
            onSecondaryContainer = resolvedTheme.onSecondaryContainer,
            tertiary = resolvedTheme.tertiary,
            background = resolvedTheme.background,
            onBackground = resolvedTheme.onBackground,
            surface = resolvedTheme.surface,
            onSurface = resolvedTheme.onSurface,
            surfaceContainer = resolvedTheme.surfaceContainer,
            surfaceContainerHigh = resolvedTheme.surfaceContainerHigh,
            onSurfaceVariant = resolvedTheme.onSurfaceVariant,
            outline = resolvedTheme.outline,
            error = Color(0xFFBA1A1A),
            onError = Color.White,
        )
    }

    CompositionLocalProvider(
        LocalRoomThemePreset provides preset,
        LocalResolvedRoomTheme provides resolvedTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
