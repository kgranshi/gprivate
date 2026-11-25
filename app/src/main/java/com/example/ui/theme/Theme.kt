package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalRoomThemePreset = staticCompositionLocalOf { RoomThemePreset.MIDNIGHT_OBSIDIAN }

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun GPrivateRoomTheme(
    preset: RoomThemePreset = RoomThemePreset.MIDNIGHT_OBSIDIAN,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (preset.isDark) {
        darkColorScheme(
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
            onBackground = preset.onBackground,
            surface = preset.surface,
            onSurface = preset.onSurface,
            surfaceContainer = preset.surfaceContainer,
            surfaceContainerHigh = preset.surfaceContainerHigh,
            onSurfaceVariant = preset.onSurfaceVariant,
            outline = preset.outline,
            error = Color(0xFFFF6B6B),
            onError = Color(0xFF370007),
        )
    } else {
        lightColorScheme(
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
            onBackground = preset.onBackground,
            surface = preset.surface,
            onSurface = preset.onSurface,
            surfaceContainer = preset.surfaceContainer,
            surfaceContainerHigh = preset.surfaceContainerHigh,
            onSurfaceVariant = preset.onSurfaceVariant,
            outline = preset.outline,
            error = Color(0xFFBA1A1A),
            onError = Color.White,
        )
    }

    CompositionLocalProvider(LocalRoomThemePreset provides preset) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
