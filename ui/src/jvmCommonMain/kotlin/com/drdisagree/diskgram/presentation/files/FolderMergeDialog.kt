package com.drdisagree.diskgram.presentation.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.drdisagree.diskgram.core.publish.PublishScheduler
import com.drdisagree.diskgram.data.repository.ActiveChannel
import com.drdisagree.diskgram.data.repository.FolderMerger
import kotlinx.coroutines.*
import org.koin.compose.koinInject

@Composable
internal fun FolderMergeDialog(parent: String?, close: () -> Unit) {
    val merger = koinInject<FolderMerger>()
    val channel = koinInject<ActiveChannel>()
    val publish = koinInject<PublishScheduler>()
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf(emptyList<FolderMerger.Group>()) }
    var selected by remember { mutableStateOf(emptySet<FolderMerger.Group>()) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(parent) {
        try {
            groups = withContext(Dispatchers.IO) { merger.preview(requireNotNull(channel.id()),parent) }
            if (groups.isEmpty()) message = "Nenhum grupo de pastas repetidas neste local."
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "Não foi possível consultar esta unidade." }
        finally { busy = false }
    }
    AlertDialog(onDismissRequest = { if (!busy) close() },
        title = { Text("Mesclar pastas") },
        text = {
            Column(Modifier.heightIn(max=430.dp)) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (message.isNotEmpty()) Text(message)
                else {
                    Text("Escolha os grupos deste local. Subpastas de mesmo nome serão unidas. Arquivos com nomes iguais recebem um número. A mesclagem não pode ser desfeita automaticamente.")
                    TextButton({ selected = if (selected.size == groups.size) emptySet() else groups.toSet() }) {
                        Text(if (selected.size == groups.size) "Desmarcar todos" else "Selecionar todos")
                    }
                    LazyColumn(Modifier.weight(1f,fill=false)) {
                        items(groups) { group ->
                            val checked = group in selected
                            Row(Modifier.fillMaxWidth().clickable {
                                selected = if (checked) selected - group else selected + group
                            }.padding(vertical=8.dp), verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(checked,null)
                                Column(Modifier.padding(start=10.dp)) {
                                    Text("${group.names.size} → ${group.title}",style=MaterialTheme.typography.titleSmall)
                                    Text(group.names.values.joinToString(" · "),style=MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (message.isNotEmpty()) TextButton(close) { Text("Fechar") }
            else Button(enabled=selected.isNotEmpty() && !busy, onClick={
                busy=true
                scope.launch {
                    try {
                        val count = withContext(Dispatchers.IO) {
                            merger.mergeSelected(requireNotNull(channel.id()),parent,selected.toList())
                        }
                        message = "Mesclagem concluída. $count pastas incorporadas, sem apagar arquivos."
                        runCatching { publish.kick() }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { message = "Não foi possível concluir. Reabra a prévia para verificar se as pastas mudaram." }
                    finally { busy=false }
                }
            }) { Text("Mesclar (${selected.size})") }
        },
        dismissButton = { if (!busy && message.isEmpty()) TextButton(close) { Text("Cancelar") } }
    )
}
