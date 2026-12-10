package com.drdisagree.diskgram.presentation.navigation

import org.jetbrains.compose.resources.StringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.ui.graphics.vector.ImageVector
import com.drdisagree.diskgram.resources.Res
import com.drdisagree.diskgram.resources.nav_files
import com.drdisagree.diskgram.resources.nav_gallery
import com.drdisagree.diskgram.resources.nav_home
import com.drdisagree.diskgram.resources.nav_log
import com.drdisagree.diskgram.resources.nav_options
import com.drdisagree.diskgram.resources.nav_sync
import com.drdisagree.diskgram.resources.nav_synced_channels
import com.drdisagree.diskgram.resources.nav_unit

enum class TopLevelDestination(
    val route: Route,
    val labelRes: StringResource,
    val icon: ImageVector,
    val selectedIcon: ImageVector
) {
    HOME(Route.Home, Res.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home),
    FILES(
        Route.Files(),
        Res.string.nav_files,
        Icons.AutoMirrored.Outlined.InsertDriveFile,
        Icons.AutoMirrored.Filled.InsertDriveFile
    ),
    GALLERY(Route.Gallery, Res.string.nav_gallery, Icons.Outlined.Photo, Icons.Filled.Photo),
    UNIT(Route.Home, Res.string.nav_unit, Icons.Outlined.Home, Icons.Filled.Home),
    SYNC(
        Route.Files(),
        Res.string.nav_sync,
        Icons.Outlined.Sync,
        Icons.Filled.Sync
    ),
    CHANNELS(
        Route.Channels,
        Res.string.nav_synced_channels,
        Icons.Outlined.CloudQueue,
        Icons.Filled.CloudQueue
    ),
    OPTIONS(Route.Settings, Res.string.nav_options, Icons.Outlined.Settings, Icons.Filled.Settings),
    LOG(Route.Transfers, Res.string.nav_log, Icons.Outlined.History, Icons.Filled.History),
    SETTINGS(Route.Settings, Res.string.nav_options, Icons.Outlined.Settings, Icons.Filled.Settings);

    companion object {
        val mobileEntries = listOf(HOME, FILES, GALLERY, SETTINGS)
        val desktopEntries = listOf(UNIT, SYNC, CHANNELS, LOG, OPTIONS)
    }
}
