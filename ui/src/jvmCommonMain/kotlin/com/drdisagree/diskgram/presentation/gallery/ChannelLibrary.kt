package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import com.drdisagree.diskgram.core.telegram.SourceGroup
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.drdisagree.diskgram.data.repository.*
import com.drdisagree.diskgram.domain.model.UserPreferences
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.lazy.LazyColumn
import org.jetbrains.compose.resources.stringResource
import com.drdisagree.diskgram.presentation.navigation.LocalBottomBarInset
import com.drdisagree.diskgram.presentation.platform.LocalPlatformCapabilities
import org.koin.compose.koinInject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val shelves = mapOf(Shelf.ALL to "Todos", Shelf.FAVORITES to "Favoritos", Shelf.LATER to "Ver depois",
    Shelf.RESUME to "Continuar", Shelf.HISTORY to "Histórico", Shelf.DUPLICATES to "Duplicados", Shelf.HIDDEN to "Ocultos")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ChannelLibrary(select: (GalleryOrigin) -> Unit, onArrivals: (() -> Unit)? = null, home: () -> Unit, embedded: Boolean = false, service: ChannelBackups = koinInject(),
    settings: SettingsRepository = koinInject()) {
    val prefs by settings.preferences.collectAsStateWithLifecycle(UserPreferences())
    val status by service.status.collectAsStateWithLifecycle()
    val revision by service.revision.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    Column(if (embedded) Modifier.fillMaxSize() else Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = LocalBottomBarInset.current)) {
        val drive = prefs.storageChatId
        if (drive == null) {
            if (!embedded) MediaOriginSelector(GalleryOrigin.CHANNELS, onArrivals, home, select)
            Text("Escolha uma unidade para carregar o perfil de sincronização.")
            return@Column
        }
        key(drive) {
            var error by remember { mutableStateOf("") }
            val sources by remember { service.observeSelected(drive).catch { error = "Falha ao carregar canais" } }
                .collectAsStateWithLifecycle(emptyList())
            val options by remember { service.options(drive).catch { error = "Falha ao carregar preferências" } }.collectAsStateWithLifecycle(LibraryOptions())
            var group by remember(drive) { mutableStateOf<SourceGroup?>(null) }
            val names = remember(sources, options.pinned, group) {
                sources.filter { it.enabled && (group == null || it.group == group) }.sortedByDescending { it.id in options.pinned }.associate { it.id to it.title }
            }
            var channel by remember { mutableStateOf<Long?>(null) }
            var kind by remember { mutableStateOf("") }
            var query by remember { mutableStateOf("") }
            var filter by remember { mutableStateOf(MediaFilter()) }
            var showFilters by remember { mutableStateOf(false) }
            var pin by remember { mutableStateOf(false) }
            var rows by remember { mutableStateOf(emptyList<ChannelEntry>()) }
            var more by remember { mutableStateOf(false) }
            var loading by remember { mutableStateOf(false) }
            val grid = rememberLazyGridState()
            fun configure(transform: (LibraryOptions) -> LibraryOptions) {
                scope.launch { service.configure(drive, transform) }
            }
            LaunchedEffect(service, filter.shelf) {
                service.edited.collect { item ->
                    rows = rows.mapNotNull {
                        if (it.scope != item.scope || it.chat != item.chat || it.message != item.message) it
                        else item.takeIf { value -> value.hidden == (filter.shelf == Shelf.HIDDEN) }
                    }
                }
            }
            if (filter.shelf == Shelf.HIDDEN) {
                androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                    rows = emptyList()
                    filter = filter.copy(shelf = Shelf.ALL)
                }
            }
            val albumRevision by service.albumRevision.collectAsStateWithLifecycle()
            var theater by remember { mutableStateOf(false) }
            val request = listOf(names, group, channel, kind, query, filter, albumRevision)

            // Apply background updates at the top without jumping out of a deep scroll.
            val atTop by remember { derivedStateOf { grid.firstVisibleItemIndex == 0 } }
            var refresh by remember { mutableLongStateOf(0L) }
            LaunchedEffect(revision, status.busy, status.copied / 250, atTop) {
                if (atTop) refresh++
            }
            var lastRequest by remember { mutableStateOf<List<Any?>?>(null) }
            LaunchedEffect(request, refresh) {
                if (lastRequest != request) {
                    lastRequest = request
                    rows = emptyList()
                    grid.scrollToItem(0)
                }
                try {
                    loading = true
                    error = ""
                    if (query.isNotBlank()) delay(250)
                    val first = service.entries(drive, channel, kind, query, 0, filter, group = group)
                    rows = first.take(60)
                    more = first.size > 60
                    loading = false
                    snapshotFlow { grid.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: -1) to it.totalItemsCount } }
                        .collect { (last, total) ->
                            if (more && last >= total - 10 && last >= 0) {
                                val page = service.entries(drive, channel, kind, query, 0, filter, rows.lastOrNull(), group)
                                rows = rows + page.take(60)
                                more = page.size > 60
                            }
                        }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { loading = false; error = "Falha ao consultar o catálogo." }
            }
            if (theater) {
                Cinema(service, drive, channel, group, options.blur, names, revision, status.busy) { theater = false }
            } else {
                var searching by remember { mutableStateOf(false) }
                var albums by remember { mutableStateOf(false) }
                var menu by remember { mutableStateOf(false) }
                var panel by remember { mutableStateOf(false) }
                val kinds = mapOf("" to "Tudo", ChannelKind.IMAGE to "Fotos", ChannelKind.VIDEO to "Vídeos",
                    ChannelKind.AUDIO to "Áudios", ChannelKind.GIF to "GIFs", ChannelKind.FILE to "Arquivos")
                val active = listOfNotNull(channel?.let { names[it] } ?: group?.label,
                    shelves[filter.shelf]?.takeIf { filter.shelf != Shelf.ALL },
                    kinds[kind]?.takeIf { kind.isNotEmpty() },
                    "Avançados".takeIf { filter.copy(shelf = Shelf.ALL) != MediaFilter() })
                fun clearFilters() {
                    channel = null
                    group = null
                    kind = ""
                    filter = MediaFilter()
                    query = ""
                    searching = false
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (searching) {
                        OutlinedTextField(query, { query = it }, Modifier.weight(1f),
                            placeholder = { Text("Nome, legenda ou álbum", maxLines = 1) }, singleLine = true,
                            shape = RoundedCornerShape(18.dp))
                        IconButton({ query = ""; searching = false }) { Icon(Icons.Filled.Close, "Limpar e fechar busca") }
                    } else {
                        Box(Modifier.weight(1f)) {
                            TextButton({ menu = true }) {
                                Text("Catálogo", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Filled.ArrowDropDown, if (embedded) "Opções do catálogo" else "Trocar origem")
                            }
                            DropdownMenu(menu, { menu = false }) {
                                if (!embedded) DropdownMenuItem({ Text("Início da Galeria") }, { menu = false; home() })
                                DropdownMenuItem({ Text("Álbuns por canal") }, { menu = false; albums = true })
                                if (onArrivals != null) DropdownMenuItem({ Text("Novidades") }, { menu = false; onArrivals() })
                                if (!embedded) MediaSourceItems { menu = false; select(it) }
                                HorizontalDivider()
                                DropdownMenuItem({ Text("Atualizar canais") },
                                    { menu = false; service.syncNow(drive) }, enabled = !status.busy && sources.any { it.enabled })
                            }
                        }
                        IconButton({ searching = true }) { Icon(Icons.Filled.Search, "Pesquisar mídias") }
                        TextButton({ theater = true }) { Text("Cinema") }
                        FilledTonalButton({ panel = true }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                            Icon(Icons.Filled.Tune, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Filtros")
                        }
                    }
                }
                if (active.isNotEmpty()) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(active.joinToString(" · "), Modifier.weight(1f), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    TextButton({ clearFilters() }) { Text("Limpar") }
                }
                if (panel) {
                    var find by remember { mutableStateOf("") }
                    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    ModalBottomSheet(onDismissRequest = { panel = false }, sheetState = sheet) {
                        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Filtros", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            TextButton({ clearFilters(); find = "" }) { Text("Limpar") }
                            Button({ panel = false }) { Text("Ver mídias") }
                        }
                        LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(16.dp)) {
                            item {
                                Text("Tipo de mídia", style = MaterialTheme.typography.titleMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    kinds.forEach { (value, label) ->
                                        FilterChip(kind == value, { kind = value }, { Text(label) })
                                    }
                                }
                                Text("Coleção", style = MaterialTheme.typography.titleMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    shelves.forEach { (shelf, label) ->
                                        FilterChip(filter.shelf == shelf, {
                                            if (shelf == Shelf.HIDDEN) { panel = false; pin = true }
                                            else filter = filter.copy(shelf = shelf)
                                        }, { Text(label) })
                                    }
                                }
                                TextButton({ panel = false; showFilters = true }) { Text("Filtros avançados e exibição") }
                                HorizontalDivider()
                                Text("Origem", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(group == null, { group = null; channel = null }, { Text("Todas") })
                                    SourceGroup.entries.forEach { value ->
                                        FilterChip(group == value, { group = value; channel = null }, { Text(value.label) })
                                    }
                                }
                                OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), singleLine = true,
                                    label = { Text("Buscar canal ou grupo") })
                            }
                            val matches = names.filterValues { it.contains(find, true) }
                            if (matches.isEmpty()) item { Text("Nenhuma fonte encontrada.", Modifier.padding(12.dp)) }
                            items(matches.keys.toList(), key = { it }) { id ->
                                val pinned = id in options.pinned
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Row(Modifier.weight(1f).heightIn(min = 52.dp).clickable {
                                        channel = if (channel == id) null else id
                                    }, verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(channel == id, null)
                                        Text(names[id].orEmpty(), Modifier.padding(start = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    TextButton({ configure { it.copy(pinned = if (pinned) it.pinned - id else it.pinned + id) } }) {
                                        Text(if (pinned) "Desafixar" else "Fixar")
                                    }
                                }
                            }
                        }
                    }
                }
                if (!searching && channel == null && sources.any { it.enabled }) {
                    TextButton({ albums = true }, Modifier.padding(horizontal = 8.dp)) {
                        Icon(Icons.Filled.Collections, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Álbuns por canal")
                    }
                }
                if (albums) AlertDialog(onDismissRequest = { albums = false },
                    title = { Text("Álbuns por canal") }, confirmButton = {
                        TextButton({ albums = false }) { Text("Fechar") }
                    }, text = {
                        LazyColumn(Modifier.heightIn(max = 480.dp)) {
                            SourceGroup.entries.forEach { type ->
                                val list = sources.filter { it.enabled && it.group == type }.sortedBy { it.title }
                                if (list.isNotEmpty()) {
                                    item { Text(type.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
                                    items(list, key = { it.id }) { source ->
                                        val cover by produceState<ChannelEntry?>(null, drive, source.id, options.blur) {
                                            if (!options.blur) try {
                                                value = service.entries(drive, source.id, "", "", 0,
                                                    MediaFilter(arrivalLimit = 6)).firstOrNull { it.thumb != null }
                                            } catch (e: CancellationException) { throw e }
                                            catch (_: Exception) { value = null }
                                        }
                                        ListItem(modifier = Modifier.clickable {
                                            clearFilters()
                                            group = type
                                            channel = source.id
                                            albums = false
                                        }, headlineContent = { Text(source.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                            leadingContent = {
                                                if (!options.blur && cover?.thumb != null)
                                                    AsyncImage(cover?.thumb, null, Modifier.size(52.dp), contentScale = ContentScale.Crop)
                                                else Icon(Icons.Filled.Collections, "Álbum")
                                            })
                                    }
                                }
                            }
                            if (sources.none { it.enabled }) item { Text("Nenhum canal selecionado.") }
                        }
                    })
                if (showFilters) LibraryFilters(filter, options, { filter = it }, { configure(it) }) { showFilters = false }
                if (pin) PinDialog(service, drive, { pin = false }) {
                    pin = false
                    filter = filter.copy(shelf = Shelf.HIDDEN)
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                if (loading || status.busy && status.drive == drive) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!loading && rows.isEmpty()) Text(if (names.isEmpty()) "Escolha seus canais na aba Canais."
                    else "Nenhuma mídia encontrada.", Modifier.padding(16.dp))
                val open = LocalOpenChannel.current
                val desktop = LocalPlatformCapabilities.current.supportsStartWithComputer
                var hovered by remember { mutableStateOf<ChannelEntry?>(null) }
                val groups = remember(rows, options.grouping, filter.shelf) {
                    val format = SimpleDateFormat(when (options.grouping) {
                        "Ano" -> "yyyy"
                        "Mês" -> "MMMM yyyy"
                        else -> "dd MMM yyyy"
                    }, Locale.getDefault())
                    rows.groupBy { if (options.grouping == "Sem grupos" || filter.shelf in listOf(Shelf.RESUME, Shelf.HISTORY)) ""
                        else format.format(Date(it.date * 1000)) }
                }
                Row(Modifier.weight(1f)) {
                    LazyVerticalGrid(GridCells.Fixed(options.columns.coerceIn(1, 8)), Modifier.weight(1f).fillMaxHeight()
                        .pointerInput(options.columns) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var zoom = 1f
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.count { it.pressed } > 1) {
                                        zoom *= event.calculateZoom()
                                        event.changes.forEach { it.consume() }
                                        if (zoom > 1.25f || zoom < .8f) {
                                            configure { it.copy(columns = (it.columns + if (zoom > 1) -1 else 1).coerceIn(1, 8)) }
                                            break
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }, state = grid, horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(8.dp)) {
                        groups.forEach { (title, entries) ->
                            if (title.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(title, Modifier.padding(8.dp), style = MaterialTheme.typography.titleSmall)
                            }
                            items(entries, key = { "${it.chat}:${it.message}" }) { entry ->
                                MediaTile(entry, names[entry.chat].orEmpty(), options.blur, Modifier.fillMaxWidth(),
                                    { hovered = it }, { hovered = null; open(rows, entry) })
                            }
                        }
                    }
                    if (desktop && !options.blur) hovered?.takeIf { it in rows }?.let { entry ->
                        Column(Modifier.width(240.dp).padding(12.dp)) {
                            key(entry.chat, entry.message) {
                                var preview by remember { mutableStateOf<ChannelPlayback?>(null) }
                                val playing = LocalViewing.current
                                LaunchedEffect(options.hoverVideo, playing) {
                                    preview = null
                                    if (options.hoverVideo && !playing && entry.kind == ChannelKind.VIDEO) {
                                        delay(850)
                                        try {
                                            val doc = service.resolve(entry)
                                            preview = ChannelPlayback(entry, doc.remoteFileId, service, preview = true) {}
                                            delay(7000)
                                            preview = null
                                        } catch (e: CancellationException) { throw e }
                                        catch (_: Exception) { preview = null }
                                    }
                                }
                                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                                    if (preview == null) AsyncImage(entry.thumb, entry.name, Modifier.fillMaxSize())
                                    else LocalChannelPlayer.current(preview!!)
                                }
                            }
                            Text(entry.name, maxLines = 3)
                            Text(names[entry.chat].orEmpty())
                            Text("${entry.bytes / 1024} KB · ${entry.mime}")
                            if (entry.duration > 0) Text("${entry.duration} s · ${entry.height}p")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MediaTile(entry: ChannelEntry, label: String, blur: Boolean, modifier: Modifier,
    hover: (ChannelEntry?) -> Unit = {}, open: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val notify by rememberUpdatedState(hover)
    DisposableEffect(hovered, entry.chat, entry.message) {
        if (hovered) notify(entry)
        onDispose { if (hovered) notify(null) }
    }
    Card(onClick = open, modifier = modifier, interactionSource = interactions,
        shape = RoundedCornerShape(12.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            if (entry.thumb != null) AsyncImage(entry.thumb, if (blur) null else entry.name,
                Modifier.fillMaxSize().then(if (blur) Modifier.blur(24.dp) else Modifier), contentScale = ContentScale.Crop)
            else Text(if (blur) "Oculto" else entry.name, Modifier.padding(6.dp), maxLines = 3)
            if (blur) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = .92f)))
            if (!blur && (entry.favorite || entry.duration > 0 || entry.kind == ChannelKind.VIDEO)) {
                Text((if (entry.favorite) "★ " else "") + (if (entry.duration > 0) "%d:%02d".format(entry.duration / 60, entry.duration % 60) else if (entry.kind == ChannelKind.VIDEO) "▶" else ""),
                    Modifier.align(Alignment.BottomEnd).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .8f))
                        .padding(4.dp), color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
        Text(if (blur) "Mídia" else label.ifBlank { entry.name }, Modifier.padding(6.dp), maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun LibraryFilters(filter: MediaFilter, options: LibraryOptions, apply: (MediaFilter) -> Unit,
    configure: ((LibraryOptions) -> LibraryOptions) -> Unit, dismiss: () -> Unit) {
    var draft by remember { mutableStateOf(filter) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Galeria de canais") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(draft.album, { draft = draft.copy(album = it) }, label = { Text("Álbum") }, singleLine = true)
            FilterChip(draft.since > 0, { draft = draft.copy(since = if (draft.since > 0) 0 else System.currentTimeMillis()/1000 - 30*86400) }, { Text("Últimos 30 dias") })
            FilterChip(draft.minBytes > 0, { draft = draft.copy(minBytes = if (draft.minBytes > 0) 0 else 100L * 1024 * 1024) }, { Text("100 MB ou mais") })
            FilterChip(draft.minDuration > 0, { draft = draft.copy(minDuration = if (draft.minDuration > 0) 0 else 600) }, { Text("10 minutos ou mais") })
            FilterChip(draft.minHeight > 0, { draft = draft.copy(minHeight = if (draft.minHeight > 0) 0 else 1080) }, { Text("1080p ou superior") })
            HorizontalDivider()
            Text("Colunas · ${options.columns}")
            Slider(options.columns.toFloat(), { n -> configure { it.copy(columns = n.toInt()) } }, valueRange = 1f..8f, steps = 6)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf("Dia", "Mês", "Ano", "Sem grupos").forEach { unit ->
                    FilterChip(options.grouping == unit, { configure { it.copy(grouping = unit) } }, { Text(unit) })
                }
            }
            if (LocalPlatformCapabilities.current.supportsStartWithComputer) {
                FilterChip(options.hoverVideo, { configure { it.copy(hoverVideo = !it.hoverVideo) } }, { Text("Prévia com o mouse · usa dados") })
            }
            FilterChip(options.blur, { configure { it.copy(blur = !it.blur) } }, { Text("Desfocar miniaturas") })
            FilterChip(options.autoNext, { configure { it.copy(autoNext = !it.autoNext) } }, { Text("Reproduzir próxima mídia") })
            FilterChip(options.showHome, { configure { it.copy(showHome = !it.showHome) } }, { Text("Mostrar canais no Início") })
            Text("O catálogo antigo é atualizado automaticamente na próxima sincronização.",
                style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({ apply(draft); dismiss() }) { Text("Aplicar") } },
        dismissButton = { TextButton({ apply(MediaFilter()); dismiss() }) { Text("Limpar filtros") } })
}

@Composable
internal fun PinDialog(service: ChannelBackups, drive: Long, dismiss: () -> Unit, unlocked: () -> Unit) {
    var create by remember { mutableStateOf<Boolean?>(null) }
    var pin by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(drive) { create = !service.hasPin(drive) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (create == true) "Criar PIN" else "Mídias ocultas") }, text = {
        Column {
            Text("O PIN restringe esta tela nesta unidade. Não criptografa arquivos nem altera o Telegram. Não há recuperação do PIN.")
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(16) }, visualTransformation = PasswordVisualTransformation(),
                label = { Text("PIN de 6 a 16 dígitos") }, singleLine = true)
            if (create == true) OutlinedTextField(repeat, { repeat = it.filter(Char::isDigit).take(16) },
                visualTransformation = PasswordVisualTransformation(), label = { Text("Confirmar PIN") }, singleLine = true)
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        TextButton({
            busy = true
            scope.launch {
                try {
                    if (service.unlock(drive, pin, create == true)) unlocked()
                    else { error = "PIN inválido"; delay(2000) }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = "Não foi possível validar o PIN." }
                finally { busy = false }
            }
        }, enabled = !busy && create != null && pin.length >= 6 && (create != true || pin == repeat)) { Text("Confirmar") }
    }, dismissButton = { TextButton(dismiss) { Text("Cancelar") } })
}

@Composable
private fun Cinema(service: ChannelBackups, drive: Long, channel: Long?, group: SourceGroup?,
    blur: Boolean, names: Map<Long, String>, revision: Long, syncing: Boolean, close: () -> Unit) {
    val open = LocalOpenChannel.current
    val sections = remember { listOf(
        "Continuar assistindo" to MediaFilter(Shelf.RESUME),
        "Adicionados recentemente" to MediaFilter(arrivals = true),
        "Assistir mais tarde" to MediaFilter(Shelf.LATER),
        "Favoritos" to MediaFilter(Shelf.FAVORITES),
        "Vídeos de 10 minutos ou mais" to MediaFilter(minDuration = 600)
    ) }
    var rails by remember { mutableStateOf(emptyMap<String, List<ChannelEntry>>()) }
    var loading by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(service) { service.edited.collect { refresh++ } }
    LaunchedEffect(revision, syncing, names, refresh) {
        problem = false
        try {
            if (syncing && rails.isNotEmpty()) delay(500)
            rails = sections.associate { (name, filter) ->
                name to service.entries(drive, channel, ChannelKind.VIDEO, "", 0, filter, group = group).take(24)
            }.filterValues { it.isNotEmpty() }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { problem = true }
        finally { loading = false }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("DiskGram Cinema", style = MaterialTheme.typography.titleLarge)
            Text(channel?.let { names[it] } ?: group?.label ?: "Todos os canais", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(close) { Text("Voltar à galeria") }
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (problem) TextButton({ refresh++ }) { Text("Falha ao carregar. Tentar novamente") }
    else if (!loading && rails.isEmpty()) Text("Nenhum vídeo disponível nesta seleção.", Modifier.padding(16.dp))
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        items(rails.keys.toList(), key = { it }) { label ->
            val videos = rails.getValue(label)
            Text(label, Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.titleMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(videos, key = { "${it.chat}-${it.message}" }) { entry ->
                    Column(Modifier.width(164.dp)) {
                        MediaTile(entry, entry.name, blur, Modifier.fillMaxWidth()) { open(videos, entry) }
                        if (!blur) {
                            if (entry.position > 0 && entry.duration > 0)
                                LinearProgressIndicator({ (entry.position / (entry.duration * 1000f)).coerceIn(0f, 1f) },
                                    Modifier.fillMaxWidth())
                            Text(names[entry.chat].orEmpty(), Modifier.padding(5.dp), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
