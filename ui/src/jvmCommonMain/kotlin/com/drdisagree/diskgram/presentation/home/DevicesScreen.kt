package com.drdisagree.diskgram.presentation.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.drdisagree.diskgram.domain.repository.TransferRepository
import com.drdisagree.diskgram.domain.model.TransferSection
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import org.koin.compose.koinInject
import com.drdisagree.diskgram.data.repository.Continuity
import com.drdisagree.diskgram.data.repository.LinkAction
import com.drdisagree.diskgram.core.telegram.LinkedSession
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.data.repository.ChannelBackups
import com.drdisagree.diskgram.domain.repository.SyncRepository
import com.drdisagree.diskgram.domain.repository.CacheRepository

@Composable
internal fun DevicesScreen(navigate: (Route) -> Unit) {
    val vm = koinViewModel<HomeViewModel>()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val drive = state.activeChannel
    val scope = rememberCoroutineScope()
    val connect = koinInject<Continuity>()
    val linked by connect.state.collectAsStateWithLifecycle()
    val networkPermission = com.drdisagree.diskgram.presentation.platform.LocalNetworkPermission.current
    var nearby by remember(drive?.chatId, linked.localId) { mutableStateOf(false) }
    if (nearby && drive != null && linked.enabled && linked.drive == drive.chatId) {
        NearbyDialog(linked, connect, drive.chatId) { nearby = false }
    }
    val sync = koinInject<SyncRepository>()
    val channels = koinInject<ChannelBackups>()
    val cache = koinInject<CacheRepository>()
    val usage by remember(cache) { cache.observeStats() }.collectAsStateWithLifecycle(null)
    val syncing by sync.syncing.collectAsStateWithLifecycle(false)
    val channelStatus by channels.status.collectAsStateWithLifecycle()
    var running by remember { mutableStateOf(false) }
    var result by remember(drive?.chatId) { mutableStateOf("") }
    var confirm by remember(drive?.chatId) { mutableStateOf(false) }
    if (confirm && drive != null) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Sincronizar o histórico?") },
        text = { Text("O DiskGram salvará um registro criptografado nesta unidade do Telegram com as visualizações, favoritos, álbuns dos canais e posições de reprodução. Ative nos outros aparelhos da mesma conta com a mesma chave. Desativar interrompe as trocas futuras e mantém os registros existentes.") },
        confirmButton = { Button({ confirm = false; scope.launch { connect.sync(drive.chatId, true) } }) { Text("Ativar") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })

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
                Text("Nuvem", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall)
                com.drdisagree.diskgram.presentation.settings.SettingsShortcut()
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(connection, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Text(drive?.displayName ?: "Selecione uma unidade", style = MaterialTheme.typography.titleLarge)
                    if (drive != null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((title, count) in listOf("Salvos" to state.backedUpCount, "Na fila" to state.pendingCount, "Falhas" to state.failedCount)) {
                                Surface(onClick = { navigate(Route.Transfers) }, modifier = Modifier.weight(1f),
                                    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(count.toString(), style = MaterialTheme.typography.titleLarge,
                                            color = if (title == "Falhas" && count.toLong() > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                                        Text(title, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                        Text(if (state.autoBackupEnabled) "Backup automático ativo" else "Backup automático desativado")
                        state.lastBackupAt?.let { Text("Último backup · " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)), style = MaterialTheme.typography.bodySmall) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ navigate(Route.Channels) }) { Text("Unidades") }
                    val handler = androidx.compose.ui.platform.LocalUriHandler.current
                    TextButton({
                        runCatching { handler.openUri("https://danielprestes808-star.github.io/DiskGram/web.html") }
                            .onFailure { result = "Não foi possível abrir o navegador." }
                    }) { Text("DiskGram Web") }
                    }
                    if (drive != null) LocalExplorerDriveControls.current()
                }
            }
        }
        item { SessionsPanel() }
        if (drive != null) {
            item { key(drive.chatId) { ActivityJournal(drive.chatId) { navigate(Route.Transfers) } } }
            item {
                val enabled = linked.drive == drive.chatId && linked.enabled
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("DiskGram Connect", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            Switch(enabled, enabled = !linked.busy, onCheckedChange = { value ->
                                if (value) confirm = true else scope.launch { connect.sync(drive.chatId, false) }
                            })
                        }
                        Text("Continue os vídeos dos canais e compartilhe favoritos e marcações de leitura entre aparelhos.")
                        if (linked.drive == drive.chatId) {
                            if (linked.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (linked.message.isNotBlank()) Text(linked.message, color = MaterialTheme.colorScheme.primary)
                            if (enabled) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Recuperar canais e supergrupos", Modifier.weight(1f))
                                    Switch(linked.library, enabled = !linked.busy, onCheckedChange = { value ->
                                        scope.launch { connect.sync(drive.chatId, library = value) }
                                    })
                                }
                                Text("Ative nos dois aparelhos para compartilhar seleções e aparência com a chave da unidade. A galeria importa novas fontes permitidas sem ativar cópias. Desmarcações ficam neste aparelho.", style = MaterialTheme.typography.bodySmall)
                                var notice by remember { mutableStateOf("") }
                                if (notice.isNotBlank()) Text(notice)
                                if (linked.peers.any { it.paired }) {
                                    Button({ networkPermission.request { allowed ->
                                        nearby = allowed
                                        if (!allowed) result = "Permita o acesso à rede local para transferir entre aparelhos."
                                    } }) {
                                        Text(if (linked.peers.any { it.nearby != null }) "Receber arquivo na rede local" else "Transferir pela rede local")
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Atividade em segundo plano", Modifier.weight(1f))
                                    Switch(checked = linked.backgroundActivity, enabled = !linked.busy, onCheckedChange = { active ->
                                        scope.launch { connect.sync(drive.chatId, backgroundActivity = active) }
                                    })
                                }
                                Text("Atualiza o registro dos aparelhos pareados periodicamente. O sistema pode adiar as consultas para economizar bateria.", style = MaterialTheme.typography.bodySmall)
                                DeviceIdentity(linked, connect, drive.chatId, scope)
                                LinkPanel(linked, connect, drive.chatId, scope, channels)
                                linked.peers.forEach { peer ->
                                    val name = peer.alias.ifBlank { if (peer.label == "PHONE") "Celular" else "Computador" }
                                    peer.note?.let { note ->
                                        androidx.compose.foundation.text.selection.SelectionContainer {
                                            Text("Recado de $name · $note", color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Text("$name · ${peer.id.take(6)} · registro de ${DateFormat.getDateTimeInstance().format(Date(peer.updated))}")
                                }
                                linked.peers.filter { linked.library && it.sources != null }.forEach { peer ->
                                    TextButton({
                                        scope.launch {
                                            notice = if (runCatching { connect.restoreLayout(drive.chatId, peer) }.getOrDefault(false))
                                                "Aparência, ordenação, idiomas do player e fixados restaurados." else "Atualize e tente novamente."
                                        }
                                    }) { Text("Restaurar aparência e player de ${peer.id.take(6)} · ${peer.sources} fontes") }
                                }
                                if (linked.library) {
                                    Text("Seguir um aparelho substitui automaticamente a aparência, a ordenação, os idiomas do player e os canais fixados deste aparelho. Não muda pastas de backup.", style = MaterialTheme.typography.bodySmall)
                                    linked.peers.filter { it.paired && it.sources != null && it.id != linked.followDevice }.forEach { peer ->
                                        TextButton({ scope.launch { connect.sync(drive.chatId, followDevice = peer.id) } }, enabled = !linked.busy) {
                                            Text("Seguir ajustes de " + peer.alias.ifBlank { peer.id.take(6) })
                                        }
                                    }
                                    if (linked.followDevice.isNotEmpty()) TextButton({
                                        scope.launch { connect.sync(drive.chatId, followDevice = "") }
                                    }, enabled = !linked.busy) { Text("Parar de seguir " + linked.followDevice.take(6)) }
                                }
                                TextButton({ scope.launch { connect.sync(drive.chatId) } }, enabled = !linked.busy) {
                                    Text("Sincronizar agora")
                                }
                            }
                        }
                        TextButton({ navigate(Route.SettingsSection(SettingsSectionType.SECURITY.name)) }) {
                            Text("Segurança e recuperação")
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        var details by androidx.compose.runtime.saveable.rememberSaveable(drive.chatId) { mutableStateOf(false) }
                        Text("Diagnóstico", style = MaterialTheme.typography.titleLarge)
                        TextButton({ details = !details }) { Text(if (details) "Ocultar detalhes" else "Ver cobertura e recuperação") }
                        if (details) {
                            CoveragePanel(drive.chatId, sync)
                            RecoveryPanel(drive, navigate)
                        }
                        Text(if (syncing || channelStatus.busy) "Sincronização em andamento" else "Sem sincronização em andamento")
                        Text("${state.localOnlyCount} apenas locais · ${drive.lockedFiles} bloqueados")
                        if (channelStatus.failed && channelStatus.drive == drive.chatId) Text(channelStatus.text,
                            color = MaterialTheme.colorScheme.error, maxLines = 3)
                        usage?.let { Text("Cache · ${it.totalBytes / 1048576} MB") }
                        if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (result.isNotBlank()) Text(result)
                        Button(enabled = !running && !syncing && !channelStatus.busy, onClick = {
                            scope.launch {
                                running = true
                                try {
                                    val stats = sync.fullResync().getOrNull()
                                    cache.refreshStats()
                                    if (linked.enabled && linked.drive == drive.chatId) connect.sync(drive.chatId)
                                    result = if (stats == null) "Falha na conferência. Verifique sua conexão e o registro de sincronização."
                                        else "${stats.inserted} adicionados · ${stats.updated} atualizados · ${stats.lockedFiles} bloqueados"
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { result = "Diagnóstico incompleto. Consulte o registro de sincronização." }
                                finally { running = false }
                            }
                        }) { Text("Conferência completa do catálogo") }
                        if (channelStatus.failed) TextButton({ channels.syncNow(drive.chatId) }, enabled = !channelStatus.busy) {
                            Text("Tentar sincronizar canais")
                        }
                        if (state.pendingCount > 0 || state.failedCount > 0) TextButton({ navigate(Route.Transfers) }) {
                            Text("Revisar transferências")
                        }
                        TextButton({ navigate(Route.Arrivals) }) { Text("Revisar duplicados e memórias") }
                    }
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

@Composable
private fun SessionsPanel() {
    val client = koinInject<TelegramClient>()
    var expanded by remember { mutableStateOf(false) }
    var identity by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<LinkedSession?>(null) }
    var sessions by remember { mutableStateOf(emptyList<LinkedSession>()) }
    var problem by remember { mutableStateOf("") }
    var request by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(expanded, request) {
        if (!expanded) return@LaunchedEffect
        busy = true
        try {
            val user = client.getCurrentUser()
            identity = user.firstName + " · DG-" + java.security.MessageDigest.getInstance("SHA-256")
                .digest("DiskGram/profile/${user.id}".toByteArray()).take(6).joinToString("") { "%02X".format(it) }
            sessions = client.linkedSessions()
            problem = ""
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { problem = "Falha ao consultar as sessões do Telegram." }
        finally { busy = false }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Aparelhos conectados", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton({ expanded = !expanded }, enabled = !busy) { Text(if (expanded) "Recolher" else "Consultar") }
            }
            if (expanded) {
                if (identity.isNotBlank()) Text(identity, style = MaterialTheme.typography.titleMedium)
                Text("Confira se o código DG é igual nos aparelhos. Para conectar outro, entre na mesma conta pelo QR do Telegram e restaure a chave da unidade em Segurança.")
                Text("Sessões do Telegram com o mesmo identificador de aplicativo. A hora indica a última atividade.", style = MaterialTheme.typography.bodySmall)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                sessions.forEach { session ->
                    HorizontalDivider()
                    Text(session.model + if (session.current) " · este aparelho" else "")
                    Text(session.app + " · " + DateFormat.getDateTimeInstance().format(Date(session.lastActive)),
                        style = MaterialTheme.typography.bodySmall)
                    if (!session.current) TextButton({ pending = session }, enabled = !busy) { Text("Desvincular") }
                }
                if (problem.isNotBlank()) Text(problem, color = MaterialTheme.colorScheme.error)
                TextButton({ request++ }, enabled = !busy) { Text("Atualizar lista") }
            }
        }
    }
    pending?.let { session ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("Desvincular ${session.model}?") },
            text = { Text("Isso encerra a sessão do Telegram de ${session.app} nesse aparelho. Arquivos já baixados poderão continuar acessíveis.") },
            dismissButton = { TextButton({ pending = null }) { Text("Cancelar") } },
            confirmButton = { TextButton({
                pending = null
                busy = true
                scope.launch {
                    try {
                        client.unlinkSession(session.id)
                        sessions = sessions.filterNot { it.id == session.id }
                        problem = ""
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { problem = "O Telegram não confirmou a desvinculação. Atualize a lista." }
                    finally { busy = false }
                }
            }) { Text("Encerrar sessão") } })
    }
}

@Composable
internal fun ActivityJournal(drive: Long, compact: Boolean = false, openTransfers: () -> Unit) {
    var show by remember { mutableStateOf(false) }
    val connect by koinInject<Continuity>().state.collectAsStateWithLifecycle()
    val peers = connect.peers.filter { connect.drive == drive && it.paired }
    val pending = peers.count { it.requested != null || it.nearby != null }
    if (compact) IconButton({ show = true }) {
        BadgedBox(badge = { if (pending > 0) Badge { Text(pending.toString()) } }) {
            Icon(Icons.Filled.Notifications, "Notificações e atividade")
        }
    } else OutlinedButton({ show = true }) { Text(if (pending > 0) "Notificações · $pending pedidos" else "Notificações e atividade") }
    if (!show) return
    val channels = koinInject<ChannelBackups>()
    val transfers = koinInject<TransferRepository>()
    var failedOnly by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val logs by remember(channels, drive) {
        channels.logs(drive).catch { unavailable = true }
    }.collectAsState(emptyList())
    val events = logs.takeLast(100).map {
        Triple(it.time, "Canal · " + it.message, it.level.lowercase() in listOf("error", "erro", "failed"))
    }.toMutableList()
    for ((section, label) in listOf(TransferSection.FAILED to "Falha", TransferSection.ACTIVE to "Em andamento",
        TransferSection.PAUSED to "Pausada", TransferSection.COMPLETED to "Concluída")) {
        val tasks by remember(transfers, section) {
            transfers.observeSection(section, 30).catch { unavailable = true }
        }.collectAsState(emptyList())
        events.addAll(tasks.map { Triple(it.updatedAt, "$label · " + it.displayName, section == TransferSection.FAILED) })
    }
    peers.forEach { peer ->
        val name = peer.alias.ifBlank { peer.id.take(6) }
        if (peer.requested != null) events.add(Triple(peer.requested ?: peer.updated, "$name · pedido de atualização", false))
        if (peer.nearby != null) events.add(Triple(peer.updated, "$name · convite de transferência", false))
        if (peer.note != null) events.add(Triple(peer.updated, "$name · recado no Connect", false))
    }
    var search by remember { mutableStateOf("") }
    val visible = events.filter { it.second.contains(search.trim(), ignoreCase = true) }.filter { !failedOnly || it.third }.sortedByDescending { it.first }
    val date = remember { java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault()) }
    AlertDialog(onDismissRequest = { show = false }, title = { Text("Notificações e atividade") },
        text = {
            Column {
                Text("Connect, canais desta unidade e transferências recentes do perfil.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(search, { search = it }, label = { Text("Filtrar atividade") }, singleLine = true)
                FilterChip(failedOnly, { failedOnly = !failedOnly }, { Text("Só falhas") })
                if (unavailable) Text("Parte do histórico está indisponível.")
                if (visible.isEmpty()) Text("Nenhum evento encontrado.")
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(visible) { event ->
                        Text(date.format(java.util.Date(event.first)), style = MaterialTheme.typography.labelSmall)
                        Text(event.second, modifier = Modifier.padding(bottom = 10.dp),
                            color = if (event.third) MaterialTheme.colorScheme.error else LocalContentColor.current)
                    }
                }
            }
        },
        confirmButton = { TextButton({ show = false }) { Text("Fechar") } },
        dismissButton = { TextButton({ show = false; openTransfers() }) { Text("Transferências") } })
}

@Composable
private fun DeviceIdentity(state: com.drdisagree.diskgram.data.repository.ConnectState, connect: Continuity, drive: Long, scope: kotlinx.coroutines.CoroutineScope) {
    var target by remember(drive) { mutableStateOf<String?>(null) }
    var text by remember(drive) { mutableStateOf("") }
    if (state.localId.isBlank()) return
    TextButton({ text = state.alias; target = "" }) {
        Text("Este aparelho · " + state.alias.ifBlank { state.localId.take(6) } + " · Renomear")
    }
    for (p in state.peers) {
        TextButton({ text = ""; target = p.id }) {
            Text("Enviar recado para " + p.alias.ifBlank { p.id.take(6) })
        }
    }
    target?.let { id ->
        AlertDialog(onDismissRequest = { target = null },
            title = { Text(if (id.isEmpty()) "Nome do aparelho" else "Recado entre aparelhos") },
            text = {
                Column {
                    if (id.isNotEmpty()) Text("Substitui seu último recado. Aparece por até 24 horas no destino. Os aparelhos com a mesma chave podem ler o registro. Evite dados sensíveis.")
                    OutlinedTextField(text, { text = it.take(if (id.isEmpty()) 40 else 2000) },
                        singleLine = id.isEmpty(), label = { Text(if (id.isEmpty()) "Nome" else "Texto ou link") })
                }
            },
            confirmButton = { Button({
                val content = text.trim()
                target = null
                scope.launch {
                    if (id.isEmpty()) connect.sync(drive, rename = content)
                    else connect.sync(drive, send = com.drdisagree.diskgram.data.repository.DeviceNote(id, content, System.currentTimeMillis()))
                }
            }, enabled = text.isNotBlank() && !state.busy) { Text(if (id.isEmpty()) "Salvar" else "Enviar") } },
            dismissButton = { TextButton({ target = null }) { Text("Cancelar") } })
    }
}

val LocalPairScanner = staticCompositionLocalOf<@Composable ((String) -> Unit) -> Unit> { {} }

@Composable
private fun LinkPanel(state: com.drdisagree.diskgram.data.repository.ConnectState, connect: Continuity,
    drive: Long, scope: kotlinx.coroutines.CoroutineScope, channels: ChannelBackups) {
    if (state.localId.isBlank()) return
    var entering by remember(drive) { mutableStateOf(false) }
    var code by remember(drive) { mutableStateOf("") }
    var seconds by remember(state.expires) { mutableLongStateOf(0L) }
    fun submit(action: LinkAction) {
        scope.launch { connect.sync(drive, link = action) }
    }
    LaunchedEffect(state.expires) {
        if (state.expires == 0L) return@LaunchedEffect
        var next = System.currentTimeMillis() + 15000
        while (true) {
            val now = System.currentTimeMillis()
            seconds = ((state.expires - now) / 1000).coerceAtLeast(0)
            if (now >= state.expires) {
                connect.sync(drive)
                break
            }
            if (now >= next) {
                connect.sync(drive)
                next = now + 15000
            }
            kotlinx.coroutines.delay(1000)
        }
    }
    Text("Pareamento", style = MaterialTheme.typography.titleMedium)
    Text("Use a mesma conta, unidade e chave nos dois aparelhos. O vínculo permite pedir uma atualização do catálogo ou dos canais. Cada pedido precisa ser aceito.", style = MaterialTheme.typography.bodySmall)
    if (state.code.isNotEmpty() && seconds > 0) {
        com.drdisagree.diskgram.presentation.components.QrCode("DG1:" + state.code, "Convite temporário", Modifier.size(210.dp))
        Text(state.code.chunked(4).joinToString("-"), style = MaterialTheme.typography.titleLarge)
        Text("Válido por $seconds segundos. Mostre apenas ao outro aparelho.")
        TextButton({ submit(LinkAction.Cancel) }, enabled = !state.busy) { Text("Cancelar convite") }
    } else {
        Row {
            TextButton({ submit(LinkAction.Invite) }, enabled = !state.busy) { Text("Gerar QR") }
            TextButton({ entering = true; code = "" }, enabled = !state.busy) { Text("Ler ou digitar código") }
        }
    }
    if (entering) AlertDialog(onDismissRequest = { entering = false },
        title = { Text("Parear aparelhos") }, text = {
            Column {
                LocalPairScanner.current { code = it.removePrefix("DG1:") }
                OutlinedTextField(code, { code = it.uppercase().removePrefix("DG1:").filter { c -> c.isLetterOrDigit() }.take(12) },
                    label = { Text("Código do outro aparelho") }, singleLine = true)
            }
        }, confirmButton = {
            Button({ entering = false; submit(LinkAction.Join(code)); code = "" },
                enabled = !state.busy && code.length == 12) { Text("Parear") }
        }, dismissButton = { TextButton({ entering = false }) { Text("Cancelar") } })
    val repository = koinInject<SyncRepository>()
    val updating by repository.syncing.collectAsStateWithLifecycle(false)
    var result by remember(drive) { mutableStateOf("") }
    val syncing by channels.status.collectAsStateWithLifecycle()
    var live by remember(drive, state.localId) { mutableStateOf(false) }
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (state.peers.any { it.paired }) {
        FilterChip(live, { live = !live }, { Text(if (live) "Parar acompanhamento" else "Acompanhar aparelhos") })
        Text("Enquanto esta tela estiver aberta, o acompanhamento consulta pedidos a cada 20 segundos e atualiza seu registro criptografado a cada minuto. Ative nos dois aparelhos.", style = MaterialTheme.typography.bodySmall)
        LaunchedEffect(drive, live, state.localId) {
            while (live) {
                connect.sync(drive, announce = true)
                clock = System.currentTimeMillis()
                kotlinx.coroutines.delay(20_000)
            }
        }
    }
    if (result.isNotEmpty()) Text(result)
    for (peer in state.peers.filter { it.paired || it.pendingLink }) {
        val label = peer.alias.ifBlank { peer.id.take(6) }
        Text(if (peer.paired) "$label · pareado" else "$label · vínculo sem confirmação")
        if (live && peer.paired) {
            val age = clock - peer.updated
            Text(when {
                age < -30_000 -> "Confira o relógio do outro aparelho"
                age <= 100_000 -> "Atividade recente · ${age.coerceAtLeast(0) / 1000} s"
                else -> "Sem sinal recente · última atividade há ${age / 60000} min"
            }, style = MaterialTheme.typography.bodySmall)
        }
        if (peer.reply.isNotBlank()) Text(peer.reply)
        if (peer.paired && peer.reply == "Aguardando resposta") {
            TextButton({ submit(LinkAction.Withdraw(peer.id)) }, enabled = !state.busy) { Text("Cancelar pedido") }
        } else if (peer.paired) {
            var expanded by remember(peer.id) { mutableStateOf(false) }
            Box {
                OutlinedButton({ expanded = true }, enabled = !state.busy) { Text("Pedir atualização") }
                DropdownMenu(expanded, { expanded = false }) {
                    DropdownMenuItem({ Text("Catálogo de arquivos · 5.7+") }, {
                        expanded = false
                        submit(LinkAction.Request(peer.id, catalog = true))
                    })
                    DropdownMenuItem({ Text("Canais selecionados") }, {
                        expanded = false
                        submit(LinkAction.Request(peer.id))
                    })
                }
            }
        }
        TextButton({ submit(LinkAction.Forget(peer.id)) }, enabled = !state.busy) { Text("Remover vínculo") }
        peer.requested?.let { timestamp ->
            Text(if (peer.catalogRequested) "$label pediu para atualizar o catálogo de arquivos neste aparelho." else "$label pediu para sincronizar os canais já selecionados neste aparelho.")
            Row {
                Button({
                    if (peer.catalogRequested) scope.launch {
                        result = "Atualizando catálogo…"
                        result = try {
                            repository.fullResync().getOrNull()?.let { "Catálogo atualizado · ${it.inserted} novos arquivos" }
                                ?: "Falha ao atualizar catálogo"
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { "Falha ao atualizar catálogo" }
                    } else channels.syncNow(drive)
                    submit(LinkAction.Answer(peer.id, timestamp, true))
                }, enabled = !state.busy && !updating && !syncing.busy) { Text("Aceitar e iniciar") }
                TextButton({ submit(LinkAction.Answer(peer.id, timestamp, false)) }, enabled = !state.busy) { Text("Recusar") }
            }
        }
    }
}

@Composable
private fun CoveragePanel(drive: Long, sync: SyncRepository) {
    var expanded by remember(drive) { mutableStateOf(false) }
    OutlinedButton({ expanded = !expanded }) {
        Text(if (expanded) "Ocultar contagem" else "Conferir mídias por origem")
    }
    if (!expanded) return
    val rows by remember(drive) { sync.mediaCoverage(drive) }.collectAsStateWithLifecycle(null)
    val counts = rows ?: return LinearProgressIndicator(Modifier.fillMaxWidth())
    Text("Mídias com backup nesta unidade, incluindo arquivos ocultos e arquivados. A contagem pode ser diferente da galeria.",
        style = MaterialTheme.typography.bodySmall)
    for ((origin, title) in listOf("COMPUTER" to "Computador", "PHONE" to "Celular",
        "SYNC_CHANNEL" to "Canais", "UNKNOWN" to "Origem não identificada")) {
        val row = counts.firstOrNull { it.origin == origin }
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text("${row?.photos ?: 0} fotos · ${row?.videos ?: 0} vídeos · ${row?.audio ?: 0} áudios",
            style = MaterialTheme.typography.bodyMedium)
    }
    Text("Se faltarem itens, confira a unidade e a chave nos dois aparelhos e execute a conferência completa.", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun RecoveryPanel(drive: com.drdisagree.diskgram.domain.model.DriveChannel, navigate: (Route) -> Unit) {
    val transfers = koinInject<TransferRepository>()
    val backup = koinInject<com.drdisagree.diskgram.domain.repository.BackupRepository>()
    val settings = koinInject<com.drdisagree.diskgram.domain.repository.SettingsRepository>()
    val repositories = koinInject<com.drdisagree.diskgram.domain.repository.ChannelRepository>()
    val scope = rememberCoroutineScope()
    val missing by remember(drive.chatId) { transfers.missingBackupCount(drive.chatId) }.collectAsStateWithLifecycle(0)
    val session by remember(backup) { backup.observeActiveSession() }.collectAsStateWithLifecycle(null)
    val folders = drive.activeBackupFolders
    var confirm by remember(drive.chatId, folders) { mutableStateOf(false) }
    var working by remember(drive.chatId) { mutableStateOf(false) }
    var feedback by remember(drive.chatId) { mutableStateOf("") }
    Text("${drive.fileCount} arquivos no catálogo · ${folders.size} pastas de backup ativas")
    if (missing > 0) {
        Text("$missing envios sem registro de arquivo", color = MaterialTheme.colorScheme.error)
        Text("A fila perdeu a referência aos originais. Uma nova busca nas pastas ativas pode localizar arquivos ainda disponíveis. O histórico de falhas será mantido.",
            style = MaterialTheme.typography.bodyMedium)
        var candidates by remember(drive.chatId, missing) {
            mutableStateOf<List<com.drdisagree.diskgram.domain.repository.BackupCandidate>?>(null)
        }
        var checking by remember(drive.chatId) { mutableStateOf(false) }
        OutlinedButton({
            checking = true
            scope.launch {
                try { candidates = transfers.backupCandidates(drive.chatId) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { feedback = "Não foi possível comparar o histórico." }
                finally { checking = false }
            }
        }, enabled = !checking) { Text(if (checking) "Comparando…" else "Comparar com backups posteriores") }
        candidates?.let { rows ->
            AlertDialog(onDismissRequest = { candidates = null },
                title = { Text("Possíveis cópias") },
                text = {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Text("${rows.count { it.matches == 1 }} com uma cópia possível · ${rows.count { it.matches > 1 }} com várias · ${(missing - rows.size).coerceAtLeast(0)} sem correspondência")
                            Text("Mesmo nome e tamanho em backups posteriores. A identidade do original não pôde ser confirmada. Nenhum arquivo foi alterado.", style = MaterialTheme.typography.bodySmall)
                        }
                        items(rows.size) { index ->
                            val row = rows[index]
                            Text("${row.matches} × ${row.displayName}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }, confirmButton = { TextButton({ candidates = null }) { Text("Fechar") } })
        }
        TextButton({ navigate(Route.Transfers) }) { Text("Ver transferências") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ navigate(Route.SettingsSection(SettingsSectionType.BACKUP.name)) }) { Text("Pastas") }
        if (folders.isNotEmpty()) Button({ confirm = true }, enabled = !working && session == null) {
            Text(if (working) "Verificando…" else "Refazer busca")
        }
    }
    if (feedback.isNotBlank()) Text(feedback)
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Buscar e enviar arquivos?") },
        text = { Text("O backup da unidade ${drive.displayName} vai verificar ${folders.size} pastas ativas e enviar todos os arquivos pendentes permitidos, inclusive novos. Isso pode consumir dados.") },
        confirmButton = { Button({
            confirm = false
            working = true
            scope.launch {
                try {
                    val current = settings.preferences.first()
                    if (current.storageChatId != drive.chatId || repositories.activeBackupFolders(drive.chatId) != folders) {
                        feedback = "A unidade ou as pastas mudaram. Revise a seleção."
                    } else {
                        val result = backup.startBackup(com.drdisagree.diskgram.domain.model.BackupTrigger.MANUAL)
                        feedback = when (result) {
                            is com.drdisagree.diskgram.core.common.AppResult.Success ->
                                if (result.value == null) "Nenhum arquivo pendente encontrado." else "Backup iniciado. Acompanhe em Transferências."
                            else -> "O backup não começou. Confira as permissões e o registro."
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { feedback = "Não foi possível verificar as pastas." }
                finally { working = false }
            }
        }) { Text("Iniciar backup") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
}
