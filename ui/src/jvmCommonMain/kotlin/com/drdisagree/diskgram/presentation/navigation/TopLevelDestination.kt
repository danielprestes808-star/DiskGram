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
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Delete
import com.drdisagree.diskgram.resources.home_status_offline
import com.drdisagree.diskgram.resources.trash
import com.drdisagree.diskgram.resources.Res
import com.drdisagree.diskgram.resources.nav_files
import com.drdisagree.diskgram.resources.nav_gallery
import com.drdisagree.diskgram.resources.nav_devices
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.outlined.Devices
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
    DEVICES(Route.Devices, Res.string.nav_devices, Icons.Outlined.CloudQueue, Icons.Filled.CloudQueue),
    GALLERY(Route.Gallery, Res.string.nav_gallery, Icons.Outlined.Photo, Icons.Filled.Photo),
    UNIT(Route.Home, Res.string.nav_unit, Icons.Outlined.Home, Icons.Filled.Home),
    SYNC(
        Route.ChannelSync,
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
    OFFLINE(Route.Offline(), Res.string.home_status_offline, Icons.Outlined.OfflinePin, Icons.Filled.OfflinePin),
    TRASH(Route.Trash, Res.string.trash, Icons.Outlined.Delete, Icons.Filled.Delete),
    OPTIONS(Route.Settings, Res.string.nav_options, Icons.Outlined.Settings, Icons.Filled.Settings),
    LOG(Route.SyncLogs, Res.string.nav_log, Icons.Outlined.History, Icons.Filled.History),
    SETTINGS(Route.Settings, Res.string.nav_options, Icons.Outlined.Settings, Icons.Filled.Settings);

    companion object {
        val mobileEntries = listOf(HOME, FILES, GALLERY, SYNC, DEVICES)
        val desktopEntries = listOf(HOME, FILES, GALLERY, SYNC, DEVICES, OFFLINE, TRASH, LOG, OPTIONS)
    }
}
