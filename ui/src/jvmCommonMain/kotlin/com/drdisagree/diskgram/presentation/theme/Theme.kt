package com.drdisagree.diskgram.presentation.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.drdisagree.diskgram.domain.model.ThemeColor
import com.drdisagree.diskgram.domain.model.ThemeStyle
import com.drdisagree.diskgram.presentation.platform.LocalPlatformCapabilities
import com.materialkolor.rememberDynamicColorScheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiskGramTheme(
    darkTheme: Boolean = systemDarkTheme(),
    themeColor: ThemeColor? = null,
    themeStyle: ThemeStyle = ThemeStyle.VIBRANT,
    content: @Composable () -> Unit
) {
    val useSystem = themeColor == null || themeColor == ThemeColor.AUTO
    val useDesktopDarkPalette =
        LocalPlatformCapabilities.current.supportsStartWithComputer && darkTheme && useSystem
    val colorScheme = when {
        useDesktopDarkPalette -> DiskGramDesktopDarkPalette
        useSystem -> platformColorScheme(darkTheme)
            ?: rememberDynamicColorScheme(
                seedColor = (themeColor ?: ThemeColor.BLUE).seedColor,
                isDark = darkTheme,
                style = themeStyle.paletteStyle
            )

        else -> rememberDynamicColorScheme(
            seedColor = themeColor.seedColor,
            isDark = darkTheme,
            style = themeStyle.paletteStyle
        )
    }

    PlatformThemeSideEffects(darkTheme)

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = DiskGramTypography,
        shapes = DiskGramShapes,
        content = content
    )
}

private val DiskGramDesktopDarkPalette = darkColorScheme(
    primary = Color(0xFF43C7E8),
    onPrimary = Color(0xFF08131C),
    primaryContainer = Color(0xFF1A3A4A),
    onPrimaryContainer = Color(0xFFB2EAF5),
    secondary = Color(0xFF172E3D),
    onSecondary = Color(0xFFB2EAF5),
    secondaryContainer = Color(0xFF172E3D),
    onSecondaryContainer = Color(0xFFA8E7F5),
    background = Color(0xFF0B111A),
    onBackground = Color(0xFFE1EBF4),
    surface = Color(0xFF151F2B),
    onSurface = Color(0xFFE1EBF4),
    surfaceVariant = Color(0xFF1C2A3A),
    onSurfaceVariant = Color(0xFF8A9AAA),
    surfaceContainerLowest = Color(0xFF0B111A),
    surfaceContainerLow = Color(0xFF151F2B),
    surfaceContainer = Color(0xFF151F2B),
    surfaceContainerHigh = Color(0xFF1D2E3F),
    surfaceContainerHighest = Color(0xFF243446),
    outline = Color(0xFF273645),
    outlineVariant = Color(0xFF16212C),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)
