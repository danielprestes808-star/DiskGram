package com.drdisagree.diskgram.presentation.channels

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

val LocalExplorerDriveControls = staticCompositionLocalOf<@Composable () -> Unit> { {} }

@Composable
internal fun ChannelBackupDialog(drive: Long, dismiss: () -> Unit) {
    var logs by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 840.dp).fillMaxWidth().fillMaxHeight(0.9f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp)) {
                Text("Sincronização de canais", style = MaterialTheme.typography.titleLarge)
                ChannelSyncTabs(logs, { logs = false }, { logs = true })
                Box(Modifier.weight(1f)) {
                    if (logs) ChannelSyncLogsPanel(drive) else ChannelSyncPanel(drive)
                }
                TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { Text("Fechar") }
            }
        }
    }
}