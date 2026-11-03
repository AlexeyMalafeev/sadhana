package sadhana.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Palette {
    val bg = Color(0xFF14121A)
    val surface = Color(0xFF1E1B26)
    val surfaceHigh = Color(0xFF2A2634)
    val gold = Color(0xFFD9A55B)
    val goldDim = Color(0xFF8C6B3E)
    val lavender = Color(0xFF8E7CC3)
    val text = Color(0xFFECE6F0)
    val textDim = Color(0xFFA9A1B5)
    val danger = Color(0xFFE08A7A)
}

private val colors = darkColorScheme(
    primary = Palette.gold,
    onPrimary = Color(0xFF241A0C),
    secondary = Palette.lavender,
    onSecondary = Color.White,
    background = Palette.bg,
    onBackground = Palette.text,
    surface = Palette.surface,
    onSurface = Palette.text,
    surfaceVariant = Palette.surfaceHigh,
    onSurfaceVariant = Palette.textDim,
    surfaceContainer = Palette.surface,
    surfaceContainerHigh = Palette.surfaceHigh,
    surfaceContainerHighest = Palette.surfaceHigh,
    secondaryContainer = Color(0xFF3B3250),
    onSecondaryContainer = Palette.text,
    outline = Color(0xFF4A4458),
    outlineVariant = Color(0xFF3A3546),
    error = Palette.danger,
)

private val serif = FontFamily.Serif

private val typography = Typography().let { t ->
    t.copy(
        displaySmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 34.sp, letterSpacing = 0.5.sp),
        headlineMedium = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 28.sp),
        headlineSmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 24.sp),
        titleLarge = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 22.sp),
    )
}

@Composable
fun SadhanaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
