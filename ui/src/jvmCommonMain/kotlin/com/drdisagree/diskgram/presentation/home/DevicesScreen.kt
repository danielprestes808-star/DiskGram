package com.drdisagree.diskgram.presentation.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drdisagree.diskgram.core.telegram.TelegramConnectionState
import com.drdisagree.diskgram.presentation.BrandMark
import com.drdisagree.diskgram.presentation.channels.LocalExplorerDriveControls
import com.drdisagree.diskgram.presentation.navigation.LocalBottomBarInset
import com.drdisagree.diskgram.presentation.navigation.Route
import com.drdisagree.diskgram.presentation.settings.SettingsSectionType
import org.koin.compose.viewmodel.koinViewModel
import java.text.DateFormat
import java.util.Date

@Composable
internal fun DevicesScreen(navigate: (Route) -> Unit) {
    val vm = koinViewModel<HomeViewModel>()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val drive = state.activeChannel
    val connection = when {
        state.offline || state.connection == TelegramConnectionState.WAITING_FOR_NETWORK -> "Sem conexão"
        state.connection == TelegramConnectionState.READY -> "Conectado ao Telegram"
        state.connection == TelegramConnectionState.UPDATING -> "Atualizando"
        else -> "Conectando…"
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, LocalBottomBarInset.current + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrandMark(Modifier.size(32.dp))
                Text("Dispositivos", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton({ navigate(Route.Settings) }) { Text("Ajustes") }
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Este dispositivo · $connection", style = MaterialTheme.typography.labelLarge)
                    Text(drive?.displayName ?: "Selecione uma unidade", style = MaterialTheme.typography.titleLarge)
                    if (drive != null) {
                        Text("${state.backedUpCount} com backup · ${state.pendingCount} pendentes · ${state.failedCount} falhas")
                        Text(if (state.autoBackupEnabled) "Backup automático ativo" else "Backup automático desativado")
                        state.lastBackupAt?.let { Text("Último backup em " + DateFormat.getDateTimeInstance().format(Date(it))) }
                    }
                    Button({ navigate(Route.Channels) }) { Text("Gerenciar unidades") }
                    if (drive != null) LocalExplorerDriveControls.current()
                }
            }
        }
        item {
            Text("Sincronização", style = MaterialTheme.typography.titleLarge)
            if (drive != null) {
                Text("${drive.activeBackupFolders.size} pastas ativas · ${drive.pausedBackupFolders.size} pausadas")
                Text("${state.activeTransferCount} transferências em andamento")
            }
        }
        listOf(
            "Pastas e backup automático" to Route.SettingsSection(SettingsSectionType.BACKUP.name),
            "Transferências" to Route.Transfers,
            "Novidades de todos os dispositivos" to Route.Arrivals,
            "Disponíveis offline" to Route.Offline(),
            "Sincronização de canais" to Route.ChannelSync,
            "Registro de sincronização" to Route.SyncLogs,
            "Armazenamento e cache" to Route.SettingsSection(SettingsSectionType.STORAGE.name)
        ).forEach { (title, route) ->
            item {
                Card(onClick = { navigate(route) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("›", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
