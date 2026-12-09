package com.drdisagree.diskgram.desktop.ui

import androidx.compose.runtime.Composable
import com.drdisagree.diskgram.presentation.platform.PlatformScreens

object DesktopPlatformScreens : PlatformScreens {

    @Composable
    override fun Preview(onBack: () -> Unit, onEditNote: (String, String) -> Unit) {
        DesktopPreviewScreen(onBack = onBack)
    }
}
