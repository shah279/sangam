package com.sangam.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sangam.res.Res
import com.sangam.res.anek_latin_bold
import com.sangam.res.anek_latin_medium
import com.sangam.res.anek_latin_regular
import com.sangam.res.anek_latin_semibold
import org.jetbrains.compose.resources.Font

/** [up] and [down] mean gain and loss only; [marigold] marks buy calls and main actions. */
@Immutable
class SangamPalette(
    val ground: Color, val surface: Color, val raised: Color,
    val ink: Color, val muted: Color, val line: Color,
    val river: Color, val marigold: Color, val onMarigold: Color,
    val up: Color, val down: Color, val neutral: Color,
)

private val Dark = SangamPalette(
    ground = Color(0xFF0E1A24), surface = Color(0xFF172833), raised = Color(0xFF20343F),
    ink = Color(0xFFF1F6F8), muted = Color(0xFFA3B5C0), line = Color(0xFF2A404C),
    river = Color(0xFF7CBCE0), marigold = Color(0xFFF5B53F), onMarigold = Color(0xFF231600),
    up = Color(0xFF62D097), down = Color(0xFFFF9079), neutral = Color(0xFF8398A4),
)

private val Light = SangamPalette(
    ground = Color(0xFFEEF3F6), surface = Color(0xFFFFFFFF), raised = Color(0xFFDFE8ED),
    ink = Color(0xFF0F212C), muted = Color(0xFF4B606D), line = Color(0xFFD3DEE5),
    river = Color(0xFF1C6894), marigold = Color(0xFFF5B53F), onMarigold = Color(0xFF231600),
    up = Color(0xFF0D7447), down = Color(0xFFB23319), neutral = Color(0xFF64798A),
)

private val LocalPalette = staticCompositionLocalOf { Dark }

object SangamTheme {
    val colors: SangamPalette
        @Composable @ReadOnlyComposable get() = LocalPalette.current
}

@Composable
fun SangamTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) Dark else Light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.marigold, onPrimary = c.onMarigold,
        secondary = c.river, secondaryContainer = c.raised, onSecondaryContainer = c.ink,
        background = c.ground, onBackground = c.ink,
        surface = c.ground, onSurface = c.ink, onSurfaceVariant = c.muted,
        surfaceContainerLow = c.surface, surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.raised,
        inverseSurface = c.ink, inverseOnSurface = c.ground, inversePrimary = if (dark) Light.river else Dark.marigold,
        outline = c.neutral, outlineVariant = c.line, error = c.down,
    )
    CompositionLocalProvider(LocalPalette provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography(), content = content)
    }
}

@Composable
private fun typography(): Typography {
    val anek = FontFamily(
        Font(Res.font.anek_latin_regular, FontWeight.Normal),
        Font(Res.font.anek_latin_medium, FontWeight.Medium),
        Font(Res.font.anek_latin_semibold, FontWeight.SemiBold),
        Font(Res.font.anek_latin_bold, FontWeight.Bold),
    )
    fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = anek, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)
    return Typography(
        headlineLarge = style(30, 34, FontWeight.Bold),
        headlineMedium = style(26, 30, FontWeight.Bold),
        headlineSmall = style(24, 28, FontWeight.Bold),
        titleLarge = style(19, 25, FontWeight.SemiBold),
        titleMedium = style(17, 23, FontWeight.SemiBold),
        titleSmall = style(16, 22, FontWeight.SemiBold),
        bodyLarge = style(16, 23),
        bodyMedium = style(15, 21),
        bodySmall = style(14, 19),
        labelLarge = style(16, 22, FontWeight.SemiBold),
        labelMedium = style(14, 19, FontWeight.Medium),
        labelSmall = style(13, 17, FontWeight.Medium),
    )
}
