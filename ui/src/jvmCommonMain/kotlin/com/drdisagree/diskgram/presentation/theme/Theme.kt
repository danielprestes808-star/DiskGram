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
    primary = Color(0xFF18DCE7),
    onPrimary = Color(0xFF00363C),
    primaryContainer = Color(0xFF102A35),
    onPrimaryContainer = Color(0xFF9CF0F5),
    secondary = Color(0xFF35EFA0),
    onSecondary = Color(0xFF003821),
    secondaryContainer = Color(0xFF12352A),
    onSecondaryContainer = Color(0xFF9BF0C8),
    background = Color(0xFF080D14),
    onBackground = Color(0xFFEAF4FF),
    surface = Color(0xFF0E1723),
    onSurface = Color(0xFFEAF4FF),
    surfaceVariant = Color(0xFF182536),
    onSurfaceVariant = Color(0xFF91A7C0),
    surfaceContainerLowest = Color(0xFF080D14),
    surfaceContainerLow = Color(0xFF0B121B),
    surfaceContainer = Color(0xFF0E1723),
    surfaceContainerHigh = Color(0xFF111C2B),
    surfaceContainerHighest = Color(0xFF152235),
    outline = Color(0xFF33465A),
    outlineVariant = Color(0xFF1D2B3D),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)
