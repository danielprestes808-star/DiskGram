package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.InputStream

internal data class Cue(val start: Long, val end: Long, val text: String)

internal fun captions(stream: InputStream): List<Cue> {
    val bytes = stream.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(out.size() + count <= 4_194_304)
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    }
    val time = Regex("""(?:(\d{1,3}):)?(\d{2}):(\d{2})[,.](\d{3})""")
    val tags = Regex("<[^>\\n]{1,100}>")
    fun ms(match: MatchResult): Long {
        val (_, h, m, s, fraction) = match.groupValues
        return (((h.toLongOrNull() ?: 0L) * 60 + m.toLong()) * 60 + s.toLong()) * 1000 + fraction.toLong()
    }
    return bytes.decodeToString().replace("\r\n", "\n").replace('\r', '\n').trimStart('\uFEFF')
        .split(Regex("\n[ \t]*\n")).mapNotNull { block ->
            val lines = block.lines()
            val index = lines.indexOfFirst { "-->" in it }
            if (index < 0) return@mapNotNull null
            val bounds = lines[index].split("-->", limit = 2)
            val start = ms(time.find(bounds[0]) ?: return@mapNotNull null)
            val end = ms(time.find(bounds[1]) ?: return@mapNotNull null)
            val text = lines.drop(index + 1).joinToString("\n").replace(tags, "").trim()
            if (end > start && text.isNotBlank()) Cue(start, end, text.take(600)) else null
        }.sortedBy { it.start }.also { require(it.isNotEmpty()) }
}

@Composable
fun BoxScope.ExternalCaptions(controls: Boolean, position: () -> Long,
    choose: (callback: (() -> InputStream) -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    var cues by remember { mutableStateOf(emptyList<Cue>()) }
    var label by remember { mutableStateOf("") }
    var delayMs by remember { mutableLongStateOf(0L) }
    var adjust by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val clock by rememberUpdatedState(position)
    LaunchedEffect(cues) {
        label = ""
        while (cues.isNotEmpty()) {
            val now = clock() - delayMs
            val index = cues.binarySearchBy(now) { it.start }.let { if (it < 0) -it - 2 else it }
            label = cues.getOrNull(index)?.takeIf { now < it.end }?.text.orEmpty()
            delay(100)
        }
    }
    if (label.isNotEmpty()) Text(label, Modifier.align(Alignment.BottomCenter)
        .padding(bottom = if (controls) 128.dp else 30.dp).background(Color.Black.copy(alpha = .78f)).padding(6.dp),
        color = Color.White, textAlign = TextAlign.Center, maxLines = 4)
    if (controls) FilledTonalButton({
        if (cues.isNotEmpty()) adjust = true
        else choose { open ->
            scope.launch {
                loading = true
                failed = false
                try { cues = withContext(Dispatchers.IO) { captions(open()) }; delayMs = 0L }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed = true }
                finally { loading = false }
            }
        }
    }, modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 64.dp), enabled = !loading) {
        Text(when {
            failed -> "Erro · tente SRT/VTT UTF-8 até 4 MB"
            cues.isEmpty() -> "Legenda SRT/VTT"
            else -> "Ajustar legenda"
        })
    }
    if (adjust) AlertDialog(onDismissRequest = { adjust = false }, title = { Text("Sincronizar legenda") },
        text = {
            Column {
                Text(when {
                    delayMs > 0 -> "Legenda atrasada em $delayMs ms"
                    delayMs < 0 -> "Legenda adiantada em ${-delayMs} ms"
                    else -> "Tempo original"
                })
                Slider(delayMs.toFloat(), { delayMs = (it / 100).toLong() * 100 }, valueRange = -10000f..10000f)
                Row {
                    TextButton({ delayMs = (delayMs - 100).coerceAtLeast(-10000) }) { Text("−100 ms") }
                    TextButton({ delayMs = 0 }) { Text("Zerar") }
                    TextButton({ delayMs = (delayMs + 100).coerceAtMost(10000) }) { Text("+100 ms") }
                }
            }
        }, confirmButton = { Button({ adjust = false }) { Text("Concluir") } },
        dismissButton = { TextButton({ cues = emptyList(); adjust = false }) { Text("Remover legenda") } })
}
