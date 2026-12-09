package com.drdisagree.diskgram.presentation.platform

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import com.drdisagree.diskgram.presentation.components.FocusRingHost
import com.drdisagree.diskgram.presentation.components.LocalAppHasFocus
import com.drdisagree.diskgram.presentation.components.LocalFocusRing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvideTvFocus(content: @Composable () -> Unit) {
    if (!rememberIsTv()) {
        content()
        return
    }
    val appHasFocus = remember { mutableStateOf(false) }
    CompositionLocalProvider(
        LocalRippleConfiguration provides RippleConfiguration(rippleAlpha = TvRippleAlpha),
        LocalFocusRing provides true,
        LocalAppHasFocus provides appHasFocus
    ) {
        FocusRingHost(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { appHasFocus.value = it.hasFocus }
        ) {
            content()
        }
    }
}

@Composable
fun rememberIsTv(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }
}

private val TvRippleAlpha = RippleAlpha(
    draggedAlpha = 0.16f,
    focusedAlpha = 0.24f,
    hoveredAlpha = 0.08f,
    pressedAlpha = 0.24f
)
