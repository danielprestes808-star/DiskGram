package com.drdisagree.diskgram.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.drdisagree.diskgram.domain.model.LauncherIcon
import com.drdisagree.diskgram.presentation.platform.LauncherIconOptions
import com.drdisagree.diskgram.resources.Res
import com.drdisagree.diskgram.resources.settings_app_icon_note_desktop
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource

object DesktopLauncherIconOptions : LauncherIconOptions {

    override val icons: List<LauncherIcon> = DesktopLauncherIcons

    override val note: StringResource = Res.string.settings_app_icon_note_desktop

    @Composable
    override fun Preview(icon: LauncherIcon, modifier: Modifier) {
        Image(
            painter = painterResource(icon.drawable),
            contentDescription = null,
            modifier = modifier
        )
    }
}
