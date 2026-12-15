package io.github.surya404root.ghostnet.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Ghost {
    val Bg = Color(0xFF080B12)
    val Surface = Color(0xFF111827)
    val SurfaceHi = Color(0xFF1A2335)
    val Cyan = Color(0xFF00E5FF)
    val Violet = Color(0xFF8B5CF6)
    val Green = Color(0xFF22C55E)
    val Amber = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
    val Text = Color(0xFFE5EAF3)
    val Muted = Color(0xFF94A3B8)
    val Outline = Color(0xFF334155)
}

private val GhostScheme = darkColorScheme(
    primary = Ghost.Cyan,
    onPrimary = Ghost.Bg,
    secondary = Ghost.Violet,
    onSecondary = Color.White,
    tertiary = Ghost.Green,
    background = Ghost.Bg,
    onBackground = Ghost.Text,
    surface = Ghost.Surface,
    onSurface = Ghost.Text,
    surfaceVariant = Ghost.SurfaceHi,
    onSurfaceVariant = Ghost.Muted,
    error = Ghost.Danger,
    outline = Ghost.Outline
)

private val GhostTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = 1.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 1.2.sp)
)

@Composable
fun GhostNetTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = GhostScheme, typography = GhostTypography, content = content)
}
