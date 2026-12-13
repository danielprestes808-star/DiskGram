package com.drdisagree.diskgram.presentation.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.drdisagree.diskgram.domain.model.ThemeColor
import com.drdisagree.diskgram.domain.model.ThemeStyle
import androidx.compose.material3.lightColorScheme
import com.materialkolor.rememberDynamicColorScheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiskGramTheme(
    darkTheme: Boolean = systemDarkTheme(),
    themeColor: ThemeColor? = null,
    themeStyle: ThemeStyle = ThemeStyle.VIBRANT,
    amoled: Boolean = false,
    content: @Composable () -> Unit
) {
    val base = when {
        (themeColor == null || themeColor == ThemeColor.BLUE) && themeStyle == ThemeStyle.VIBRANT ->
            if (darkTheme) DiskGramDark else DiskGramLight
        themeColor == ThemeColor.AUTO -> platformColorScheme(darkTheme)
            ?: rememberDynamicColorScheme(
                seedColor = ThemeColor.BLUE.seedColor,
                isDark = darkTheme,
                style = themeStyle.paletteStyle
            )

        else -> rememberDynamicColorScheme(
            seedColor = (themeColor ?: ThemeColor.BLUE).seedColor,
            isDark = darkTheme,
            style = themeStyle.paletteStyle
        )
    }

    val colorScheme = if (amoled) base.copy(
        background = Color.Black, surface = Color.Black,
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF090E18)
    ) else base

    PlatformThemeSideEffects(darkTheme)

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = DiskGramTypography,
        shapes = DiskGramShapes,
        content = content
    )
}

private val DiskGramDark = darkColorScheme(
    primary = Color(0xFF80B2FF), onPrimary = Color(0xFF002D66),
    primaryContainer = Color(0xFF164996), onPrimaryContainer = Color.White,
    secondary = Color(0xFF58E5C2), onSecondary = Color(0xFF00382E),
    secondaryContainer = Color(0xFF193660), onSecondaryContainer = Color(0xFFD5E6FF),
    tertiary = Color(0xFF58E5C2), onTertiary = Color(0xFF00382E),
    background = Color(0xFF090E18), onBackground = Color(0xFFF4F7FC),
    surface = Color(0xFF090E18), onSurface = Color(0xFFF4F7FC),
    surfaceVariant = Color(0xFF19263B), onSurfaceVariant = Color(0xFFBBC8DC),
    surfaceContainerLowest = Color(0xFF060A11), surfaceContainerLow = Color(0xFF0F1726),
    surfaceContainer = Color(0xFF111B2C), surfaceContainerHigh = Color(0xFF19263B),
    surfaceContainerHighest = Color(0xFF23324A), surfaceTint = Color(0xFF4285FF),
    outline = Color(0xFF8798B3), outlineVariant = Color(0xFF30405A)
)

private val DiskGramLight = lightColorScheme(
    primary = Color(0xFF145AC6), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE9FF), onPrimaryContainer = Color(0xFF052B66),
    secondary = Color(0xFF006957), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE9FF), onSecondaryContainer = Color(0xFF083678),
    tertiary = Color(0xFF006957), onTertiary = Color.White,
    background = Color(0xFFF4F7FC), onBackground = Color(0xFF090E18),
    surface = Color(0xFFF4F7FC), onSurface = Color(0xFF090E18),
    surfaceVariant = Color(0xFFE3ECFA), onSurfaceVariant = Color(0xFF43516A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEBF1FB), surfaceContainerHigh = Color(0xFFE3ECFA),
    surfaceContainerHighest = Color(0xFFDCE6F5), surfaceTint = Color(0xFF4285FF),
    outline = Color(0xFF687893), outlineVariant = Color(0xFFCBD6E6)
)
