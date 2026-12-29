package com.lightwutb.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Architectural obsidian black & deep cobalt palette — zero muddy grays, zero generic neon blobs
val TrueBlack = Color(0xFF000000)
val Obsidian = Color(0xFF05070B)
val CarbonPanel = Color(0xFF080C14)
val Hairline = Color(0xFF172030)
val HairlineActive = Color(0xFF2B4570)
val Cobalt = Color(0xFF1F6FEB)
val CobaltBright = Color(0xFF58A6FF)
val SignalWhite = Color(0xFFF2F5FA)
val SteelMuted = Color(0xFF5F6E87)

private val LightWutbColors = darkColorScheme(
    primary = Cobalt,
    onPrimary = Color.White,
    secondary = CobaltBright,
    background = TrueBlack,
    onBackground = SignalWhite,
    surface = Obsidian,
    onSurface = SignalWhite,
    outline = Hairline
)

// Hard razor edges everywhere — no circles, no bubbly pills
private val RazorShapes = Shapes(
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp)
)

@Composable
fun LightWutbTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightWutbColors,
        shapes = RazorShapes,
        content = content
    )
}
