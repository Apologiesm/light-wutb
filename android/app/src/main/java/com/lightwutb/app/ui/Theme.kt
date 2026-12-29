package com.lightwutb.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Matte smoked obsidian palette. See DESIGN.md — surfaces are separated by luminance
// and a single hairline, never by gradients or glows.
val Obsidian = Color(0xFF050506)
val Elevated = Color(0xFF0D0E10)
val Overlay = Color(0xFF15171A)
val Hairline = Color(0x14FFFFFF)
val HairlineStrong = Color(0x1AFFFFFF)

// The single quiet accent, reserved for active state and the primary action.
val Accent = Color(0xFF93A6C0)

// Three text roles only.
val TextPrimary = Color(0xFFF2F2F3)
val TextSecondary = Color(0xFF9A9DA3)
val TextTertiary = Color(0xFF5E6268)

val CornerSmall = RoundedCornerShape(8.dp)
val CornerMedium = RoundedCornerShape(14.dp)
val CornerSheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

private val LightWutbColors = darkColorScheme(
    primary = Accent,
    onPrimary = Obsidian,
    secondary = TextSecondary,
    onSecondary = Obsidian,
    background = Obsidian,
    onBackground = TextPrimary,
    surface = Elevated,
    onSurface = TextPrimary,
    surfaceVariant = Overlay,
    onSurfaceVariant = TextSecondary,
    outline = HairlineStrong
)

private val QuietShapes = Shapes(
    small = CornerSmall,
    medium = CornerMedium,
    large = CornerSheet
)

@Composable
fun LightWutbTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightWutbColors,
        shapes = QuietShapes,
        content = content
    )
}
