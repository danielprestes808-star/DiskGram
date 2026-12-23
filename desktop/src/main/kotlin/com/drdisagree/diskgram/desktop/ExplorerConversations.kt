package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.files.FileNameUtils
import com.drdisagree.diskgram.core.telegram.BackupChannel
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.data.repository.*
import com.drdisagree.diskgram.domain.model.*
import java.time.Instant
import java.time.ZoneOffset
import java.util.prefs.Preferences
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class ExplorerFilter(
    val gallery: Boolean = false, val kinds: Set<String> = emptySet(),
    val days: Int = 0, val minMB: Int = 0, val minHeight: Int = 0, val minMinutes: Int = 0
) {
    fun accepts(entry: ChannelEntry, now: Long): Boolean =
        !entry.hidden && (kinds.isEmpty() || entry.kind in kinds) &&
            (days == 0 || entry.date >= now - days * 86400L) &&
            entry.bytes >= minMB * 1048576L && entry.height >= minHeight && entry.duration >= minMinutes * 60L
}

internal class ExplorerIndex(val titles: Map<Long, String>, entries: List<ChannelEntry>, filter: ExplorerFilter) {
    private val now = Instant.now().epochSecond
    val items = entries.filter { it.chat in titles && filter.accepts(it, now) }
    val bytes = items.sumOf { it.bytes }
    val folders = linkedMapOf<String, MutableSet<String>>()
    val files = mutableMapOf<String, MutableMap<String, ChannelEntry>>()

    private fun folder(parent: String, name: String): String {
        folders.getOrPut(parent) { linkedSetOf() }.add(name)
        return if (parent.isEmpty()) name else "$parent/$name"
    }
    private fun displayName(item: ChannelEntry) = "${item.chat}_${item.message} - " + FileNameUtils.sanitize(item.name).takeLast(160).trimEnd(' ', '.')
    private fun add(path: String, name: String, item: ChannelEntry) {
        files.getOrPut(path) { linkedMapOf() }[name] = item
    }
    init {
        val byChat = titles.mapValues { (id, title) ->
            folder(folder("", "Por conversa"), FileNameUtils.sanitize(title).take(90) + " ($id)")
        }
        items.forEachIndexed { index, entry ->
            val name = displayName(entry)
            val type = when (entry.kind) {
                ChannelKind.IMAGE -> "Fotos"
                ChannelKind.VIDEO -> "Vídeos"
                ChannelKind.GIF -> "GIFs"
                ChannelKind.AUDIO -> "Áudios"
                else -> if (FileCategory.fromMimeType(entry.mime) == FileCategory.ARCHIVE) "Compactados" else "Documentos"
            }
            val date = Instant.ofEpochSecond(entry.date).atZone(ZoneOffset.UTC)
            add(folder(byChat.getValue(entry.chat), type), name, entry)
            add(folder(folder("", "Por tipo"), type), name, entry)
            add(folder(folder(folder("", "Por data"), date.year.toString()), date.monthValue.toString().padStart(2, '0')), name, entry)
            if (entry.favorite) add(folder("", "Favoritos"), name, entry)
            if (index < 200) add(folder("", "Recentes"), name, entry)
            if (entry.played == 0L) add(folder("", "Sem reprodução"), name, entry)
            if (entry.album.isNotBlank()) add(folder(folder("", "Álbuns"), FileNameUtils.sanitize(entry.album).trimEnd(' ', '.').ifEmpty { "_" }), name, entry)
        }
    }
}

internal class ExplorerConversations(
    private val client: TelegramClient, private val account: Long, val drive: Long,
    val service: ChannelBackups
) {
    private val prefs = Preferences.userRoot().node("DiskGram/explorer/conversations/$account/$drive")
    private val mutex = Mutex()
    private var cached: ExplorerIndex? = null
    private var expires = 0L
    private var version = -1L
    @Volatile var filter = ExplorerFilter()
        set(value) { field = value; invalidated = true }
    @Volatile private var invalidated = true
    fun selected() = prefs.keys().mapNotNull { it.toLongOrNull() }.associateWith { prefs.get(it.toString(), "") }
    suspend fun choices() = client.conversationChoices().filter { !it.protectedContent && it.id != drive }
    suspend fun select(chat: BackupChannel, enabled: Boolean) = mutex.withLock {
        require(!chat.protectedContent && chat.id != drive)
        if (enabled) {
            service.select(drive, chat, true)
            prefs.put(chat.id.toString(), chat.title)
        } else prefs.remove(chat.id.toString())
        prefs.flush()
        invalidated = true
    }

    // Root enumeration must never wait on the media index mutex or Telegram.
    // Only the virtual folder name is exposed here. Contents still require index().
    suspend fun hasSources(): Boolean =
        selected().isNotEmpty() || (filter.gallery && service.selected(drive).any { it.enabled })

    suspend fun index(): ExplorerIndex = mutex.withLock {
        val now = System.nanoTime()
        val revision = service.revision.value
        if (!invalidated && now < expires && version == revision) cached?.let { return it }
        invalidated = false
        val manual = selected()
        val config = filter
        val subscriptions = service.selected(drive).associateBy { it.id }
        val allowed = subscriptions.filterValues { it.enabled }.keys
        val candidates = if (config.gallery) allowed + manual.keys else manual.keys
        val available = candidates.mapNotNull { id ->
            if (!client.permitsExplorer(id)) null else BackupChannel(id, subscriptions[id]?.title ?: manual[id].orEmpty(), false)
        }
        val legacy = available.filter { it.id !in subscriptions && it.id in manual }
        if (legacy.isNotEmpty()) service.selectMany(drive, legacy, true)
        val titles = available.filter { subscriptions[it.id]?.enabled != false }.associate { it.id to it.title }
        val result = ExplorerIndex(titles, service.explorerItems(drive, titles.keys), config)
        cached = result
        version = revision
        expires = now + 30_000_000_000L
        result
    }

    suspend fun resolve(entry: ChannelEntry): DriveFile {
        if (!client.permitsExplorer(entry.chat) || !service.explorerVisible(entry)) throw DavFailure(403)
        val doc = service.resolve(entry)
        if (doc.sizeBytes != entry.bytes) throw DavFailure(409)
        return entry.file().copy(remoteFileId = doc.remoteFileId, remoteUniqueId = doc.uniqueFileId)
    }
}

internal fun ChannelEntry.file() = DriveFile(
    id = "conversation/$chat/$message", folderId = null, name = name, sizeBytes = bytes, mimeType = mime,
    category = FileCategory.fromMimeType(mime), localPath = null, contentHash = null, chatId = chat,
    messageId = message, remoteFileId = null, remoteUniqueId = null, backupState = BackupState.BACKED_UP,
    isHidden = false, isArchived = false, isFavorite = favorite, isEncrypted = false, width = null,
    height = height.toInt(), durationMs = duration * 1000, trashedAt = null, createdAt = date * 1000,
    modifiedAt = date * 1000, addedAt = date * 1000)
