package com.lotusfern.tripjp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

val LocalTripPalette = compositionLocalOf { LightTripPalette }

/** Squarer than Material's defaults (dialogs 28dp → 14dp), to match the app's corners. */
private val TripShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp),
)

@Composable
fun TripJPTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val palette = if (darkTheme) DarkTripPalette else LightTripPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            // onPrimary must be set too, or filled buttons and switch thumbs fall back to Material purple.
            primary = palette.accent, onPrimary = palette.bg, background = palette.bg, surface = palette.surface,
            onBackground = palette.ink, onSurface = palette.ink, surfaceVariant = palette.surface2,
            onSurfaceVariant = palette.inkSoft, outline = palette.line, error = palette.bad,
        )
    } else {
        lightColorScheme(
            primary = palette.accent, onPrimary = palette.surface, background = palette.bg, surface = palette.surface,
            onBackground = palette.ink, onSurface = palette.ink, surfaceVariant = palette.surface2,
            onSurfaceVariant = palette.inkSoft, outline = palette.line, error = palette.bad,
        )
    }

    CompositionLocalProvider(LocalTripPalette provides palette) {
        MaterialTheme(colorScheme = colorScheme, typography = TripTypography, shapes = TripShapes, content = content)
    }
}
