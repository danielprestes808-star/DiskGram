package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.drdisagree.diskgram.data.repository.*
import com.drdisagree.diskgram.domain.model.UserPreferences
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.presentation.navigation.LocalBottomBarInset
import org.koin.compose.koinInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch

@Composable
internal fun ChannelLibrary(select: (GalleryOrigin) -> Unit, service: ChannelBackups = koinInject(),
    settings: SettingsRepository = koinInject()) {
    val prefs by settings.preferences.collectAsStateWithLifecycle(UserPreferences())
    val status by service.status.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = LocalBottomBarInset.current)) {
        MediaOriginSelector(GalleryOrigin.CHANNELS, select)
        val drive = prefs.storageChatId
        if (drive == null) {
            Text("Escolha uma unidade para carregar o perfil de sincronização.")
            return@Column
        }
        key(drive) {
            var error by remember { mutableStateOf("") }
            val sources by remember { service.observeSelected(drive).catch { error = "Falha ao carregar canais" } }
                .collectAsStateWithLifecycle(emptyList())
            val names = sources.filter { it.enabled }.associate { it.id to it.title }
            var channel by remember { mutableStateOf<Long?>(null) }
            var kind by remember { mutableStateOf("") }
            var query by remember { mutableStateOf("") }
            var offset by remember { mutableIntStateOf(0) }
            var rows by remember { mutableStateOf(emptyList<ChannelEntry>()) }
            LaunchedEffect(names, channel, kind, query, offset, status.busy, status.copied / 100) {
                try {
                    rows = service.entries(drive, channel, kind, query, offset)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { rows = emptyList(); error = "Falha ao consultar catálogo" }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(channel == null, { channel = null; offset = 0 }, { Text("Todos os canais") })
                names.forEach { (id, title) ->
                    FilterChip(channel == id, { channel = id; offset = 0 }, { Text(title) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("" to "Tudo", ChannelKind.IMAGE to "Fotos", ChannelKind.VIDEO to "Vídeos",
                    ChannelKind.AUDIO to "Áudios", ChannelKind.GIF to "GIFs", ChannelKind.FILE to "Arquivos").forEach { (value, label) ->
                    FilterChip(kind == value, { kind = value; offset = 0 }, { Text(label) })
                }
                TextButton({ service.syncNow(drive) }, enabled = names.isNotEmpty() && !status.busy) { Text("Atualizar") }
            }
            OutlinedTextField(query, { query = it; offset = 0 }, Modifier.fillMaxWidth(),
                label = { Text("Buscar por nome de arquivo") }, singleLine = true)
            if (error.isNotEmpty()) Text(error)
            if (status.busy && status.drive == drive) Text(status.text)
            if (rows.isEmpty()) Text(if (names.isEmpty()) "Selecione canais em Sincronização."
                else "Nenhuma mídia encontrada. Use Atualizar para indexar o histórico.", Modifier.padding(16.dp))
            key(channel, kind, query, offset) {
                LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.weight(1f)) {
                    items(rows.take(60).filter { it.chat in names }) { entry ->
                        Card(onClick = {
                            val id = -entry.chat - 1000000000000L
                            val link = if (id > 0) "https://t.me/c/$id/${entry.message shr 20}"
                                else "tg://openmessage?chat_id=${-entry.chat}&message_id=${entry.message shr 20}"
                            runCatching { uri.openUri(link) }.onFailure { error = "Não foi possível abrir no Telegram" }
                        }, modifier = Modifier.padding(5.dp)) {
                            if (entry.thumb != null) AsyncImage(entry.thumb, null, Modifier.fillMaxWidth().height(100.dp))
                            Text(entry.name.ifBlank { entry.mime }, Modifier.padding(8.dp), maxLines = 2)
                            Text(names[entry.chat].orEmpty(), Modifier.padding(8.dp), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Row {
                TextButton({ offset -= 60 }, enabled = offset > 0) { Text("Anterior") }
                TextButton({ offset += 60 }, enabled = rows.size > 60) { Text("Próxima") }
            }
        }
    }
}
