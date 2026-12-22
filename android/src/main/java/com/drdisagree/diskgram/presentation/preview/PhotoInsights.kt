package com.drdisagree.diskgram.presentation.preview

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun <T> Task<T>.resultOrThrow() = suspendCancellableCoroutine<T> { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

private fun loadPicture(path: String): Bitmap {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, options)
    require(options.outWidth > 0 && options.outHeight > 0)
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 2048) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    options.inJustDecodeBounds = false
    val source = requireNotNull(BitmapFactory.decodeFile(path, options))
    val exif = runCatching { ExifInterface(path) }.getOrNull() ?: return source
    if (exif.rotationDegrees == 0 && !exif.isFlipped) return source
    val matrix = Matrix().apply {
        if (exif.isFlipped) postScale(-1f, 1f)
        postRotate(exif.rotationDegrees.toFloat())
    }
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}

@Composable
internal fun PhotoInsights(path: String, close: () -> Unit) {
    var text by remember(path) { mutableStateOf<String?>(null) }
    var labels by remember(path) { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var location by remember(path) { mutableStateOf<String?>(null) }
    var faces by remember(path) { mutableStateOf<Int?>(null) }
    var mapError by remember(path) { mutableStateOf(false) }
    var error by remember(path) { mutableStateOf(false) }
    LaunchedEffect(path) {
        try {
            val picture = withContext(Dispatchers.IO) { loadPicture(path) }
            location = withContext(Dispatchers.IO) {
                runCatching { ExifInterface(path).latLong?.joinToString(",") }.getOrNull()
            }
            faces = withContext(Dispatchers.Default) {
                runCatching {
                    val width = picture.width.coerceAtMost(800) / 2 * 2
                    val height = (picture.height.toLong() * width / picture.width).toInt().coerceIn(1, 1600)
                    val sample = Bitmap.createScaledBitmap(picture, width, height, true)
                        .copy(Bitmap.Config.RGB_565, false)
                    try {
                        android.media.FaceDetector(width, height, 32).findFaces(sample, arrayOfNulls(32))
                    } finally { sample.recycle() }
                }.getOrNull()
            }
            val input = InputImage.fromBitmap(picture, 0)
            val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                text = reader.process(input).resultOrThrow().text.ifBlank { "Nenhum texto encontrado." }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { text = "Não foi possível ler o texto." }
            finally { reader.close() }
            val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            try {
                labels = labeler.process(input).resultOrThrow()
                    .filter { it.confidence >= .65f }.sortedByDescending { it.confidence }.take(12)
                    .joinToString(" · ") { it.text }.ifBlank { "Nenhuma sugestão." }
            } finally { labeler.close() }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Análise da foto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Análise no aparelho. As sugestões podem estar em inglês ou conter erros.")
                if (labels == null && !error) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error) Text("Análise incompleta. Confira se a foto está disponível neste aparelho.")
                faces?.let { Text("Rostos detectados na foto · $it (estimativa, até 32)") }
                location?.let { coordinates ->
                    Text("Ao abrir o mapa, as coordenadas serão compartilhadas com o aplicativo de mapas.")
                    OutlinedButton({
                        val uri = android.net.Uri.parse("geo:$coordinates?q=$coordinates")
                        mapError = runCatching {
                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                        }.isFailure
                    }) { Text("Ver local da foto no mapa") }
                    if (mapError) Text("Não foi possível abrir o mapa.")
                }
                labels?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                text?.let {
                    Text("Texto reconhecido", style = MaterialTheme.typography.titleMedium)
                    SelectionContainer { Text(it) }
                }
            }
        }, confirmButton = { TextButton(close) { Text("Fechar") } })
}
