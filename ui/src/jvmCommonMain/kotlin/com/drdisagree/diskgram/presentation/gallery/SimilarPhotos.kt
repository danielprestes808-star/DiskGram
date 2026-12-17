package com.drdisagree.diskgram.presentation.gallery

import com.drdisagree.diskgram.core.media.ThumbnailStore
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.abs

internal data class PhotoPrint(val edges: Long, val samples: IntArray) {
    fun matches(other: PhotoPrint): Boolean {
        if ((edges xor other.edges).countOneBits() > 8) return false
        var delta = 0
        for (i in samples.indices) {
            val a = samples[i]
            val b = other.samples[i]
            delta += abs((a and 255) - (b and 255)) +
                abs((a shr 8 and 255) - (b shr 8 and 255)) +
                abs((a shr 16 and 255) - (b shr 16 and 255))
        }
        return delta < samples.size * 3 * 24
    }
}

internal fun photoPrint(pixels: IntArray, width: Int, height: Int): PhotoPrint {
    val samples = IntArray(72) { i ->
        val x = ((i % 9 + 0.5) * width / 9).toInt()
        val y = ((i / 9 + 0.5) * height / 8).toInt()
        pixels[y * width + x]
    }
    fun light(p: Int) = (p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)
    var edges = 0L
    repeat(64) { bit ->
        val i = bit + bit / 8
        if (light(samples[i]) > light(samples[i + 1])) edges = edges or (1L shl bit)
    }
    return PhotoPrint(edges, samples)
}

internal suspend fun similarPhotos(ids: List<String>, store: ThumbnailStore): List<List<String>> =
    withContext(Dispatchers.IO) {
        val groups = mutableListOf<Pair<PhotoPrint, MutableList<String>>>()
        for (id in ids.take(180)) {
            ensureActive()
            try {
                val bytes = store.thumbnailBytes(id) ?: continue
                val image = bytes.decodeToImageBitmap()
                val size = image.width.toLong() * image.height
                if (size !in 1..2_000_000L) continue
                val pixels = IntArray(size.toInt())
                image.readPixels(pixels)
                val print = photoPrint(pixels, image.width, image.height)
                val match = groups.firstOrNull { it.first.matches(print) }
                if (match == null) groups.add(print to mutableListOf(id)) else match.second.add(id)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { continue }
        }
        groups.map { it.second }.filter { it.size > 1 }
    }
