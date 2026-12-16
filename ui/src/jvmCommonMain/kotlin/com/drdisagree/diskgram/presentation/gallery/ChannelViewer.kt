package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.drdisagree.diskgram.data.repository.*
import com.drdisagree.diskgram.presentation.common.AppBackHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch
import org.koin.compose.koinInject

class ChannelPlayback(
    val item: ChannelEntry, val remote: String, private val service: ChannelBackups,
    val preview: Boolean = false, private val advance: () -> Unit
) {
    val audio = item.kind == ChannelKind.AUDIO
    private var last = -1L
    private var completed = false

    fun report(position: Long, ended: Boolean, disposing: Boolean = false) {
        if (preview || completed && ended) return
        if (!ended && position <= 0) return
        if (!disposing && !ended && last >= 0 && kotlin.math.abs(last - position) < 5000) return
        last = position
        completed = ended
        service.progress(item, position, ended)
        if (ended && !disposing) advance()
    }
}

val LocalChannelPlayer = staticCompositionLocalOf<@Composable (ChannelPlayback) -> Unit> {
    { Text("Reprodução indisponível") }
}

internal val LocalViewing = compositionLocalOf { false }
internal val LocalOpenChannel = staticCompositionLocalOf<(List<ChannelEntry>, ChannelEntry) -> Unit> { { _, _ -> } }

@Composable
internal fun ChannelViewerHost(content: @Composable () -> Unit) {
    var queue by remember { mutableStateOf(emptyList<ChannelEntry>()) }
    var index by remember { mutableIntStateOf(0) }
    val open: (List<ChannelEntry>, ChannelEntry) -> Unit = { items, item ->
        queue = items
        index = items.indexOf(item).coerceAtLeast(0)
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalOpenChannel provides open, LocalViewing provides queue.isNotEmpty()) { content() }
        val item = queue.getOrNull(index)
        if (item != null) key(item.scope, item.chat, item.message) {
            val close = { queue = emptyList<ChannelEntry>() }
            AppBackHandler(enabled = true, onBack = close)
            ChannelViewer(item, close, { updated -> queue = queue.toMutableList().also { it[index] = updated } },
                if (index > 0) ({ index-- }) else null,
                if (index < queue.lastIndex) ({ index++ }) else null,
                {
                    val next = (index + 1..queue.lastIndex).firstOrNull { queue[it].kind == item.kind }
                    if (next != null) index = next
                })
        }
    }
}

@Composable
private fun ChannelViewer(
    item: ChannelEntry, close: () -> Unit, change: (ChannelEntry) -> Unit,
    previous: (() -> Unit)?, next: (() -> Unit)?, advance: () -> Unit,
    service: ChannelBackups = koinInject()
) {
    val scope = rememberCoroutineScope()
    if (item.hidden) androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { close() }
    val uri = LocalUriHandler.current
    val drive = item.scope.substringAfterLast('_').toLong()
    LaunchedEffect(item.scope, item.chat, item.message) {
        service.markArrivals(drive, setOf("c:${item.chat}:${item.message}"))
    }
    val options by remember(drive) { service.options(drive).catch { } }.collectAsState(LibraryOptions())
    var remote by remember { mutableStateOf<String?>(null) }
    var path by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf(false) }
    var wholeAlbum by remember { mutableStateOf(false) }
    var cinema by remember { mutableStateOf(false) }
    val streaming = item.kind in listOf(ChannelKind.AUDIO, ChannelKind.VIDEO, ChannelKind.GIF)
    LaunchedEffect(Unit) {
        try {
            val doc = service.resolve(item)
            remote = doc.remoteFileId
            if (item.kind == ChannelKind.IMAGE) path = service.photo(doc.remoteFileId)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { problem = "Mídia indisponível. Confira sua conexão e o acesso ao canal." }
    }
    fun save(updated: ChannelEntry) {
        scope.launch {
            try { service.save(updated); change(updated) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { problem = "Não foi possível salvar a alteração." }
        }
    }
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(close) { Text("Fechar", color = Color.White) }
                Text(item.name, Modifier.weight(1f), maxLines = 1)
                TextButton({ cinema = !cinema }) { Text(if (cinema) "Opções" else "Ampliar", color = Color.White) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    problem.isNotBlank() -> Text(problem, Modifier.padding(24.dp))
                    streaming && remote != null -> {
                        val playback = remember { ChannelPlayback(item, remote!!, service) { if (options.autoNext) advance() } }
                        LocalChannelPlayer.current(playback)
                    }
                    path != null -> {
                        var zoom by remember { mutableFloatStateOf(1f) }
                        var pan by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                        val transform = rememberTransformableState { scale, delta, _ ->
                            zoom = (zoom * scale).coerceIn(1f, 6f)
                            pan = if (zoom == 1f) androidx.compose.ui.geometry.Offset.Zero else pan + delta
                        }
                        AsyncImage(path, item.name, Modifier.fillMaxSize().transformable(transform)
                            .graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = pan.x, translationY = pan.y),
                            onError = { problem = "Não foi possível abrir a imagem." })
                    }
                    item.kind == ChannelKind.FILE -> Text("Abra o documento no Telegram.")
                    else -> CircularProgressIndicator()
                }
            }
            if (!cinema) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    TextButton({ previous?.invoke() }, enabled = previous != null) { Text("Anterior") }
                    TextButton({ next?.invoke() }, enabled = next != null) { Text("Próxima") }
                    TextButton({ save(item.copy(favorite = !item.favorite)) }) { Text(if (item.favorite) "★ Favorito" else "☆ Favoritar") }
                    TextButton({ save(item.copy(later = !item.later)) }) { Text(if (item.later) "Remover de depois" else "Ver depois") }
                    TextButton({ editing = true }) { Text(item.album.ifBlank { "Álbum" }) }
                    TextButton({ if (item.hidden) save(item.copy(hidden = false)) else { wholeAlbum = false; pin = true } }) { Text(if (item.hidden) "Reexibir" else "Ocultar") }
                    if (item.album.isNotBlank()) TextButton({
                        wholeAlbum = true
                        pin = true
                    }) { Text(if (item.hidden) "Reexibir álbum" else "Ocultar álbum") }
                    if (!item.hidden && item.thumb != null) TextButton({
                        scope.launch { service.configure(drive) { it.copy(covers = it.covers + (item.chat to item.message)) } }
                    }) { Text("Capa do canal") }
                    TextButton({
                        val id = -item.chat - 1000000000000L
                        val link = if (id > 0) "https://t.me/c/$id/${item.message shr 20}"
                            else "tg://openmessage?chat_id=${-item.chat}&message_id=${item.message shr 20}"
                        runCatching { uri.openUri(link) }.onFailure { problem = "Não foi possível abrir o Telegram." }
                    }) { Text("Telegram") }
                }
            }
        }
    }
    if (pin) PinDialog(service, drive, { pin = false }) {
        pin = false
        scope.launch {
            try {
                if (wholeAlbum) service.albumVisibility(item, !item.hidden) else service.save(item.copy(hidden = true))
                close()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { problem = "Não foi possível alterar a visibilidade." }
        }
    }
    if (editing) {
        var album by remember { mutableStateOf(item.album) }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("Álbum pessoal") },
            text = { OutlinedTextField(album, { album = it.take(64) }, singleLine = true, label = { Text("Nome ou vazio para remover") }) },
            confirmButton = { TextButton({ save(item.copy(album = album.trim())); editing = false }) { Text("Salvar") } })
    }
}
