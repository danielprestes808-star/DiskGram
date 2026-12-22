package com.drdisagree.diskgram.presentation.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.data.repository.*
import com.drdisagree.diskgram.presentation.platform.LocalFilePicker
import com.drdisagree.diskgram.presentation.platform.LocalFileSharer
import com.drdisagree.diskgram.presentation.platform.PickResult
import kotlinx.coroutines.*
import org.koin.compose.koinInject
import java.io.File

@Composable
internal fun NearbyDialog(state: ConnectState, connect: Continuity, drive: Long, close: () -> Unit) {
    val paths = koinInject<AppStoragePaths>()
    val root = remember(paths, drive, state.localId) {
        File(paths.filesDir, "received/$drive/" + java.util.UUID.nameUUIDFromBytes(state.localId.toByteArray()))
    }
    var shown by remember { mutableIntStateOf(20) }
    var remove by remember { mutableStateOf<File?>(null) }
    val picker = LocalFilePicker.current
    val share = LocalFileSharer.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var active by remember { mutableStateOf<NearbyTransfer?>(null) }
    var target by remember { mutableStateOf("") }
    var files by remember { mutableStateOf(emptyList<File>()) }
    var completed by remember { mutableStateOf<NearbyOffer?>(null) }
    val peers = state.peers.filter { it.paired }
    val current by rememberUpdatedState(state)

    fun refresh() {
        scope.launch {
            files = withContext(Dispatchers.IO) {
                root.listFiles().orEmpty().flatMap { dir ->
                    dir.listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".partial") }
                }.sortedByDescending { it.lastModified() }
            }
        }
    }
    LaunchedEffect(Unit) {
        refresh()
        while (isActive) {
            if (active == null) connect.sync(drive)
            delay(20_000)
        }
    }
    DisposableEffect(Unit) { onDispose { active?.close() } }
    LaunchedEffect(peers.map { it.id }, target) {
        if (target.isNotEmpty() && peers.none { it.id == target }) active?.close()
    }

    fun transfer(id: String, action: suspend (NearbyTransfer) -> String) {
        if (!scope.isActive || active != null || current.peers.none { it.id == id && it.paired }) return
        val task = NearbyTransfer()
        active = task
        target = id
        status = "Conectando…"
        scope.launch {
            try {
                status = withContext(Dispatchers.IO) { action(task) }
                refresh()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                status = "Transferência interrompida. Confira o Wi-Fi, a conexão do Telegram e o firewall. Peça um novo convite."
            } finally {
                task.close()
                active = null
                target = ""
            }
        }
    }

    remove?.let { file ->
        AlertDialog(onDismissRequest = { remove = null },
            title = { Text("Excluir a cópia recebida?") },
            text = { Text(file.name) },
            confirmButton = { Button({
                remove = null
                scope.launch {
                    val deleted = withContext(Dispatchers.IO) {
                        file.delete().also { if (it) file.parentFile?.delete() }
                    }
                    status = if (deleted) "Cópia excluída deste aparelho." else "Não foi possível excluir esta cópia."
                    refresh()
                }
            }) { Text("Excluir") } },
            dismissButton = { TextButton({ remove = null }) { Text("Cancelar") } })
    }
    AlertDialog(onDismissRequest = close, title = { Text("Rede local") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Abra esta janela nos dois aparelhos na mesma rede Wi-Fi. O convite passa pelo Connect e vale por 5 minutos. O arquivo segue pela rede local. Até 4 GB.")
                Text("Mantenha as duas janelas abertas até terminar. Os arquivos recebidos ficam no aparelho.", style = MaterialTheme.typography.bodySmall)
                if (status.isNotEmpty()) Text(status, color = MaterialTheme.colorScheme.primary)
                if (active != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                for (peer in peers) {
                    val label = peer.alias.ifBlank { if (peer.label == "PHONE") "Celular" else "Computador" }
                    Text("$label · ${peer.id.take(6)}", style = MaterialTheme.typography.titleMedium)
                    val incoming = peer.nearby
                    if (incoming != null && incoming.expires != completed?.expires && incoming.validFor(state.localId, System.currentTimeMillis())) {
                        Text("${incoming.name} · ${incoming.size} bytes")
                        Button({
                            transfer(peer.id) { task ->
                                task.receive(incoming, state.localId, root)
                                withContext(Dispatchers.Main) { completed = incoming }
                                "Recebido · ${incoming.name}"
                            }
                        }, enabled = active == null) { Text("Aceitar e receber") }
                    }
                    OutlinedButton({
                        picker.pick { choice ->
                            scope.launch {
                                if (choice is PickResult.Picked) {
                                    val source = File(choice.path)
                                    transfer(peer.id) { task ->
                                        val file = task.prepare(source, peer.id)
                                        try {
                                            check(connect.advertise(drive, state.localId, file))
                                            withContext(Dispatchers.Main) { status = "Aguardando confirmação de $label · ${file.name}" }
                                            if (task.serve(source, file)) "Recebimento confirmado por $label" else "Convite expirado."
                                        } finally { connect.withdraw(drive, file) }
                                    }
                                } else if (choice is PickResult.Unreadable) status = "Escolha um arquivo disponível neste aparelho."
                            }
                        }
                    }, enabled = active == null) { Text("Enviar arquivo") }
                }
                if (files.isNotEmpty()) Text("Recebidos recentes", style = MaterialTheme.typography.titleMedium)
                files.take(shown).forEach { file ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton({
                        runCatching { share.share(listOf(file.absolutePath), "*/*", "Salvar ou compartilhar") }
                            .onFailure { status = "Não foi possível abrir o arquivo." }
                    }, modifier = Modifier.weight(1f)) { Text(file.name) }
                    TextButton({ remove = file }) { Text("Excluir") }
                    }
                }
                if (files.size > shown) TextButton({ shown += 20 }) { Text("Mostrar mais") }
            }
        }, confirmButton = { TextButton(close) { Text(if (active == null) "Fechar" else "Cancelar transferência") } })
}
