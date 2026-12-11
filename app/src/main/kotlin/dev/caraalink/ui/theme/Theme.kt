package dev.caraalink.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

/** O21 "dashboard" palette: always dark, teal when things are fine, amber when something needs you. */
object Dash {
    // Black and green, like the strip on the car screen. "Teal" keeps its name: it is the main accent.
    val Background = Color(0xFF000000)
    val Tile = Color(0xFF0E0F0E)
    val TileBorder = Color(0xFF1F2420)
    val Track = Color(0xFF161A17)
    val Teal = Color(0xFF4ADE80)
    val Cyan = Color(0xFF22C55E)
    val Amber = Color(0xFFFBBF24)
    val Orange = Color(0xFFF97316)
    val Red = Color(0xFFEF4444)
    val Text = Color(0xFFF2F5F3)
    val Muted = Color(0xFF8E9A92)
    val GlowTeal = Color(0xFF0A2414)
    val GlowAmber = Color(0xFF2A1D0A)
    val GlowIdle = Color(0xFF07140C)
}

private val Scheme = darkColorScheme(
    primary = Dash.Teal, onPrimary = Color(0xFF03200E),
    primaryContainer = Dash.GlowTeal, onPrimaryContainer = Color(0xFFBBF7D0),
    secondary = Dash.Cyan, onSecondary = Color(0xFF03200E),
    tertiary = Dash.Amber, onTertiary = Color(0xFF1A0F02),
    tertiaryContainer = Dash.GlowAmber, onTertiaryContainer = Color(0xFFFDE68A),
    error = Dash.Amber, onError = Color(0xFF1A0F02),
    background = Dash.Background, onBackground = Dash.Text,
    surface = Dash.Background, onSurface = Dash.Text,
    surfaceVariant = Dash.Track, onSurfaceVariant = Dash.Muted,
    surfaceContainerLowest = Color(0xFF050605), surfaceContainerLow = Color(0xFF0A0B0A),
    surfaceContainer = Dash.Tile, surfaceContainerHigh = Color(0xFF141714), surfaceContainerHighest = Color(0xFF1A1E1B),
    outline = Dash.TileBorder, outlineVariant = Dash.Track,
)

private val Base = Typography()
private val Type = Base.copy(
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.Bold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.Bold),
)

@Composable
fun AaBridgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)
}
