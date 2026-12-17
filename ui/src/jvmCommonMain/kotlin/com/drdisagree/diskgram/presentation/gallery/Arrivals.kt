package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drdisagree.diskgram.data.repository.*
import com.drdisagree.diskgram.domain.model.*
import com.drdisagree.diskgram.domain.repository.*
import com.drdisagree.diskgram.presentation.components.FileThumbnail
import com.drdisagree.diskgram.presentation.navigation.LocalBottomBarInset
import com.drdisagree.diskgram.presentation.preview.PreviewSequence
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch
import org.koin.compose.koinInject

private data class Arrival(
    val id: String, val time: Long, val origin: String, val title: String, val status: String,
    val file: DriveFile? = null, val entry: ChannelEntry? = null
) {
    val bytes get() = file?.sizeBytes ?: entry?.bytes ?: 0
    fun isNew(reads: ArrivalReads) = time > reads.since && id !in reads.seen
}

private fun DriveFile.arrival(): Arrival {
    val source = when (origin) {
        FileOrigin.PHONE -> "Celular"
        FileOrigin.COMPUTER -> "Computador"
        FileOrigin.SYNC_CHANNEL -> "Telegram"
        FileOrigin.UNKNOWN -> "Outros"
    }
    val status = when {
        backupState == BackupState.FAILED -> "Falha"
        backupState == BackupState.BACKED_UP && hasRemoteCopy -> "Backup confirmado"
        backupState == BackupState.UPLOADING -> "Enviando"
        backupState == BackupState.QUEUED -> "Pendente"
        else -> "Sem confirmação"
    }
    return Arrival("f:$id", addedAt, source, source, status, file = this)
}

@Composable
internal fun Arrivals(
    onOpenFile: (String, PreviewSequence) -> Unit,
    more: (() -> Unit)? = null,
    back: (() -> Unit)? = null,
    transfers: (() -> Unit)? = null
) {
    val prefs by koinInject<SettingsRepository>().preferences.collectAsStateWithLifecycle(UserPreferences())
    val drive = prefs.storageChatId
    val compact = more != null
    Column(if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize().statusBarsPadding()
        .padding(horizontal = 16.dp).padding(bottom = LocalBottomBarInset.current)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (back != null) TextButton(back) { Text("Voltar") }
            Text(if (compact) "Adicionados recentemente" else "Novidades", Modifier.weight(1f),
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
            if (more != null) TextButton(more) { Text("Ver tudo") }
            if (transfers != null) TextButton(transfers) { Text("Transferências") }
        }
        if (drive == null) {
            Text("Selecione uma unidade para ver as novidades.")
        } else key(drive) { ArrivalFeed(drive, compact, prefs.encryptFiles, prefs.backupNotifications, onOpenFile) }
    }
}

@Composable
private fun ArrivalFeed(drive: Long, compact: Boolean, encrypted: Boolean, notifications: Boolean, onOpenFile: (String, PreviewSequence) -> Unit) {
    val service = koinInject<ChannelBackups>()
    val repository = koinInject<FileRepository>()
    val open = LocalOpenChannel.current
    var limit by rememberSaveable { mutableStateOf(if (compact) 16 else 120) }
    var mode by rememberSaveable { mutableStateOf("Todas") }
    val todayLocal = LocalDate.now()
    val files by remember(limit, mode, todayLocal) {
        when (mode) {
            "Duplicados" -> repository.duplicates(drive)
            "Memórias" -> repository.memories(drive, todayLocal.format(DateTimeFormatter.ofPattern("MM-dd")),
                todayLocal.withDayOfYear(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
            else -> repository.observeArrivals(drive, limit)
        }
    }.collectAsStateWithLifecycle(emptyList())
    val prefs by remember { service.options(drive).catch { } }.collectAsStateWithLifecycle(null)
    val selected by remember { service.observeSelected(drive).catch { } }.collectAsStateWithLifecycle(emptyList())
    val reads by remember { service.arrivalReads(drive).catch { } }
        .collectAsStateWithLifecycle(ArrivalReads(Long.MAX_VALUE, emptySet()))
    val revision by service.revision.collectAsStateWithLifecycle()
    val status by service.status.collectAsStateWithLifecycle()
    val names = selected.filter { it.enabled }.associate { it.id to it.title }
    val show = prefs != null && (!compact || prefs?.showHome == true)
    var channels by remember { mutableStateOf(emptyList<ChannelEntry>()) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(names, revision, status.busy, limit, show, retry) {
        error = false
        if (!show || names.isEmpty()) { channels = emptyList(); return@LaunchedEffect }
        try {
            channels = service.entries(drive, null, "", "", 0, MediaFilter(arrivals = true, arrivalLimit = limit))
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { channels = emptyList(); error = true }
    }
    val all = remember(files, channels, names, show) {
        (files.map { it.arrival() } + channels.filter { show && it.chat in names }.map {
            Arrival("c:${it.chat}:${it.message}", it.indexedAt, "Canais", names.getValue(it.chat),
                "Catalogada", entry = it)
        }).sortedByDescending { it.time }
    }
    var sources by rememberSaveable { mutableStateOf(listOf<String>()) }
    var period by rememberSaveable { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() } }
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val start = when (period) {
        0 -> 0L
        1 -> today.atStartOfDay(zone).toInstant().toEpochMilli()
        2 -> now - 86_400_000L
        3 -> now - 7 * 86_400_000L
        else -> now - 30 * 86_400_000L
    }
    val rows = all.filter { row ->
        row.time >= start && (sources.isEmpty() || row.origin in sources) && when (mode) {
            "Parecidas" -> row.file?.category == FileCategory.IMAGE
            "Memórias", "Duplicados" -> row.file != null
            "Não vistas" -> row.isNew(reads)
            "Com backup" -> row.status == "Backup confirmado"
            "Sem confirmação" -> row.status != "Backup confirmado"
            "Falhas" -> row.status == "Falha"
            "Offline" -> row.file?.isAvailableOffline == true
            "Fotos" -> row.file?.category == FileCategory.IMAGE || row.entry?.kind == ChannelKind.IMAGE
            "Áudios" -> row.file?.category == FileCategory.AUDIO || row.entry?.kind == ChannelKind.AUDIO
            "Pendentes" -> row.status == "Pendente" || row.status == "Enviando"
            "Vídeos" -> row.file?.category == FileCategory.VIDEO || row.entry?.kind == ChannelKind.VIDEO
            else -> true
        }
    }
    val queue = rows.mapNotNull { it.entry }
    fun view(row: Arrival) {
        service.markArrivals(drive, setOf(row.id))
        row.entry?.let { open(queue, it) }
        row.file?.let { onOpenFile(it.id, PreviewSequence(sortField = FileSortField.DATE_ADDED,
            sortDirection = SortDirection.DESCENDING, categories = listOf(FileCategory.IMAGE, FileCategory.VIDEO, FileCategory.AUDIO))) }
    }
    if (error) TextButton({ retry++ }) { Text("Canais indisponíveis · Tentar novamente") }
    if (compact) {
        if (rows.isEmpty()) Text("As mídias da unidade e dos canais aparecerão aqui.", style = MaterialTheme.typography.bodySmall)
        ArrivalStrip(rows.take(16), reads, prefs?.blur != false, ::view)
        return
    }
    var configure by remember { mutableStateOf(false) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { AssistChip({ configure = true }, { Text("Backup e resumo") }) }
        items(listOf("Todas", "Celular", "Computador", "Canais", "Telegram", "Outros")) { source ->
            FilterChip(if (source == "Todas") sources.isEmpty() else source in sources, {
                sources = when {
                    source == "Todas" -> emptyList()
                    source in sources -> sources - source
                    else -> sources + source
                }
            }, { Text(source) })
        }
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(listOf("Período completo", "Hoje", "24 horas", "7 dias", "30 dias")) { index, title ->
            FilterChip(period == index, { period = index }, { Text(title) })
        }
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(listOf("Todas", "Não vistas", "Memórias", "Duplicados", "Parecidas", "Com backup", "Sem confirmação", "Pendentes", "Falhas", "Offline", "Fotos", "Vídeos", "Áudios")) { label ->
            FilterChip(mode == label, { mode = label }, { Text(label) })
        }
    }
    if (configure) CopyPreferences(service, drive, selected.filter { it.enabled && it.id != drive }, encrypted, notifications, prefs?.dailySummary == true) {
        configure = false
    }
    val candidates = if (mode == "Parecidas") rows.take(180).map { it.file!!.id } else emptyList()
    val thumbnails = koinInject<com.drdisagree.diskgram.core.media.ThumbnailStore>()
    var matches by remember(candidates) { mutableStateOf<List<List<String>>?>(null) }
    LaunchedEffect(candidates) {
        if (candidates.isNotEmpty()) matches = similarPhotos(candidates, thumbnails)
    }
    val unseen = rows.filter { it.isNew(reads) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${rows.size} exibidas · ${unseen.size} novas", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        if (mode != "Parecidas" && unseen.isNotEmpty()) TextButton({ service.markArrivals(drive, unseen.map { it.id }.toSet()) }) {
            Text("Marcar exibidas como vistas")
        }
    }
    val days = rows.groupBy { Instant.ofEpochMilli(if (mode == "Memórias") it.file!!.createdAt else it.time).atZone(zone).toLocalDate() }
    val scroll = rememberLazyListState()
    LaunchedEffect(period, sources, mode) { scroll.scrollToItem(0) }
    LazyColumn(state = scroll, verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
        if (mode == "Duplicados") item { Text("Até 500 arquivos com hash repetido na unidade. Confira cada cópia antes de excluir.") }
        if (mode == "Memórias") item { Text("Neste dia em outros anos · até 200 fotos e vídeos") }
        if (files.size == limit || channels.size == limit) item {
            Text("Resumo parcial das mídias carregadas. Carregue mais ao final para ampliar a seleção.",
                style = MaterialTheme.typography.bodySmall)
        }
        if (days.isEmpty()) item { Text("Nenhuma mídia nesta seleção. Ajuste os filtros ou carregue mais itens.") }
        if (mode == "Parecidas") {
            item {
                Text("Comparação local de até 180 fotos carregadas. Miniaturas ausentes podem consumir dados. Revise as sugestões antes de excluir.")
                if (matches == null && candidates.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (matches?.isEmpty() == true) Text("Nenhum par semelhante nas miniaturas disponíveis.")
            }
            val byId = rows.associateBy { it.file?.id }
            matches.orEmpty().forEach { group ->
                item {
                    Text("${group.size} fotos parecidas", style = MaterialTheme.typography.titleMedium)
                    ArrivalStrip(group.mapNotNull { byId[it] }, reads, false, ::view)
                }
            }
        } else if (mode == "Duplicados") {
            rows.groupBy { it.file?.contentHash }.values.forEach { group ->
                item {
                    Text("${group.size} na seleção · ${group.first().file?.name}", style = MaterialTheme.typography.titleMedium)
                    ArrivalStrip(group, reads, false, ::view)
                }
            }
        } else days.forEach { (day, batch) ->
            item {
                val title = when (day) {
                    today -> "Hoje"
                    today.minusDays(1) -> "Ontem"
                    else -> day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                }
                val protected = batch.filter { it.status == "Backup confirmado" }
                val videos = batch.count { it.entry?.kind == ChannelKind.VIDEO || it.file?.category == FileCategory.VIDEO }
                val audio = batch.count { it.entry?.kind == ChannelKind.AUDIO || it.file?.category == FileCategory.AUDIO }
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text("${batch.size - videos - audio} imagens · $videos vídeos · $audio áudios",
                    style = MaterialTheme.typography.bodyMedium)
                Text("${batch.size} mídias · ${protected.size} com backup · %.1f MB protegidos".format(
                    protected.sumOf { it.bytes } / 1048576.0), style = MaterialTheme.typography.bodySmall)
            }
            batch.groupBy { Triple(it.entry?.chat, it.title, it.status) }.forEach { (_, group) ->
                item {
                    val first = group.first()
                    val hour = Instant.ofEpochMilli(first.time).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
                    Text("$hour · ${first.title} · ${group.size}", style = MaterialTheme.typography.titleMedium)
                    Text(first.status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    ArrivalStrip(group, reads, prefs?.blur != false, ::view)
                }
            }
        }
        if (files.size == limit || channels.size == limit) item {
            if (limit < 5000) Button({ limit = (limit * 2).coerceAtMost(5000) }) { Text("Carregar mais") }
            else Text("Exibindo até 5.000 itens de cada catálogo.")
        }
    }
}

@Composable
private fun ArrivalStrip(items: List<Arrival>, reads: ArrivalReads, blur: Boolean, view: (Arrival) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = { it.id }) { row ->
            Column(Modifier.width(112.dp)) {
                Box {
                    if (row.entry != null) MediaTile(row.entry, row.title, blur, Modifier.fillMaxWidth()) { view(row) }
                    else Column(Modifier.clickable { view(row) }) {
                        FileThumbnail(file = requireNotNull(row.file), contentDescription = row.file.name,
                            modifier = Modifier.size(112.dp).clip(MaterialTheme.shapes.medium))
                        Text(row.origin, Modifier.padding(6.dp), style = MaterialTheme.typography.labelSmall)
                    }
                    if (row.isNew(reads)) Badge(Modifier.align(Alignment.TopEnd)) { Text("Nova") }
                }
                Text(if (row.file?.isAvailableOffline == true) "Offline · ${row.status}" else row.status,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CopyPreferences(
    service: ChannelBackups, drive: Long, sources: List<ChannelSelection>, encrypted: Boolean,
    notifications: Boolean, summary: Boolean, dismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val sync by service.status.collectAsStateWithLifecycle()
    var requested by remember(drive) { mutableStateOf(emptySet<Long>()) }
    if (requested.isNotEmpty()) {
        AlertDialog(onDismissRequest = { requested = emptySet() },
            title = { Text("Incluir mídias anteriores?") },
            text = { Text("O DiskGram vai copiar todo o histórico permitido de ${requested.size} fonte(s) com cópia ativa para a unidade $drive. Todos os membros poderão ver as mídias e legendas. Isso pode levar tempo e consumir dados.") },
            confirmButton = { Button({
                val ids = requested
                requested = emptySet()
                busy = true
                scope.launch {
                    try {
                        service.includeHistory(drive, ids)
                        service.syncNow(drive)
                        failed = false
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed = true }
                    finally { busy = false }
                }
            }, enabled = !sync.busy && !encrypted) { Text("Copiar histórico") } },
            dismissButton = { TextButton({ requested = emptySet() }) { Text("Cancelar") } })
        return
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Backup e resumo diário") },
        text = {
            LazyColumn {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Resumo diário após as 19h enquanto o DiskGram estiver ativo", Modifier.weight(1f))
                        Switch(summary, enabled = !busy && (notifications || summary), onCheckedChange = { enabled ->
                            busy = true
                            scope.launch {
                                try {
                                    service.configure(drive) { it.copy(dailySummary = enabled) }
                                    failed = false
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { failed = true }
                                finally { busy = false }
                            }
                        })
                    }
                    if (!notifications) Text("Ative as notificações de backup nos ajustes.")
                    Text("Cópia automática por canal", style = MaterialTheme.typography.titleMedium)
                    Text("Ao ativar, novas publicações de mídia permitidas serão copiadas para um tópico na unidade atual, com a legenda e sem criptografia adicional do DiskGram. Todos os membros da unidade poderão vê-las.")
                    val eligible = sources.filter { it.copyFrom > 1L }
                    if (eligible.isNotEmpty()) {
                        TextButton({ requested = eligible.map { it.id }.toSet() }, enabled = !busy && !sync.busy && !encrypted) {
                            Text("Incluir anteriores em todas as cópias ativas (${eligible.size})")
                        }
                        if (sync.busy) Text("Aguarde o fim da sincronização para incluir o histórico.")
                    }
                    if (encrypted) Text("Cópias pausadas enquanto a criptografia de arquivos estiver ativa.")
                    if (sources.isEmpty()) Text("Escolha as fontes primeiro na aba Canais.")
                    if (failed) Text("Não foi possível salvar. Confira a unidade ativa.", color = MaterialTheme.colorScheme.error)
                }
                items(sources, key = { it.id }) { source ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(source.title)
                            if (source.copyFrom == 1L) Text("Histórico e novas mídias", style = MaterialTheme.typography.bodySmall)
                            if (source.copyFrom > 1L) TextButton({ requested = setOf(source.id) },
                                enabled = !busy && !encrypted && !sync.busy) { Text("Incluir anteriores") }
                        }
                        Switch(checked = source.copyFrom > 0, enabled = !busy && (!encrypted || source.copyFrom > 0),
                            onCheckedChange = { enabled ->
                                busy = true
                                scope.launch {
                                    try {
                                        service.autoCopy(drive, source.id, enabled)
                                        failed = false
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { failed = true }
                                    finally { busy = false }
                                }
                            })
                    }
                }
            }
        }, confirmButton = { TextButton(dismiss) { Text("Fechar") } })
}
