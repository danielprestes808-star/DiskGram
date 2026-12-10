package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.files.FileNameUtils
import com.drdisagree.diskgram.core.files.MimeTypes
import com.drdisagree.diskgram.core.telegram.BackupChannel
import com.drdisagree.diskgram.core.telegram.RemoteDocument
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.domain.model.*
import java.util.prefs.Preferences
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ExplorerConversations(private val client: TelegramClient, account: Long, drive: Long) {
    private val prefs = Preferences.userRoot().node("DiskGram/explorer/conversations/$account/$drive")
    private val mutex = Mutex()
    private val cache = mutableMapOf<Long, Pair<Long,List<DriveFile>>>()
    fun selected() = prefs.keys().mapNotNull { it.toLongOrNull() }.associateWith { prefs.get(it.toString(), "") }
    suspend fun choices() = client.conversationChoices().filter { !it.protectedContent }
    suspend fun select(chat: BackupChannel, enabled: Boolean) = mutex.withLock {
        require(!chat.protectedContent)
        if (enabled) prefs.put(chat.id.toString(), chat.title) else prefs.remove(chat.id.toString())
        prefs.flush()
        cache.remove(chat.id)
        Unit
    }

    suspend fun files(chat: Long): List<DriveFile> = mutex.withLock {
        if (chat !in selected()) throw DavFailure(404)
        val now = System.currentTimeMillis()
        cache[chat]?.takeIf { now - it.first < 60_000 }?.let { return@withLock it.second }
        if (choices().none { it.id == chat }) throw DavFailure(403)
        val result = linkedMapOf<Long, DriveFile>()
        var cursor = 0L
        do {
            val page = client.fetchDocuments(chat, cursor, 100)
            page.documents.forEach { result[it.messageId] = asFile(it) }
            val next = page.nextFromMessageId
            if (next == 0L || (cursor != 0L && next >= cursor)) break
            cursor = next
        } while (true)
        result.values.toList().also { cache[chat] = now to it }
    }

    private fun asFile(doc: RemoteDocument): DriveFile {
        val name = FileNameUtils.sanitize(doc.fileName)
        val mime = MimeTypes.effective(doc.mimeType, name)
        val time = doc.dateSeconds * 1000L
        return DriveFile(id = "conversation/${doc.chatId}/${doc.messageId}", folderId = null,
            name = "${doc.messageId} - $name", sizeBytes = doc.sizeBytes, mimeType = mime,
            category = FileCategory.fromMimeType(mime), localPath = null, contentHash = null,
            chatId = doc.chatId, messageId = doc.messageId, remoteFileId = doc.remoteFileId,
            remoteUniqueId = doc.uniqueFileId, backupState = BackupState.BACKED_UP, isHidden = false,
            isArchived = false, isFavorite = false, isEncrypted = false, width = null, height = null,
            durationMs = null, trashedAt = null, createdAt = time, modifiedAt = time, addedAt = time)
    }
}
