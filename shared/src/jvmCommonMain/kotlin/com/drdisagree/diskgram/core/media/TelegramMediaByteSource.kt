package com.drdisagree.diskgram.core.media

import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.core.telegram.TelegramFileInfo
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class TelegramMediaByteSource(
    private val telegramClient: TelegramClient,
    private val remoteFileId: String
) : MediaByteSource {

    private var fileId: Int = 0
    private var totalSize: Long = -1

    override suspend fun size(): Long {
        resolve()
        return totalSize
    }

    override suspend fun read(position: Long, count: Int): ByteArray {
        resolve()
        val toRead = minOf(count.toLong(), totalSize - position)
        if (toRead <= 0) return ByteArray(0)
        return withTimeout(30_000L) {
            var info = telegramClient.getFileInfo(fileId)
            var requested = false
            var data = ByteArray(0)
            while (data.isEmpty()) {
                val remaining = info.downloadedPrefixSize - (position - info.downloadOffset)
                val available = when {
                    info.hasLocalCopy -> toRead
                    position < info.downloadOffset -> 0L
                    else -> minOf(toRead, remaining)
                }
                if (available > 0) {
                    data = try {
                        telegramClient.readFilePart(fileId, position, available)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        if (!info.hasLocalCopy && requested) throw e
                        ByteArray(0)
                    }
                    if (data.isNotEmpty()) break
                    if (info.hasLocalCopy) {
                        data = RandomAccessFile(info.localPath!!, "r").use { file ->
                            file.seek(position)
                            ByteArray(available.toInt()).also { file.readFully(it) }
                        }
                        break
                    }
                }
                if (!requested || !info.isDownloadingActive || position < info.downloadOffset) {
                    telegramClient.requestFileRange(fileId, position, 0)
                    requested = true
                }
                delay(100)
                info = telegramClient.getFileInfo(fileId)
            }
            data
        }
    }

    internal suspend fun readFully(position: Long, count: Int): ByteArray {
        val result = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val bytes = read(position + offset, count - offset)
            if (bytes.isEmpty()) throw IOException("Incomplete media frame")
            bytes.copyInto(result, offset)
            offset += bytes.size
        }
        return result
    }

    private suspend fun resolve() {
        if (totalSize > 0) return
        var info = telegramClient.resolveFile(remoteFileId)
        fileId = info.fileId
        telegramClient.claimFile(fileId)
        try {
            // GetRemoteFile may have no size until the first download update.
            if (info.sizeBytes <= 0) {
                telegramClient.requestFileRange(fileId, 0, 0)
                withTimeout(30_000L) {
                    while (info.sizeBytes <= 0) {
                        info = telegramClient.getFileInfo(fileId)
                        if (info.sizeBytes <= 0) delay(150)
                    }
                }
            }
            totalSize = info.sizeBytes
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    override fun close() {
        val id = fileId
        if (id == 0) return
        fileId = 0
        totalSize = -1
        telegramClient.releaseFile(id)
        if (!telegramClient.isFileClaimed(id)) {
            runCatching { runBlocking { telegramClient.cancelFileDownload(id) } }
        }
    }
}
