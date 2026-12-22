package com.drdisagree.diskgram.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import com.drdisagree.diskgram.core.telegram.BackupChannel
import com.drdisagree.diskgram.data.repository.ChannelKind
import java.io.File
import javax.swing.JFileChooser
import kotlinx.coroutines.*

@Composable
private fun Check(label: String, value: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(value, change, enabled = enabled)
        Text(label)
    }
}

@Composable
private fun NumberOption(label: String, number: Int, enabled: Boolean, max: Int = 9999, change: (Int) -> Unit) {
    OutlinedTextField(if (number == 0) "" else number.toString(), { text ->
        if (text.isEmpty()) change(0)
        else text.toIntOrNull()?.takeIf { it in 0..max }?.let(change)
    }, label = { Text(label) }, singleLine = true, enabled = enabled, placeholder = { Text("0") },
        modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun DirectoryField(label: String, path: String, edit: Boolean, change: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(path, change, Modifier.weight(1f), enabled = edit, label = { Text(label) }, singleLine = true)
        TextButton(enabled = edit, onClick = {
            javax.swing.SwingUtilities.invokeLater {
                val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) change(chooser.selectedFile.absolutePath)
            }
        }) { Text("Escolher") }
    }
}

@Composable
internal fun ExplorerDriveButton(drive: WindowsExplorerDrive) {
    var visible by remember { mutableStateOf(false) }
    TextButton(onClick = { visible = true }) { Text("Explorador") }
    if (!visible) return
    val state by drive.state.collectAsState()
    val library by drive.library.collectAsState()
    val scope = rememberCoroutineScope()
    var page by remember { mutableIntStateOf(0) }
    var draft by remember(library, state.options) { mutableStateOf(state.options) }
    var letter by remember(library, state.letter) { mutableStateOf(state.letter) }
    var auto by remember(library, state.automatic) { mutableStateOf(state.automatic) }
    val edit = library != null && !state.mounted && !state.busy
    var confirmation by remember { mutableStateOf("") }
    var error by remember(library) { mutableStateOf("") }
    var local by remember(library) { mutableStateOf("") }
    var remote by remember(library) { mutableStateOf("") }
    var mode by remember { mutableStateOf(LinkMode.BACKUP) }
    fun save(mount: Boolean) {
        error = ""
        if (letter.length != 1 || letter == draft.mediaLetter || !safeSegment(draft.label)) {
            error = "Confira o nome e escolha letras diferentes entre D e Z."
            return
        }
        if (draft.nativeFolder && !File(draft.root).isAbsolute) {
            error = "Escolha uma pasta local para o Windows."
            return
        }
        scope.launch {
            drive.configure(letter, auto, draft)
            if (mount && drive.state.value.options == draft && drive.state.value.letter == letter) drive.toggle()
        }
    }

    DialogWindow(onCloseRequest = { visible = false }, title = "DiskGram · Explorador de Arquivos",
        state = androidx.compose.ui.window.rememberDialogState(width = 740.dp, height = 720.dp)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (state.mounted) "${state.options.label} (${state.letter}:) · ${state.backend}" else "Vincular ao Windows",
                    style = MaterialTheme.typography.headlineSmall)
                if (state.stats.isNotEmpty()) Text(state.stats, color = MaterialTheme.colorScheme.primary)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Unidade", "Mídias", "Pasta nativa", "Vínculos", "Desempenho", "Drop", "Revisar").forEachIndexed { i, title ->
                        FilterChip(page == i, { page = i }, { Text(title) })
                    }
                }
                if (page == 0 && edit) {
                    OutlinedButton({
                        val root = draft.root.ifBlank { File(System.getProperty("user.home"), "DiskGram").absolutePath }
                        draft = draft.copy(nativeFolder = true, root = root, continuous = false,
                            shortcut = true, cacheGB = if (draft.cacheGB == 0) 5 else draft.cacheGB)
                        auto = true
                    }) { Text("Preparar acesso sob demanda") }
                    Text("Preenche a pasta nativa, o atalho e a montagem automática. Confira o caminho e os vínculos antes de salvar.", style = MaterialTheme.typography.bodySmall)
                }
                if (state.mounted) Text("Desmonte para alterar a configuração.", style = MaterialTheme.typography.bodySmall)
                key(page) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (page) {
                            6 -> {
                                val reports by drive.reviews.collectAsState()
                                val copies by drive.duplicates.collectAsState()
                                Text("Após sincronizar os vínculos, escolha qual versão conservar. A versão substituída vai para o histórico. Restaurar cria uma cópia na pasta local, que poderá ser enviada pelo vínculo.")
                                if (reports.isEmpty()) Text("Sem vínculos sincronizados nesta montagem.")
                                reports.forEach { report ->
                                    Text(report.local.toString(),style = MaterialTheme.typography.titleMedium)
                                    TextButton({ scope.launch { drive.review(report) } }) { Text("Buscar duplicados locais por conteúdo") }
                                    report.engine.conflictsFound.forEach { conflict ->
                                        Text("Conflito · ${conflict.local} ↔ ${conflict.remote}")
                                        Row {
                                            if (report.mode != LinkMode.MIRROR) TextButton({scope.launch { drive.review(report,conflict,true) }}) { Text("Usar local") }
                                            if (report.mode != LinkMode.BACKUP) TextButton({scope.launch { drive.review(report,conflict,false) }}) { Text("Usar remoto") }
                                        }
                                    }
                                    report.engine.history.toList().forEach { version ->
                                        TextButton({scope.launch { drive.review(report,version=version) }}) { Text("Restaurar cópia · ${version.original} · ${version.path.fileName.toString().takeLast(8)}") }
                                    }
                                }
                                copies.forEach { Text("Duplicados\n$it") }
                            }
                            5 -> ConnectPanel(drive, state)
                            0 -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(draft.label, { draft = draft.copy(label = it.take(30)) },
                                        Modifier.weight(1f), enabled = edit, singleLine = true, label = { Text("Nome") })
                                    OutlinedTextField(letter, { letter = it.uppercase().filter { c -> c in 'D'..'Z' }.takeLast(1) },
                                        Modifier.width(130.dp), enabled = edit, singleLine = true, label = { Text("Letra D–Z") })
                                }
                                Check("Montar ao iniciar o DiskGram", auto, edit) { auto = it }
                                var profile by remember { mutableStateOf("") }
                                OutlinedTextField(profile,{profile = it.lowercase().filter { c -> c in 'a'..'z' || c in "0123456789_-" }.take(24)},label={Text("Outro perfil deste PC")}, singleLine=true)
                                TextButton({
                                    runCatching {
                                        val app = checkNotNull(System.getProperty("jpackage.app-path")) { "Use a versão instalada ou portátil." }
                                        ProcessBuilder(app,"--dg-profile=$profile").start()
                                    }.onFailure { error = it.message.orEmpty() }
                                }, enabled=profile.isNotEmpty()) { Text("Abrir outra conta em janela separada") }
                                Text("Use o mesmo nome para reabrir um perfil e escolha letras diferentes para cada conta.")
                                Check("Somente leitura em toda a unidade", draft.readOnly, edit) { draft = draft.copy(readOnly = it) }
                                Text("Com a unidade montada, fechar a janela mantém o aplicativo na bandeja. Use Sair para encerrar.")
                                Text("As conversas são sempre de leitura. Nas pastas pessoais, excluir envia o item à lixeira. O app limita exclusões, substituições e mudanças de nome em sequência.")
                                if (state.mounted) Row {
                                    TextButton({ drive.open() }) { Text("Abrir unidade") }
                                    TextButton(drive::pause) { Text(if (state.paused) "Retomar" else "Pausar rede e escritas") }
                                    TextButton({ scope.launch { drive.refresh() } }) { Text("Atualizar") }
                                }
                            }
                            1 -> {
                                val f = draft.filter
                                fun update(value: ExplorerFilter) { draft = draft.copy(filter = value) }
                                Check("Mostrar os canais da Galeria no Explorer", f.gallery, edit) { update(f.copy(gallery = it)) }
                                Text("Em Canais → Sincronizar todas as mídias, escolha quais fontes atuais e futuras serão indexadas. Conversas protegidas e mídias ocultas ficam fora do Explorer.")
                                OutlinedTextField(draft.mediaLetter, {
                                    draft = draft.copy(mediaLetter = it.uppercase().filter { c -> c in 'D'..'Z' }.takeLast(1))
                                }, label = { Text("Segunda letra só para mídias (opcional, requer WinFsp)") }, enabled = edit, singleLine = true)
                                Text("Tipos · nenhum marcado inclui todos")
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    listOf(ChannelKind.IMAGE to "Fotos", ChannelKind.VIDEO to "Vídeos", ChannelKind.GIF to "GIFs",
                                        ChannelKind.AUDIO to "Áudio", ChannelKind.FILE to "Arquivos").forEach { (kind, label) ->
                                        FilterChip(kind in f.kinds, {
                                            update(f.copy(kinds = if (kind in f.kinds) f.kinds - kind else f.kinds + kind))
                                        }, { Text(label) }, enabled = edit)
                                    }
                                }
                                NumberOption("Últimos dias · 0 inclui tudo", f.days, edit) { update(f.copy(days = it)) }
                                NumberOption("Tamanho mínimo em MB", f.minMB, edit) { update(f.copy(minMB = it)) }
                                NumberOption("Altura mínima em pixels", f.minHeight, edit) { update(f.copy(minHeight = it)) }
                                NumberOption("Duração mínima em minutos", f.minMinutes, edit) { update(f.copy(minMinutes = it)) }
                                Text("Conversas adicionais", style = MaterialTheme.typography.titleMedium)
                                Text("Marcar também indexa na Galeria. Desmarcar aqui remove apenas o vínculo adicional.")
                                library?.let { ConversationChoices(it, edit) }
                            }
                            2 -> {
                                Check("Criar arquivos sob demanda com o Windows Cloud Files", draft.nativeFolder, edit) {
                                    draft = draft.copy(nativeFolder = it)
                                }
                                Check("Menu de contexto de arquivos durante a montagem",draft.shellMenu,edit && draft.nativeFolder) { draft = draft.copy(shellMenu=it) }
                                Check("Fixar no Acesso rápido ao montar", draft.shortcut, edit && draft.nativeFolder) { draft = draft.copy(shortcut = it) }
                                Check("Baixar tudo e manter novos arquivos offline automaticamente", draft.continuous, edit && draft.nativeFolder) { draft = draft.copy(continuous = it) }
                                Text("O modo contínuo inclui arquivos pessoais e mídias. Reserva 512 MB e tenta novamente a cada ciclo. Desative-o para liberar espaço.")
                                DirectoryField("Pasta vazia em NTFS", draft.root, edit) { draft = draft.copy(root = it) }
                                Text("A pasta acompanha a montagem e cria entradas de leitura para arquivos pessoais e mídias selecionadas. Apenas uma cópia por conversa. Use Vínculos para enviar alterações.")
                                Text("Arquivos já baixados permanecem neste PC após desmontar, ocultar ou desmarcar. Não use uma pasta compartilhada. Itens antigos e conflitos são preservados.")
                                if (state.native) {
                                    TextButton({ drive.open(true) }) { Text("Abrir pasta nativa") }
                                    Row {
                                        Button({ confirmation = "PIN" }, enabled = !state.paused) { Text("Baixar tudo") }
                                        TextButton({ confirmation = "FREE" }, enabled = !draft.continuous) { Text("Liberar espaço") }
                                    }
                                }
                            }
                            3 -> {
                                Text("Vincule uma pasta local a uma pasta na raiz da unidade. A primeira sincronização começa ao montar e se repete a cada dois minutos.")
                                Text("Exclusões não são propagadas. Arquivos ausentes podem reaparecer. Alterações dos dois lados ficam em conflito. Versões substituídas são preservadas com prefixo .dg-previous-.")
                                draft.links.forEach { link ->
                                    Text("${link.local} · ${link.mode} · $letter:/${link.remote}")
                                    TextButton({ draft = draft.copy(links = draft.links - link) }, enabled = edit) { Text("Desvincular") }
                                }
                                DirectoryField("Pasta do computador", local, edit) { local = it }
                                OutlinedTextField(remote, { remote = it }, singleLine = true, enabled = edit, label = { Text("Nome da pasta na unidade") })
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    listOf(LinkMode.BACKUP to "Enviar", LinkMode.MIRROR to "Receber", LinkMode.BOTH to "Dois sentidos").forEach { (m, title) ->
                                        FilterChip(mode == m, { mode = m }, { Text(title) }, enabled = edit)
                                    }
                                }
                                Button({
                                    draft = draft.copy(links = draft.links + FolderLink(local, remote, mode))
                                    local = ""; remote = ""
                                }, enabled = edit && safeSegment(remote) && File(local).isAbsolute &&
                                    draft.links.none { it.remote.equals(remote,true) || it.local.equals(local,true) }) { Text("Adicionar vínculo") }
                            }
                            else -> {
                                Text("O cache de leitura do WinFsp pode manter dados locais em %LOCALAPPDATA%\\DiskGram\\Explorer. Ative em unidades de leitura ou na segunda letra. Limites por letra, sem afetar a pasta nativa.")
                                NumberOption("Cache inteligente em GB · 0 desativa", draft.cacheGB, edit) { draft = draft.copy(cacheGB = it) }
                                NumberOption("Retenção em dias", draft.cacheDays, edit, 365) { draft = draft.copy(cacheDays = it.coerceAtLeast(1)) }
                                NumberOption("Limite total do Explorador em MiB/s · 0 livre", draft.bandwidth, edit) { draft = draft.copy(bandwidth = it) }
                                Text("Horário dos vínculos · horas iguais permitem o dia todo")
                                NumberOption("Início (0–23)", draft.startHour, edit, 23) { draft = draft.copy(startHour = it) }
                                NumberOption("Fim (0–23)", draft.endHour, edit, 23) { draft = draft.copy(endHour = it) }
                            }
                        }
                    }
                }
                if (state.message.isNotBlank()) Text(state.message, maxLines = 3)
                if (state.activity.isNotBlank()) Text(state.activity, maxLines = 3)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ if (state.mounted) scope.launch { drive.toggle() } else save(true) },
                        enabled = library != null && !state.busy) { Text(if (state.mounted) "Desmontar" else "Salvar e montar") }
                    if (!state.mounted) OutlinedButton({ save(false) }, enabled = edit) { Text("Salvar") }
                    TextButton({ visible = false }) { Text("Fechar") }
                }
            }
            if (confirmation.isNotEmpty()) AlertDialog(onDismissRequest = { confirmation = "" },
                title = { Text(if (confirmation == "PIN") "Baixar a biblioteca inteira?" else "Liberar espaço local?") },
                text = { Text(if (confirmation == "PIN") "Inclui os arquivos pessoais e as mídias exibidas. Pode consumir muitos dados e espaço." else "Remove a fixação e libera o conteúdo local sincronizado da pasta nativa. Os arquivos remotos ficam intactos.") },
                confirmButton = { TextButton({
                    val action = confirmation
                    confirmation = ""
                    scope.launch { drive.refresh(action) }
                }) { Text("Confirmar") } },
                dismissButton = { TextButton({ confirmation = "" }) { Text("Cancelar") } })
        }
    }
}

@Composable
private fun ConversationChoices(lib: ExplorerConversations, edit: Boolean) {
    var chats by remember(lib) { mutableStateOf<List<BackupChannel>?>(null) }
    var selected by remember(lib) { mutableStateOf(emptySet<Long>()) }
    var search by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(lib) {
        try { chats = withContext(Dispatchers.IO) { lib.choices() }; selected = lib.selected().keys }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Falha ao listar conversas." }
    }
    OutlinedTextField(search, { search = it }, label = { Text("Buscar conversa") }, singleLine = true)
    if (chats == null && error.isEmpty()) LinearProgressIndicator()
    if (error.isNotBlank()) Text(error)
    LazyColumn(Modifier.heightIn(max = 230.dp)) {
        items(chats.orEmpty().filter { it.title.contains(search,true) }, key = { it.id }) { chat ->
            Check(chat.title, chat.id in selected, edit) { enabled ->
                scope.launch {
                    try { selected = withContext(Dispatchers.IO) { lib.select(chat, enabled); lib.selected().keys } }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Não foi possível salvar a conversa." }
                }
            }
        }
    }
}
