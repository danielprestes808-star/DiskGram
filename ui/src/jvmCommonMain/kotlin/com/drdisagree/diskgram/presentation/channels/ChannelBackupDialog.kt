package com.drdisagree.diskgram.presentation.channels

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.drdisagree.diskgram.core.telegram.BackupChannel
import com.drdisagree.diskgram.data.repository.ChannelBackups
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

val LocalExplorerDriveControls = staticCompositionLocalOf<@Composable () -> Unit> { {} }

@Composable
internal fun ChannelBackupDialog(drive: Long, dismiss: () -> Unit, backups: ChannelBackups = koinInject()) {
    var channels by remember(drive) { mutableStateOf(emptyList<BackupChannel>()) }
    var selected by remember(drive) { mutableStateOf(emptySet<Long>()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val status by backups.status.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(drive, reload) {
        loading = true
        error = ""
        try {
            val subscriptions = backups.selected(drive).filter { it.enabled }
            selected = subscriptions.map { it.id }.toSet()
            val available = backups.choices(drive)
            val missing = subscriptions.filter { sub -> available.none { it.id == sub.id } }
            channels = available + missing.map { BackupChannel(it.id, it.title + " · indisponível", true) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message.orEmpty() }
        finally { loading = false }
    }

    val selectableChannels = remember(channels) { channels.filter { !it.protectedContent } }
    val allSelected = selectableChannels.isNotEmpty() && selectableChannels.all { it.id in selected }

    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Column {
                Text("Backup de canais")
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }) {
                        Text("Canais", style = MaterialTheme.typography.labelLarge)
                    }
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }) {
                        Text("Sincronizar", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        text = {
            if (selectedTab == 0) {
                // ── TAB 1: Seleção de canais ──────────────────────────────
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Selecione canais para backup automático de fotos e vídeos via Telegram.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            Modifier.toggleable(
                                value = allSelected,
                                enabled = !loading && selectableChannels.isNotEmpty(),
                                role = Role.Checkbox,
                                onValueChange = { newValue ->
                                    scope.launch {
                                        val targetIds = if (newValue) selectableChannels.map { it.id }.toSet() else emptySet()
                                        val toSelect = targetIds - selected
                                        val toDeselect = selected - targetIds
                                        toDeselect.forEach { id ->
                                            val ch = channels.find { it.id == id }
                                            if (ch != null) runCatching { backups.select(drive, ch, false) }
                                        }
                                        toSelect.forEach { id ->
                                            val ch = channels.find { it.id == id }
                                            if (ch != null) runCatching { backups.select(drive, ch, true) }
                                        }
                                        selected = targetIds
                                    }
                                }
                            ).padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = allSelected,
                                onCheckedChange = null,
                                enabled = !loading && selectableChannels.isNotEmpty()
                            )
                            Text("Selecionar todos", Modifier.padding(start = 4.dp))
                        }
                        Text(
                            "${selected.size} selecionado(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedTextField(query, { query = it }, label = { Text("Buscar canal") }, singleLine = true)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (error.isNotEmpty()) {
                        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { reload++ }) { Text("Tentar novamente") }
                    }
                    val homonyms = remember(channels) { channels.groupingBy { it.title.lowercase() }.eachCount() }
                    LazyColumn(
                        Modifier.fillMaxWidth().height(200.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(
                            channels.filter { it.title.contains(query, true) || it.id.toString().contains(query) },
                            key = { it.id }
                        ) { channel ->
                            val checked = channel.id in selected
                            Row(
                                Modifier.fillMaxWidth().toggleable(
                                    checked,
                                    enabled = checked || !channel.protectedContent,
                                    role = Role.Checkbox,
                                    onValueChange = { enabled ->
                                        scope.launch {
                                            try {
                                                backups.select(drive, channel, enabled)
                                                selected = if (enabled) selected + channel.id else selected - channel.id
                                            } catch (e: CancellationException) { throw e }
                                            catch (e: Exception) { error = e.message.orEmpty() }
                                        }
                                    }
                                ).padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked, null, enabled = !channel.protectedContent)
                                val label = buildString {
                                    val title = channel.title.ifEmpty { channel.id.toString() }
                                    append(title)
                                    if (channel.title.isEmpty() || (homonyms[channel.title.lowercase()] ?: 0) > 1) append(" (${channel.id})")
                                    if (channel.protectedContent && !title.endsWith(" · indisponível")) append(" · protegido")
                                }
                                Text(
                                    label,
                                    Modifier.padding(start = 8.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (!loading && channels.isEmpty() && error.isEmpty()) Text("Nenhum canal encontrado nesta conta.")
                }
            } else {
                // ── TAB 2: Sincronização ─────────────────────────────────
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (selected.isEmpty()) {
                        Text(
                            "Nenhum canal selecionado. Vá para a aba \"Canais\" para selecionar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Canais selecionados: ${selected.size}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Fotos e vídeos serão copiados para tópicos com o mesmo nome no Telegram.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (status.text.isNotEmpty()) {
                            Text(
                                status.text,
                                color = if (status.busy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (selectedTab == 1 && selected.isNotEmpty()) {
                Button(
                    onClick = {
                        dismiss()
                        backups.syncNow(drive)
                    },
                    enabled = !status.busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(if (status.busy) "Sincronizando…" else "Sincronizar agora")
                }
            } else {
                TextButton(onClick = dismiss) { Text("Fechar") }
            }
        },
        dismissButton = {
            if (selectedTab == 0 && selected.isNotEmpty()) {
                TextButton(onClick = { selectedTab = 1 }) { Text("Sincronizar →") }
            } else if (selectedTab == 1) {
                TextButton(onClick = dismiss) { Text("Cancelar") }
            }
        }
    )
}
