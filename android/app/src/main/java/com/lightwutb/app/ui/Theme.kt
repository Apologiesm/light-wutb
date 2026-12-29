package com.lightwutb.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// 4-tier tonal obsidian palette, matched to the black prism + cobalt beam icon.
val BaseDeep = Color(0xFF04060A)          // Tier 0 — deep OLED base
val SurfaceElevated = Color(0xFF0A0E16)   // Tier 1 — elevated surface (dock / panels)
val SurfaceSecondary = Color(0xFF101724)  // Tier 2 — secondary elevated surface (controls / cells)
val SurfaceOverlay = Color(0xFF182233)    // Tier 3 — overlay / pressed / active state

// Crisp hairline borders and luminance-shift dividers
val Hairline = Color(0xFF1C2838)
val HairlineStrong = Color(0xFF2A3A52)
val HairlineActive = Color(0xFF3B5580)

// Obsidian prism + cobalt beam accents
val Cobalt = Color(0xFF2563EB)
val CobaltBright = Color(0xFF60A5FA)
val CobaltPale = Color(0xFFBFDBFE)

// Typography tones
val SignalWhite = Color(0xFFF4F7FC)
val TextSecondary = Color(0xFF9FB0C9)
val SteelMuted = Color(0xFF6F819E)
val Danger = Color(0xFFF87171)

private val LightWutbColors = darkColorScheme(
    primary = Cobalt,
    onPrimary = Color.White,
    secondary = CobaltBright,
    onSecondary = BaseDeep,
    background = BaseDeep,
    onBackground = SignalWhite,
    surface = SurfaceElevated,
    onSurface = SignalWhite,
    surfaceVariant = SurfaceSecondary,
    onSurfaceVariant = TextSecondary,
    outline = HairlineStrong
)

// Hard razor edges everywhere — no circles, no bubbly pills, no glassmorphism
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
