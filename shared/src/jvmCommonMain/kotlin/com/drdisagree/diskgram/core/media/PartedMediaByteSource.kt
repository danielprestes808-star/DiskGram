package com.drdisagree.diskgram.core.media

import com.drdisagree.diskgram.core.crypto.StreamCrypto
import com.drdisagree.diskgram.core.telegram.TelegramClient
import java.io.IOException

/**
 * A seek fetches only the part holding the position, and the next part starts buffering before the
 * current one ends.
 */
class PartedMediaByteSource(
    private val telegramClient: TelegramClient,
    private val streamCrypto: StreamCrypto,
    private val parts: List<MediaPart>,
    private val encrypted: Boolean,
    private val contentKey: ByteArray?
) : MediaByteSource {

    private var open: OpenPart? = null
    private var preloaded: Int = -1
    private var frameIndex: Int = -1
    private var frame: ByteArray? = null

    private val totalSize: Long = parts.sumOf { it.plainSize }

    override suspend fun size(): Long = totalSize

    override suspend fun read(position: Long, count: Int): ByteArray {
        val part = parts.firstOrNull {
            position < it.plainOffset + it.plainSize && position >= it.plainOffset
        } ?: return ByteArray(0)
        val within = position - part.plainOffset
        val available = part.plainSize - within
        val toRead = minOf(count.toLong(), available).toInt()
        if (toRead <= 0) return ByteArray(0)

        val active = openPart(part)
        preloadNext(part, within)
        return if (encrypted) {
            readEncrypted(active, within, toRead)
        } else {
            readPlain(active, within, toRead)
        }
    }

    private suspend fun readPlain(active: OpenPart, within: Long, count: Int) =
        active.source.read(within, count)

    private suspend fun readEncrypted(active: OpenPart, within: Long, count: Int): ByteArray {
        val key = contentKey ?: throw IOException("Encryption key missing")
        val salt = active.salt ?: throw IOException("Encrypted part has no header")
        val wanted = streamCrypto.frameIndexOf(within)

        if (wanted != frameIndex) {
            val start = streamCrypto.frameStart(wanted)
            if (start >= active.storedSize) return ByteArray(0)
            val span = minOf(
                streamCrypto.frameStoredSize(StreamCrypto.CHUNK_SIZE).toLong(),
                active.storedSize - start
            )
            val sealed = active.source.readFully(start, span.toInt())
            frame = streamCrypto.decryptFrame(key, salt, wanted, sealed)
            frameIndex = wanted
        }

        val plain = frame ?: return ByteArray(0)
        val insideFrame = (within % StreamCrypto.CHUNK_SIZE).toInt()
        if (insideFrame >= plain.size) return ByteArray(0)
        val take = minOf(count, plain.size - insideFrame)
        return plain.copyOfRange(insideFrame, insideFrame + take)
    }

    private suspend fun openPart(part: MediaPart): OpenPart {
        val index = parts.indexOf(part)
        open?.takeIf { it.index == index }?.let { return it }

        val source = TelegramMediaByteSource(telegramClient, part.remoteFileId)
        try {
            val size = source.size()
            val salt = if (encrypted) {
                streamCrypto.saltOf(source.readFully(0, streamCrypto.headerSize().toInt()))
            } else null
            open?.source?.close()
            frameIndex = -1
            frame = null
            return OpenPart(part, index, source, size, salt).also { open = it }
        } catch (e: Throwable) {
            source.close()
            throw e
        }
    }

    private suspend fun preloadNext(part: MediaPart, within: Long) {
        val nextIndex = parts.indexOf(part) + 1
        val next = parts.getOrNull(nextIndex) ?: return
        if (preloaded == nextIndex) return
        if (part.plainSize - within > PRELOAD_MARGIN) return

        val remoteFileId = next.remoteFileId
        runCatching {
            val info = telegramClient.resolveFile(remoteFileId)
            telegramClient.requestFileRange(info.fileId, 0, 0)
            preloaded = nextIndex
        }
    }

    override fun close() {
        open?.source?.close()
        open = null
        frame = null
        frameIndex = -1
        preloaded = -1
    }

    private companion object {
        const val PRELOAD_MARGIN = 8L * 1024 * 1024
    }
}
