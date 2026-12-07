package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalStudioPalette = staticCompositionLocalOf { ObsidianDarkPalette }

object StudioTheme {
    val colors: StudioPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalStudioPalette.current
}

private val FramePilotDarkColorScheme = darkColorScheme(
    primary = ObsidianDarkPalette.coral,
    onPrimary = ObsidianDarkPalette.onAccent,
    primaryContainer = ObsidianDarkPalette.coralSoft,
    onPrimaryContainer = ObsidianDarkPalette.ink,
    secondary = ObsidianDarkPalette.lavender,
    onSecondary = ObsidianDarkPalette.onAccent,
    secondaryContainer = ObsidianDarkPalette.lavenderSoft,
    onSecondaryContainer = ObsidianDarkPalette.ink,
    tertiary = ObsidianDarkPalette.mint,
    onTertiary = ObsidianDarkPalette.onAccent,
    tertiaryContainer = ObsidianDarkPalette.mintSoft,
    onTertiaryContainer = ObsidianDarkPalette.ink,
    background = ObsidianDarkPalette.background,
    onBackground = ObsidianDarkPalette.ink,
    surface = ObsidianDarkPalette.surface,
    onSurface = ObsidianDarkPalette.ink,
    surfaceVariant = ObsidianDarkPalette.surfaceElevated,
    onSurfaceVariant = ObsidianDarkPalette.inkSlate,
    surfaceContainerLowest = ObsidianDarkPalette.well,
    surfaceContainerLow = ObsidianDarkPalette.surface,
    surfaceContainer = ObsidianDarkPalette.surfaceElevated,
    surfaceContainerHigh = ObsidianDarkPalette.surfaceElevated,
    surfaceContainerHighest = ObsidianDarkPalette.border,
    outline = ObsidianDarkPalette.border,
    outlineVariant = ObsidianDarkPalette.border,
    error = ObsidianDarkPalette.error,
    onError = ObsidianDarkPalette.onAccent,
    errorContainer = ObsidianDarkPalette.errorSoft,
    onErrorContainer = ObsidianDarkPalette.ink
)

private val FramePilotLightColorScheme = lightColorScheme(
    primary = EditorialLightPalette.coral,
    onPrimary = EditorialLightPalette.onAccent,
    primaryContainer = EditorialLightPalette.coralSoft,
    onPrimaryContainer = EditorialLightPalette.ink,
    secondary = EditorialLightPalette.lavender,
    onSecondary = EditorialLightPalette.onAccent,
    secondaryContainer = EditorialLightPalette.lavenderSoft,
    onSecondaryContainer = EditorialLightPalette.ink,
    tertiary = EditorialLightPalette.mint,
    onTertiary = EditorialLightPalette.onAccent,
    tertiaryContainer = EditorialLightPalette.mintSoft,
    onTertiaryContainer = EditorialLightPalette.ink,
    background = EditorialLightPalette.background,
    onBackground = EditorialLightPalette.ink,
    surface = EditorialLightPalette.surface,
    onSurface = EditorialLightPalette.ink,
    surfaceVariant = EditorialLightPalette.well,
    onSurfaceVariant = EditorialLightPalette.inkSlate,
    outline = EditorialLightPalette.border,
    outlineVariant = EditorialLightPalette.border,
    error = EditorialLightPalette.error,
    onError = EditorialLightPalette.onAccent,
    errorContainer = EditorialLightPalette.errorSoft,
    onErrorContainer = EditorialLightPalette.ink
)

val FramePilotShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FramePilotTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) ObsidianDarkPalette else EditorialLightPalette
    val colorScheme = if (darkTheme) FramePilotDarkColorScheme else FramePilotLightColorScheme

    CompositionLocalProvider(LocalStudioPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FramePilotTypography,
            shapes = FramePilotShapes,
            content = content
        )
    }
}
