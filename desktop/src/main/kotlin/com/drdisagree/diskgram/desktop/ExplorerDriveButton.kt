package com.drdisagree.diskgram.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.drdisagree.diskgram.core.telegram.BackupChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ExplorerDriveButton(drive: WindowsExplorerDrive) {
    var visible by remember { mutableStateOf(false) }
    TextButton(onClick = { visible = true }) { Text("Explorador") }
    if (!visible) return
    val state by drive.state.collectAsState()
    val library by drive.library.collectAsState()
    val scope = rememberCoroutineScope()
    var chats by remember(library) { mutableStateOf<List<BackupChannel>?>(null) }
    var selected by remember(library) { mutableStateOf(emptySet<Long>()) }
    var showChats by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(library, showChats) {
        if (showChats) library?.let { lib ->
            try { chats = withContext(Dispatchers.IO) { lib.choices() }; selected = lib.selected().keys }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error = e.message.orEmpty() }
        }
    }
    AlertDialog(onDismissRequest = { visible = false }, title = { Text("Unidade do Windows") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(state.letter, { input ->
                input.uppercase().lastOrNull()?.takeIf { it in 'D'..'Z' }?.let { scope.launch { drive.configure(it.toString(), state.automatic) } }
            }, singleLine = true, enabled = !state.mounted && !state.busy, label = { Text("Letra da unidade (D–Z)") })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(state.automatic, { scope.launch { drive.configure(state.letter, it) } })
                Text("Montar ao iniciar o DiskGram")
            }
            TextButton(onClick = { showChats = !showChats }) { Text("Conversas para consultar") }
            if (showChats) {
                Text("As conversas selecionadas aparecem na unidade para leitura.")
                OutlinedTextField(search, { search = it }, label = { Text("Buscar conversa") }, singleLine = true)
                if (chats == null && error.isEmpty()) LinearProgressIndicator()
                LazyColumn(Modifier.heightIn(max = 210.dp)) {
                    items(chats.orEmpty().filter { it.title.contains(search,true) }, key = { it.id }) { chat ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(chat.id in selected, { enabled -> scope.launch {
                                library?.let { lib ->
                                    withContext(Dispatchers.IO) { lib.select(chat, enabled) }
                                    selected = lib.selected().keys
                                }
                            } })
                            Text(chat.title)
                        }
                    }
                }
            }
            if (state.mounted) TextButton(onClick = drive::open) { Text("Abrir ${state.letter}: no Explorador") }
            if (state.message.isNotBlank()) Text(state.message)
            if (error.isNotBlank()) Text(error)
        }
    }, confirmButton = {
        Button(onClick = { scope.launch { drive.toggle() } }, enabled = library != null && !state.busy) {
            Text(if (state.mounted) "Desmontar" else "Montar unidade")
        }
    }, dismissButton = { TextButton(onClick = { visible = false }) { Text("Fechar") } })
}
