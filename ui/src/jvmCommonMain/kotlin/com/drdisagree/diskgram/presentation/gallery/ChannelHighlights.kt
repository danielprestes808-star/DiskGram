package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.drdisagree.diskgram.data.repository.*
import com.drdisagree.diskgram.domain.model.DriveFile
import com.drdisagree.diskgram.domain.model.UserPreferences
import com.drdisagree.diskgram.domain.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import org.koin.compose.koinInject

@Composable
internal fun ChannelHighlights() {
    val service = koinInject<ChannelBackups>()
    val prefs by koinInject<SettingsRepository>().preferences.collectAsStateWithLifecycle(UserPreferences())
    val drive = prefs.storageChatId ?: return
    val options by remember(drive) { service.options(drive).catch { } }.collectAsStateWithLifecycle(null)
    val config = options ?: return
    if (!config.showHome) return
    val selected by remember(drive) { service.observeSelected(drive).catch { } }.collectAsStateWithLifecycle(emptyList())
    val names = selected.filter { it.enabled }.associate { it.id to it.title }
    if (names.isEmpty()) return
    val status by service.status.collectAsStateWithLifecycle()
    val revision by service.revision.collectAsStateWithLifecycle()
    val open = LocalOpenChannel.current
    var shelf by remember(drive) { mutableStateOf(Shelf.ALL) }
    var channel by remember(drive) { mutableStateOf<Long?>(null) }
    var rows by remember(drive) { mutableStateOf(emptyList<ChannelEntry>()) }
    LaunchedEffect(names, status.busy, revision, shelf, channel) {
        try {
            val page = service.entries(drive, channel, "", "", 0, MediaFilter(shelf))
            rows = page.take(16)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { rows = emptyList() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (status.busy && status.drive == drive) "Atualizando canais…" else "Seus canais", style = MaterialTheme.typography.titleLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf(Shelf.ALL to "Recentes", Shelf.RESUME to "Continuar assistindo", Shelf.LATER to "Ver depois",
                Shelf.FAVORITES to "Favoritos")) { (type, title) ->
                FilterChip(channel == null && shelf == type, { channel = null; shelf = type }, { Text(title) })
            }
            items(config.pinned.filter { it in names }) { id ->
                val cover = config.covers[id]
                val thumb by produceState<ByteArray?>(null, cover, revision, config.blur) {
                    value = if (cover != null && !config.blur) service.cover(drive, id, cover) else null
                }
                FilterChip(channel == id, { channel = id; shelf = Shelf.ALL }, { Text(names.getValue(id)) },
                    leadingIcon = { if (thumb != null) AsyncImage(thumb, null, Modifier.size(24.dp)) else Text("★") })
            }
        }
        if (rows.isEmpty()) Text("Sem mídias nesta seleção.", style = MaterialTheme.typography.bodySmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows) { item ->
                MediaTile(item, names[item.chat].orEmpty(), config.blur, Modifier.width(116.dp)) { open(rows, item) }
            }
        }
    }
}

@Composable
internal fun GlobalResults(query: String, onFile: (String) -> Unit) {
    val service = koinInject<ChannelBackups>()
    val files = koinInject<FileRepository>()
    val repository = koinInject<ChannelRepository>()
    val units by remember { repository.observeChannels() }.collectAsStateWithLifecycle(emptyList())
    val names = units.associate { it.chatId to it.displayName }
    val open = LocalOpenChannel.current
    var media by remember(query) { mutableStateOf(emptyList<ChannelEntry>()) }
    var matches by remember(query) { mutableStateOf(emptyList<DriveFile>()) }
    var error by remember(query) { mutableStateOf(false) }
    val revision by service.revision.collectAsStateWithLifecycle()
    LaunchedEffect(query, names, revision) {
        delay(300)
        try {
            matches = files.searchUnits(units.filterNot { it.isActive }.map { it.chatId }, query)
            media = service.globalSearch(query)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    if (error) Text("Busca parcial nas outras unidades.", Modifier.padding(horizontal = 12.dp))
    if (matches.isEmpty() && media.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(matches) { file ->
            AssistChip({ onFile(file.id) }, { Text("${names[file.chatId]} · ${file.name}", maxLines = 1) })
        }
        items(media) { item ->
            AssistChip({ open(media, item) }, { Text("Canais · ${item.name}", maxLines = 1) })
        }
    }
}
