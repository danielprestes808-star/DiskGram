package com.drdisagree.diskgram.desktop.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

private object PhotoScript

@Composable
internal fun WindowsPhotoInsights(path: String, close: () -> Unit) {
    var result by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path) {
        result = try {
            withContext(Dispatchers.IO) {
                val photo = File(path)
                check(photo.isFile && photo.isAbsolute)
                val command = checkNotNull(PhotoScript::class.java.getResourceAsStream("/diskgram-photo.ps1"))
                    .bufferedReader().use { it.readText().removePrefix("\uFEFF") }
                val shell = File(System.getenv("SystemRoot"), "System32/WindowsPowerShell/v1.0/powershell.exe")
                val process = ProcessBuilder(shell.path, "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
                    "-Command", command).apply {
                        environment()["DG_PHOTO"] = photo.absolutePath
                        redirectError(ProcessBuilder.Redirect.DISCARD)
                    }.start()
                try {
                    val reader = async(Dispatchers.IO) { process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } }
                    try {
                        check(runInterruptible { process.waitFor(40, TimeUnit.SECONDS) } && process.exitValue() == 0)
                        reader.await().trim()
                    } finally { if (process.isAlive) process.destroyForcibly() }
                } finally { process.inputStream.close() }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { "Não foi possível analisar a foto. Confira o arquivo local e os idiomas instalados no Windows." }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Análise da foto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Leitura de texto e detecção de rostos no Windows. A contagem é uma estimativa.")
                if (result == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                result?.let { SelectionContainer { Text(it) } }
            }
        }, confirmButton = { TextButton(close) { Text("Fechar") } })
}
