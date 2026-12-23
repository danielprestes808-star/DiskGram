package com.drdisagree.diskgram.presentation.channels

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.drdisagree.diskgram.presentation.BrandMark
import com.drdisagree.diskgram.core.telegram.SourceGroup
import com.drdisagree.diskgram.core.telegram.group
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drdisagree.diskgram.core.telegram.BackupChannel
import com.drdisagree.diskgram.core.telegram.ChatSource
import com.drdisagree.diskgram.data.repository.ChannelBackups
import com.drdisagree.diskgram.domain.model.UserPreferences
import com.drdisagree.diskgram.domain.repository.ChannelRepository
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.presentation.components.glass.GlassScaffold
import com.drdisagree.diskgram.presentation.navigation.LocalBottomBarInset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelSyncScreen(
    logsOnly: Boolean, onSync: () -> Unit, onChannels: () -> Unit,
    onArrivals: (() -> Unit)? = null,
    settings: SettingsRepository = koinInject(), channels: ChannelRepository = koinInject()
) {
    val prefs by settings.preferences.collectAsStateWithLifecycle(UserPreferences())
    val drives by remember(channels) { channels.observeChannels() }.collectAsStateWithLifecycle(emptyList())
    val drive = prefs.storageChatId
    var page by rememberSaveable(drive, logsOnly) { mutableIntStateOf(if (logsOnly) 2 else 1) }
    GlassScaffold(topBar = {
        TopAppBar(title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrandMark(Modifier.size(32.dp))
                Text(if (logsOnly) "Logs de sincronização" else "Canais", style = MaterialTheme.typography.headlineSmall)
            }
        }, actions = {
            if (onArrivals != null) TextButton(onClick = onArrivals) { Text("Novidades") }
            com.drdisagree.diskgram.presentation.settings.SettingsShortcut()
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(bottom = LocalBottomBarInset.current)) {
            PrimaryTabRow(selectedTabIndex = page) {
                listOf("Biblioteca", "Gerenciar", "Atividade").forEachIndexed { i, label ->
                    Tab(selected = page == i, onClick = {
                        if (logsOnly && i == 1) onSync() else page = i
                    }, text = { Text(label) })
                }
            }
            if (drive == null || page == 1) {
                TextButton(onClick = onChannels, modifier = Modifier.fillMaxWidth()) {
                    Text(drives.firstOrNull { it.chatId == drive }?.displayName ?: "Escolher unidade",
                        Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("Trocar unidade")
                }
            }
            if (drive == null) {
                Text("Escolha uma unidade para sincronizar seus canais.", Modifier.padding(24.dp))
            } else key(drive) {
                when (page) {
                    0 -> com.drdisagree.diskgram.presentation.gallery.ChannelLibrary(
                        select = {}, home = {}, embedded = true)
                    1 -> ChannelSyncPanel(drive)
                    else -> ChannelSyncLogsPanel(drive)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChannelSyncTabs(logs: Boolean, onSync: () -> Unit, onLogs: () -> Unit) {
    PrimaryTabRow(selectedTabIndex = if (logs) 1 else 0) {
        Tab(selected = !logs, onClick = onSync, text = { Text("Sincronizar") })
        Tab(selected = logs, onClick = onLogs, text = { Text("Logs") })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChannelSyncPanel(drive: Long, backups: ChannelBackups = koinInject()) {
    var available by remember(drive) { mutableStateOf(emptyList<BackupChannel>()) }
    var query by rememberSaveable(drive) { mutableStateOf("") }
    var loading by remember(drive) { mutableStateOf(true) }
    var saving by remember(drive) { mutableStateOf(false) }
    var error by remember(drive) { mutableStateOf("") }
    var advanced by rememberSaveable(drive) { mutableStateOf(false) }
    var sourceMenu by remember { mutableStateOf(false) }
    var reload by remember(drive) { mutableIntStateOf(0) }
    val subscriptions by remember(drive, backups, reload) {
        backups.observeSelected(drive).catch { error = it.message ?: "Falha ao carregar seleção" }
    }.collectAsStateWithLifecycle(emptyList())
    val status by backups.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val selected = subscriptions.filter { it.enabled }.map { it.id }.toSet()
    val missing = subscriptions.filter { it.enabled && available.none { ch -> ch.id == it.id } }
    val channels = available + missing.map { BackupChannel(it.id, it.title, true) }
    var group by remember(drive) { mutableStateOf<SourceGroup?>(null) }
    val visible = channels.filter { ch ->
        val actual = if (ch in available) ch.group else missing.find { it.id == ch.id }?.group
        (group == null || actual == group) && (ch.title.contains(query, true) || ch.id.toString().contains(query))
    }
    var forum by remember(drive) { mutableStateOf<BackupChannel?>(null) }
    var review by remember(drive) { mutableStateOf<BackupChannel?>(null) }
    val targets = visible
    val allSelected = targets.isNotEmpty() && targets.all { it.id in selected }
    val canEdit = !loading && !saving && !status.busy
    review?.let { chat ->
        val source = subscriptions.firstOrNull { it.enabled && it.id == chat.id }
        var stats by remember(chat.id) { mutableStateOf<com.drdisagree.diskgram.data.repository.ChannelSummary?>(null) }
        var failed by remember(chat.id) { mutableStateOf(false) }
        LaunchedEffect(chat.id, status.busy) {
            try { stats = backups.summary(drive, chat.id) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
        }
        AlertDialog(onDismissRequest = { review = null }, title = { Text(chat.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (failed) Text("Falha ao consultar o catálogo.")
                    else if (stats == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    stats?.let { s ->
                        Text("${s.count} itens visíveis · ${s.bytes / 1048576} MB", style = MaterialTheme.typography.titleMedium)
                        Text("${s.photos} fotos · ${s.videos} vídeos")
                        if (s.count > 0) {
                            val date = DateFormat.getDateInstance(DateFormat.SHORT)
                            Text("De ${date.format(Date(s.first * 1000))} até ${date.format(Date(s.last * 1000))}")
                        }
                    }
                    if (source != null) {
                        Text(if (source.media.page != 0L) "Leitura do histórico em andamento ou pausada." else "Sem página pendente.")
                        Text(if (source.topicIds.isEmpty()) "Todos os tópicos" else "${source.topicIds.size} tópicos selecionados")
                        Text(if (source.copyFrom > 0) "Cópia automática ativa. A revisão também pode copiar mídias permitidas pelo período configurado." else "Somente indexação na galeria.")
                    }
                    Text("Revisar percorre o histórico desta fonte e mantém os favoritos e o progresso de reprodução.")
                }
            },
            confirmButton = { Button({
                review = null
                val scan = backups.reviewHistory(drive, chat.id)
                scope.launch {
                    if (!scan.await()) error = "A revisão não foi concluída. Consulte os registros."
                }
            }, enabled = canEdit && source != null && chat in available) { Text("Revisar histórico") } },
            dismissButton = { TextButton({ review = null }) { Text("Fechar") } })
    }
    forum?.let { chat ->
        val source = subscriptions.firstOrNull { it.id == chat.id && it.enabled }
        if (source != null) TopicPicker(chat, source.topicIds, backups, canEdit, { forum = null }) { topics ->
            saving = true
            scope.launch {
                try {
                    backups.setTopics(drive, chat.id, topics)
                    forum = null
                    error = ""
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { forum = null; error = "Não foi possível aplicar os tópicos. Confira a unidade e tente novamente." }
                finally { saving = false }
            }
        }
    }
    val options by remember(backups, drive) { backups.options(drive).catch { error = "Falha ao carregar preferências" } }
        .collectAsStateWithLifecycle(null)
    var discover by remember(drive) { mutableStateOf(false) }
    if (discover) {
        var types by remember { mutableStateOf(options?.autoSources.orEmpty()) }
        AlertDialog(onDismissRequest = { discover = false }, title = { Text("Sincronizar todas as mídias") },
            text = {
                Column {
                    Text("Inclui conversas atuais e futuras. Mantém as escolhas manuais e ignora fontes protegidas. Indexa nomes, legendas e miniaturas sem baixar os originais.")
                    listOf(ChatSource.CHANNELS to "Canais", ChatSource.GROUPS to "Grupos",
                        ChatSource.SAVED to "Mensagens salvas", ChatSource.PRIVATE to "Conversas privadas").forEach { (type, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(type in types, { types = if (it) types + type else types - type })
                            Text(label)
                        }
                    }
                    Text("Ao desmarcar uma categoria, os itens automáticos saem da galeria. O catálogo local é preservado.", style = MaterialTheme.typography.bodySmall)
                }
            }, confirmButton = { TextButton({
                discover = false
                saving = true
                scope.launch {
                    try { backups.discovery(drive, types); reload++ }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Não foi possível atualizar as fontes automáticas." }
                    finally { saving = false }
                }
            }) { Text("Aplicar") } }, dismissButton = { TextButton({ discover = false }) { Text("Cancelar") } })
    }

    LaunchedEffect(drive, reload) {
        loading = true
        error = ""
        try { available = backups.choices(drive) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "Não foi possível carregar os canais." }
        finally { loading = false }
    }

    fun save(channels: List<BackupChannel>, enabled: Boolean) {
        saving = true
        scope.launch {
            try { backups.selectMany(drive, channels, enabled); error = "" }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Não foi possível salvar a seleção." }
            finally { saving = false }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (selected.isEmpty()) "Escolha canais para a galeria" else "Sincronização automática ativa",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (selected.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary
                    )
                    Text(if (selected.size == 1) "1 canal selecionado" else "${selected.size} canais selecionados", style = MaterialTheme.typography.bodyMedium)
                    if (status.drive == drive) {
                        if (status.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (status.text.isNotBlank()) Text(if (status.failed) "Sincronização incompleta. Consulte os logs." else status.text, maxLines = 2, color = if (status.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                        Text("No índice · ${status.copied} novas · ${status.existing} existentes · ${status.restricted} restritas", style = MaterialTheme.typography.bodySmall)
                    } else if (status.busy) Text("Outra unidade está sendo sincronizada. Aguarde a conclusão.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!status.busy) Button(onClick = { backups.syncNow(drive) }, enabled = !status.busy && !loading && !saving && selected.isNotEmpty()) { Text("Sincronizar agora") }
                        if (status.busy && status.drive == drive) OutlinedButton(onClick = { backups.stop(drive) }) { Text("Parar") }
                        TextButton({ advanced = !advanced }) { Text(if (advanced) "Menos opções" else "Mais opções") }
                    }
                    if (advanced) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                try { backups.reset(drive); error = "" }
                                catch (e: CancellationException) { throw e }
                                catch (e: Exception) { error = e.message ?: "Não foi possível reiniciar a indexação." }
                            }
                        }, enabled = canEdit && selected.isNotEmpty()) { Text("Reindexar") }
                        OutlinedButton(onClick = { discover = true }, enabled = canEdit && options != null) {
                            Text(if (options?.autoSources.isNullOrEmpty()) "Sincronizar todas as mídias" else "Fontes automáticas (${options?.autoSources?.size})")
                        }
                        OutlinedButton(onClick = { reload++ }, enabled = !loading && !saving) { Text("Atualizar canais") }
                    }
                    Text("O catálogo guarda miniaturas. As mídias ficam no Telegram até serem copiadas para a unidade.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (error.isNotEmpty()) item { Text(error, color = MaterialTheme.colorScheme.error) }
        item {
            OutlinedTextField(query, { query = it }, label = { Text("Buscar canal por nome ou ID") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box {
                    OutlinedButton({ sourceMenu = true }) { Text((group?.label ?: "Todas as fontes") + " ▾") }
                    DropdownMenu(sourceMenu, { sourceMenu = false }) {
                        DropdownMenuItem({ Text("Todas as fontes") }, { group = null; sourceMenu = false })
                        SourceGroup.entries.forEach { option ->
                            DropdownMenuItem({ Text(option.label) }, { group = option; sourceMenu = false })
                        }
                    }
                }
                TextButton(onClick = { save(targets, !allSelected) }, enabled = canEdit && targets.isNotEmpty()) {
                    Text(if (allSelected) "Desmarcar visíveis" else "Selecionar visíveis")
                }
            }
            if (loading || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        items(visible, key = { it.id }) { channel ->
            val checked = channel.id in selected
            val enabled = canEdit
            Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = { save(listOf(channel), it) }).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = androidx.compose.foundation.shape.CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer) {
                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                        val title = channel.title.trim().ifEmpty { "#" }
                        Text(title.substring(0, title.offsetByCodePoints(0, 1)).uppercase(), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(channel.title.ifBlank { "Canal ${channel.id}" }, style = MaterialTheme.typography.bodyLarge)
                    val kind = when {
                        channel.broadcast -> "Canal avulso"
                        channel.supergroup -> "Supergrupo"
                        channel.saved -> "Mensagens salvas"
                        channel.privateChat -> "Conversa privada"
                        else -> "Grupo"
                    }
                    val detail = when {
                        missing.any { it.id == channel.id } -> "Indisponível nesta conta · ${channel.id}"
                        channel.protectedContent -> "$kind · conteúdo protegido · ${channel.id}"
                        else -> "$kind · ${channel.id}"
                    }
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked, onCheckedChange = null, enabled = enabled)
            }
            if (checked) Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ review = channel }) { Text("Detalhes e revisão") }
                if (channel.group == SourceGroup.SUPERGROUP && channel in available) {
                val count = subscriptions.find { it.id == channel.id }?.topicIds?.size ?: 0
                TextButton({ forum = channel }, enabled = canEdit) {
                    Text(if (count == 0) "Tópicos · Todos" else "Tópicos selecionados · $count")
                }
                }
            }
            HorizontalDivider()
        }
        if (!loading && visible.isEmpty()) item { Text(if (query.isBlank()) "Nenhum canal encontrado nesta conta." else "Nenhum canal corresponde à busca.") }
    }
}

@Composable
internal fun ChannelSyncLogsPanel(drive: Long, backups: ChannelBackups = koinInject()) {
    var query by rememberSaveable(drive) { mutableStateOf("") }
    var onlyProblems by rememberSaveable(drive) { mutableStateOf(false) }
    var error by remember(drive) { mutableStateOf("") }
    val logs by remember(drive, backups) {
        backups.logs(drive).catch { error = it.message ?: "Falha ao carregar logs" }
    }.collectAsStateWithLifecycle(emptyList())
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    val visible = logs.asReversed().filter {
        (!onlyProblems || it.level != "INFO") && (it.channel.contains(query, true) || it.message.contains(query, true))
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Últimos 200 eventos desta conta e unidade, salvos entre sessões. Atualização automática durante a sincronização.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(query, { query = it }, label = { Text("Buscar nos logs") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            FilterChip(selected = onlyProblems, onClick = { onlyProblems = !onlyProblems }, label = { Text("Somente avisos e erros") })
        }
        if (error.isNotBlank()) item { Text(error, color = MaterialTheme.colorScheme.error) }
        if (visible.isEmpty()) item { Text(if (logs.isEmpty()) "Nenhuma sincronização registrada ainda." else "Nenhum registro corresponde aos filtros.") }
        items(visible) { entry ->
            Card(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${dateFormat.format(Date(entry.time))} · ${entry.level}", style = MaterialTheme.typography.labelMedium,
                            color = if (entry.level == "ERRO") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        if (entry.channel.isNotBlank()) Text(entry.channel, style = MaterialTheme.typography.titleSmall)
                        Text(entry.message, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicPicker(chat: BackupChannel, initial: Set<Long>, service: ChannelBackups, editable: Boolean,
    dismiss: () -> Unit, apply: (Set<Long>) -> Unit) {
    var list by remember(chat.id) { mutableStateOf<List<com.drdisagree.diskgram.core.telegram.TopicInfo>?>(null) }
    var selected by remember(chat.id) { mutableStateOf(initial) }
    var all by remember(chat.id) { mutableStateOf(initial.isEmpty()) }
    var failed by remember(chat.id) { mutableStateOf(false) }
    var query by remember(chat.id) { mutableStateOf("") }
    var attempt by remember(chat.id) { mutableIntStateOf(0) }
    LaunchedEffect(chat.id, attempt) {
        failed = false
        try { list = service.topics(chat.id).distinctBy { it.topicId } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(chat.title) }, text = {
        Column {
            Text("A seleção vale para a galeria e as cópias futuras neste aparelho. As cópias existentes serão mantidas.")
            when {
                failed -> TextButton({ attempt++ }) { Text("Falha ao carregar. Tentar novamente") }
                list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                list.isNullOrEmpty() -> Text("Nenhum tópico disponível.")
                else -> {
                    OutlinedTextField(query, { query = it }, label = { Text("Buscar tópico") }, singleLine = true)
                    FilterChip(all, { all = true; selected = emptySet() }, { Text("Todos, inclusive novos") })
                    if (!all && selected.isEmpty()) Text("Escolha um tópico ou use Todos.", color = MaterialTheme.colorScheme.error)
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(list.orEmpty().filter { it.name.contains(query, true) }, key = { it.topicId }) { topic ->
                            val checked = topic.topicId in selected
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                                all = false
                                selected = if (it) selected + topic.topicId else selected - topic.topicId
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, null)
                                Text(topic.name)
                            }
                        }
                    }
                }
            }
        }
    }, confirmButton = {
        Button({ apply(selected) }, enabled = editable && selected != initial && (all || selected.isNotEmpty()) && !list.isNullOrEmpty()) {
            Text(if (all) "Sincronizar todos" else "Sincronizar ${selected.size}")
        }
    }, dismissButton = { TextButton(dismiss) { Text("Cancelar") } })
}
