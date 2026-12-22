package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.drdisagree.diskgram.presentation.platform.LocalMultiFilePicker
import kotlinx.coroutines.*
import kotlin.math.abs

internal data class PhotoSample(val name: String, val rgb: IntArray, val aspect: Double)
@Composable internal expect fun imageSampler(): (String) -> PhotoSample?

internal fun PhotoSample.similar(other: PhotoSample): Boolean {
    if (abs(aspect - other.aspect) > 0.05 * aspect || rgb.size != 256 || other.rgb.size != 256) return false
    var distance = 0
    for (i in rgb.indices) {
        for (shift in 0..16 step 8) distance += abs(((rgb[i] ushr shift) and 255) - ((other.rgb[i] ushr shift) and 255))
        if (distance > 256 * 3 * 12) return false
    }
    return true
}

@Composable
internal fun PhotoReview() {
    val picker = LocalMultiFilePicker.current
    val sample = imageSampler()
    var open by remember { mutableStateOf(false) }
    if (!open) {
        TextButton({ open = true }) { Text("Comparar") }
        return
    }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<Pair<String, List<String>>>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { open = false }, title = { Text("Revisar fotos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Selecione até 150 imagens. A comparação visual é local e aproximada. Nenhum arquivo será apagado.")
                if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodyMedium)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(rows) { (label, paths) ->
                        Text(label, style = MaterialTheme.typography.titleSmall)
                        paths.forEach { path ->
                            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                AsyncImage(path, null, Modifier.size(68.dp))
                                Text(androidSafeName(path), Modifier.padding(start = 8.dp), maxLines = 3)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({
            picker.pick { selected ->
                scope.launch {
                    if (selected.isEmpty()) return@launch
                    busy = true
                    rows = emptyList()
                    try {
                        val groups = mutableListOf<Pair<PhotoSample, MutableList<String>>>()
                        val screens = mutableListOf<String>()
                        var read = 0
                        for ((i,path) in selected.distinct().take(150).withIndex()) {
                            message = "Analisando imagem ${i+1}"
                            val image = withContext(Dispatchers.IO) {
                                try { sample(path) } catch (_: Exception) { null }
                            } ?: continue
                            read++
                            val found = groups.firstOrNull { it.first.similar(image) }
                            if (found == null) groups.add(image to mutableListOf(path)) else found.second.add(path)
                            if (listOf("screenshot","captura de tela","screen shot").any { image.name.contains(it,true) }) screens.add(path)
                        }
                        val close = groups.filter { it.second.size > 1 }
                        rows = close.mapIndexed { i,g -> "Semelhantes · grupo ${i+1}" to g.second.toList() } +
                            if (screens.isEmpty()) emptyList() else listOf("Capturas pelo nome" to screens.toList())
                        message = "$read analisadas · ${close.size} grupos · ${selected.size-read} ignoradas"
                    } finally { busy = false }
                }
            }
        }, enabled = !busy) { Text("Selecionar fotos") } },
        dismissButton = { TextButton({ open = false }) { Text("Fechar") } })
}
private fun androidSafeName(path: String) = path.substringAfterLast('/').substringAfterLast('\\').takeLast(90)
