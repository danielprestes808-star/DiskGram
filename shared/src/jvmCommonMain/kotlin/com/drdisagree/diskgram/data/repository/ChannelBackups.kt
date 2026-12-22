package com.drdisagree.diskgram.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.drdisagree.diskgram.core.files.MimeTypes
import com.drdisagree.diskgram.core.common.SafeLog
import com.drdisagree.diskgram.core.telegram.BackupChannel
import com.drdisagree.diskgram.core.telegram.ChatSource
import com.drdisagree.diskgram.core.telegram.source
import com.drdisagree.diskgram.core.telegram.group
import com.drdisagree.diskgram.core.telegram.SourceGroup
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import com.drdisagree.diskgram.core.telegram.ChannelEvents
import com.drdisagree.diskgram.core.telegram.MessageChange
import com.drdisagree.diskgram.core.telegram.TelegramDownloadEvent
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class MediaCursor(val latest: Long = 0, val page: Long = 0, val newest: Long = 0)

@Serializable
data class ChannelSelection(
    val id: Long, val title: String, val enabled: Boolean = true, val topic: Long? = null,
    val media: MediaCursor = MediaCursor(), val restricted: Long = 0, val metadataVersion: Int = 0,
    val automaticSource: ChatSource? = null,
    val copyFrom: Long = 0, val group: SourceGroup? = null, val topicIds: Set<Long> = emptySet()
) {
    fun includes(topicId: Long?) = topicIds.isEmpty() || (topicId != null && topicId in topicIds)
}

@Serializable
data class LibraryOptions(
    val autoSources: Set<ChatSource> = emptySet(),
    val hoverVideo: Boolean = false, val blur: Boolean = false, val autoNext: Boolean = false, val columns: Int = 3,
    val grouping: String = "Dia", val pinned: Set<Long> = emptySet(),
    val folderCovers: Map<String, String> = emptyMap(),
    val covers: Map<Long, Long> = emptyMap(), val showHome: Boolean = true,
    val dailySummary: Boolean = false
)

data class ArrivalReads(val since: Long, val seen: Set<String>)

data class ChannelBackupStatus(
    val busy: Boolean = false, val text: String = "", val drive: Long? = null,
    val copied: Int = 0, val existing: Int = 0, val restricted: Int = 0,
    val failed: Boolean = false
)

@Serializable
data class ChannelSyncLog(
    val time: Long = System.currentTimeMillis(), val level: String = "INFO",
    val channel: String = "", val message: String
)

private class SyncInterrupted(message: String) : Exception(message)

/** Each Telegram account and destination has independent subscriptions and resumable cursors. */
class ChannelBackups(
    private val client: TelegramClient, private val catalog: ChannelCatalog,
    private val settings: SettingsRepository, private val store: DataStore<Preferences>
) {
    private val lock = Mutex()
    private val mutableStatus = MutableStateFlow(ChannelBackupStatus())
    val status = mutableStatus.asStateFlow()
    @Volatile private var stopRequested = false
    private val codec = Json { ignoreUnknownKeys = true }

    private suspend fun key(drive: Long) =
        stringPreferencesKey("channel_backups_${client.getCurrentUser().id}_$drive")

    private fun decode(value: String?) = value?.let { codec.decodeFromString<List<ChannelSelection>>(it) }.orEmpty()

    suspend fun monitorSummaries(
        files: com.drdisagree.diskgram.domain.repository.FileRepository,
        notify: (String) -> Unit
    ) {
        while (true) {
            try {
                val now = java.time.ZonedDateTime.now()
                val prefs = settings.preferences.first()
                val drive = prefs.storageChatId
                if (drive != null && prefs.onboardingComplete && prefs.backupNotifications &&
                    client.authState.value == TelegramAuthState.Ready && now.hour >= 19 &&
                    options(drive).first().dailySummary) {
                    val scope = key(drive)
                    val day = now.toLocalDate()
                    val stamp = stringPreferencesKey("digest_${scope.name}")
                    if (store.data.first()[stamp] != day.toString()) {
                        val since = day.atStartOfDay(now.zone).toInstant().toEpochMilli()
                        val rows = files.observeArrivals(drive, 5000).first()
                        val added = rows.filter { it.addedAt >= since }
                        val copies = added.count { it.hasRemoteCopy && it.backupState ==
                            com.drdisagree.diskgram.domain.model.BackupState.BACKED_UP }
                        val catalogued = entries(drive, null, "", "", 0,
                            MediaFilter(arrivals = true, arrivalLimit = 5000)).count { it.indexedAt >= since }
                        if (added.size + catalogued > 0 && settings.preferences.first().storageChatId == drive &&
                            key(drive) == scope) {
                            val prefix = if (added.size == 5000 || catalogued == 5000) "Resumo parcial · " else ""
                            notify("${prefix}${added.size} na unidade · $copies com backup · $catalogued nos canais")
                            store.edit { it[stamp] = day.toString() }
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { SafeLog.w("ChannelBackups", "Daily summary unavailable", e) }
            delay(15 * 60_000L)
        }
    }

    internal fun refreshHistory() { changes.update { it + 1 } }

    fun arrivalReads(drive: Long) = flow {
        val scope = key(drive).name
        val cutoff = androidx.datastore.preferences.core.longPreferencesKey("arrivals_since_$scope")
        val seen = androidx.datastore.preferences.core.stringSetPreferencesKey("arrivals_seen_$scope")
        store.edit { if (it[cutoff] == null) it[cutoff] = System.currentTimeMillis() }
        emitAll(store.data.map { ArrivalReads(it[cutoff] ?: Long.MAX_VALUE, it[seen].orEmpty()) }.distinctUntilChanged())
    }

    fun markArrivals(drive: Long, ids: Set<String>) {
        appScope.launch(Dispatchers.IO) {
            try {
                if (settings.preferences.first().storageChatId != drive) return@launch
                val scope = key(drive).name
                val seen = androidx.datastore.preferences.core.stringSetPreferencesKey("arrivals_seen_$scope")
                store.edit { it[seen] = it[seen].orEmpty() + ids }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { SafeLog.w("ChannelBackups", "Could not save viewed media", e) }
        }
    }

    suspend fun selected(drive: Long): List<ChannelSelection> = decode(store.data.first()[key(drive)])

    fun observeSelected(drive: Long) = flow {
        val accountKey = key(drive)
        emitAll(store.data.map { decode(it[accountKey]) }.distinctUntilChanged())
    }

    private fun logKey(key: Preferences.Key<String>) = stringPreferencesKey("${key.name}_logs")

    fun logs(drive: Long) = flow {
        val logKey = logKey(key(drive))
        emitAll(store.data.map { prefs ->
            prefs[logKey]?.let { codec.decodeFromString<List<ChannelSyncLog>>(it) }.orEmpty()
        }.distinctUntilChanged())
    }

    private suspend fun log(key: Preferences.Key<String>, message: String, level: String = "INFO", channel: String = "") {
        val logKey = logKey(key)
        try {
            store.edit { prefs ->
                val previous = prefs[logKey]?.let { codec.decodeFromString<List<ChannelSyncLog>>(it) }.orEmpty()
                prefs[logKey] = codec.encodeToString((previous + ChannelSyncLog(level = level, channel = channel, message = message.take(500))).takeLast(200))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w("ChannelBackups", "Could not persist synchronization log", e)
        }
    }

    private val edits = kotlinx.coroutines.flow.MutableSharedFlow<ChannelEntry>(extraBufferCapacity = 16)
    val edited: kotlinx.coroutines.flow.Flow<ChannelEntry> = edits
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()

    private suspend fun optionsKey(drive: Long) = stringPreferencesKey("library_" + key(drive).name)
    fun options(drive: Long) = flow {
        val id = optionsKey(drive)
        emitAll(store.data.map { it[id]?.let { json -> codec.decodeFromString<LibraryOptions>(json) } ?: LibraryOptions() }.distinctUntilChanged())
    }

    suspend fun configure(drive: Long, transform: (LibraryOptions) -> LibraryOptions) {
        val id = optionsKey(drive)
        store.edit { prefs ->
            val old = prefs[id]?.let { codec.decodeFromString<LibraryOptions>(it) } ?: LibraryOptions()
            prefs[id] = codec.encodeToString(transform(old))
        }
    }

    suspend fun cover(drive: Long, chat: Long, message: Long) = catalog.cover(key(drive).name, chat, message)

    private suspend fun pinKey(drive: Long) = stringPreferencesKey("gallery_pin_" + key(drive).name)
    suspend fun hasPin(drive: Long) = store.data.first()[pinKey(drive)] != null

    // This PIN gates the hidden view. The local metadata database is not encrypted by it.
    suspend fun unlock(drive: Long, pin: String, create: Boolean): Boolean = withContext(Dispatchers.Default) {
        if (pin.length !in 6..16 || !pin.all { it in '0'..'9' }) return@withContext false
        val id = pinKey(drive)
        val stored = store.data.first()[id]
        if (stored == null && !create) return@withContext false
        val salt = stored?.substringBefore(':') ?: java.util.UUID.randomUUID().toString()
        val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), salt.toByteArray(), 600_000, 256)
        val hash = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        val value = salt + ":" + hash.joinToString("") { "%02x".format(it) }
        if (stored == null) store.edit { if (it[id] == null) it[id] = value }
        java.security.MessageDigest.isEqual(value.toByteArray(), store.data.first()[id]?.toByteArray())
    }

    private val albumChanges = MutableStateFlow(0L)
    val albumRevision = albumChanges.asStateFlow()

    suspend fun albumVisibility(item: ChannelEntry, hidden: Boolean) {
        catalog.albumVisibility(item.scope, item.album, hidden)
        albumChanges.update { it + 1 }
        changes.update { it + 1 }
    }

    suspend fun save(item: ChannelEntry) {
        catalog.save(item, false)
        edits.emit(item)
        changes.update { it + 1 }
    }

    fun progress(item: ChannelEntry, position: Long, finished: Boolean) {
        if (!::appScope.isInitialized) return
        val time = System.currentTimeMillis()
        appScope.launch(Dispatchers.IO) {
            try {
                catalog.save(item.copy(position = if (finished) 0 else position.coerceAtLeast(0), played = time), true)
                changes.update { it + 1 }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { SafeLog.w("ChannelBackups", "Playback history unavailable", e) }
        }
    }

    suspend fun resolve(item: ChannelEntry): com.drdisagree.diskgram.core.telegram.RemoteDocument {
        val drive = item.scope.substringAfterLast('_').toLong()
        check(key(drive).name == item.scope && selected(drive).any { it.enabled && it.id == item.chat })
        return checkNotNull(client.getDocument(item.chat, item.message))
    }

    suspend fun photo(id: String): String = (client.downloadDocument(id)
        .first { it is TelegramDownloadEvent.Completed } as TelegramDownloadEvent.Completed).localPath

    suspend fun globalSearch(query: String): List<ChannelEntry> {
        if (query.isBlank()) return emptyList()
        val prefix = "channel_backups_${client.getCurrentUser().id}_"
        val results = mutableListOf<ChannelEntry>()
        for ((k, value) in store.data.first().asMap()) {
            if (!k.name.startsWith(prefix) || k.name.removePrefix(prefix).toLongOrNull() == null || value !is String) continue
            val ids = decode(value).filter { it.enabled }.map { it.id }
            results += catalog.list(k.name, ids, "", query.trim(), 0)
        }
        return results.sortedByDescending { it.date }.distinctBy { it.chat to it.message }.take(60)
    }

    suspend fun entries(drive: Long, channel: Long?, kind: String, search: String, offset: Int,
        filter: MediaFilter = MediaFilter(), after: ChannelEntry? = null, group: SourceGroup? = null): List<ChannelEntry> {
        val key = key(drive)
        val ids = decode(store.data.first()[key]).filter { it.enabled && (group == null || it.group == group) && (channel == null || channel == it.id) }
        return catalog.list(key.name, ids.map { it.id }, kind, search.trim(), offset, filter, after)
    }

    /** Clears the saved cursors so the next run rescans the whole history of the selected channels. */
    suspend fun reset(drive: Long) {
        val key = key(drive)
        store.edit { prefs ->
            prefs[key] = codec.encodeToString(decode(prefs[key]).map {
                if (it.enabled) it.copy(media = MediaCursor(), restricted = 0) else it
            })
        }
    }

    suspend fun choices(drive: Long): List<BackupChannel> {
        val types = options(drive).first().autoSources
        if (types.isEmpty() && client !is ChannelEvents) return client.backupChannels().filter { it.id != drive }
        val selected = selected(drive).filter { it.enabled }.map { it.id }.toSet()
        return client.conversationChoices().filter {
            it.id != drive && (it.supergroup || it.source in types || it.id in selected)
        }
    }

    suspend fun discovery(drive: Long, types: Set<ChatSource>) {
        val id = key(drive)
        val channels = if (types.isEmpty()) emptyList() else client.conversationChoices()
        check(id == key(drive))
        applyDiscovery(id, drive, types, channels, true)
    }

    private suspend fun applyDiscovery(id: Preferences.Key<String>, drive: Long, types: Set<ChatSource>,
        channels: List<BackupChannel>, explicit: Boolean) {
        val config = stringPreferencesKey("library_" + id.name)
        store.edit { prefs ->
            val previous = prefs[config]?.let { codec.decodeFromString<LibraryOptions>(it) } ?: LibraryOptions()
            if (!explicit && previous.autoSources != types) return@edit
            val all = decode(prefs[id]).associateBy { it.id }.toMutableMap()
            all.entries.removeAll { it.value.automaticSource?.let { type -> type !in types } == true }
            for (chat in channels) {
                if (chat.id == drive || chat.protectedContent || chat.source !in types) continue
                val current = all[chat.id]
                // Preserve explicit exclusions while discovering future chats.
                if (current == null || current.automaticSource != null) {
                    all[chat.id] = (current ?: ChannelSelection(chat.id, chat.title))
                        .copy(title = chat.title, group = chat.group, automaticSource = chat.source)
                }
            }
            prefs[id] = codec.encodeToString(all.values.toList())
            if (explicit) prefs[config] = codec.encodeToString(previous.copy(autoSources = types))
        }
    }

    suspend fun explorerVisible(item: ChannelEntry) = catalog.visible(item)

    suspend fun explorerItems(drive: Long, ids: Set<Long>): List<ChannelEntry> {
        val id = key(drive)
        val visible = decode(store.data.first()[id]).filter { it.enabled && it.id in ids }.map { it.id }
        return catalog.explorer(id.name, visible)
    }

    internal suspend fun recoverSelections(drive: Long, scope: String, ids: Set<Long>): Int {
        val key = key(drive)
        check(key.name == scope && settings.preferences.first().storageChatId == drive)
        val missing = ids - decode(store.data.first()[key]).map { it.id }.toSet()
        if (missing.isEmpty()) return 0
        val choices = client.conversationChoices().filter {
            it.id in missing && it.id != drive && !it.saved && !it.privateChat && !it.protectedContent &&
                (it.broadcast || it.supergroup)
        }.distinctBy { it.id }
        check(key(drive).name == scope && settings.preferences.first().storageChatId == drive)
        var count = 0
        store.edit { data ->
            val local = decode(data[key])
            val known = local.map { it.id }.toSet()
            val additions = choices.filter { it.id !in known }.map { ChannelSelection(it.id, it.title, group = it.group) }
            count = additions.size
            if (count > 0) data[key] = codec.encodeToString(local + additions)
        }
        return count
    }

    suspend fun topics(chat: Long) = client.listTopics(chat, enableForum = false)

    suspend fun setTopics(drive: Long, chat: Long, topics: Set<Long>) {
        require(chat != drive && topics.all { it > 0 })
        check(lock.tryLock()) { "Aguarde o fim da sincronização." }
        try {
            val key = key(drive)
            ensureActive(key, drive)
            update(key, chat) {
                check(it.enabled && it.group == SourceGroup.SUPERGROUP)
                it.copy(topicIds = topics, automaticSource = null, media = MediaCursor())
            }
            catalog.filterTopics(key.name, chat, topics)
            refreshHistory()
        } finally { lock.unlock() }
    }

    suspend fun select(drive: Long, channel: BackupChannel, enabled: Boolean) {
        selectMany(drive, listOf(channel), enabled)
    }

    suspend fun selectMany(drive: Long, channels: List<BackupChannel>, enabled: Boolean) {
        require(channels.all { it.id != drive })
        val key = key(drive)
        store.edit { prefs ->
            val all = decode(prefs[key]).associateBy { it.id }.toMutableMap()
            channels.forEach { channel ->
                all[channel.id] = (all[channel.id] ?: ChannelSelection(channel.id, channel.title))
                    .copy(enabled = enabled, title = channel.title, group = channel.group, automaticSource = null,
                        copyFrom = if (enabled) all[channel.id]?.copyFrom ?: 0 else 0)
            }
            prefs[key] = codec.encodeToString(all.values.toList())
        }
    }

    val hasSelections = store.data.map { prefs ->
        prefs.asMap().any { (key, value) ->
            value is String && when {
                key.name.startsWith("channel_backups_") && !key.name.endsWith("_logs") -> decode(value).any { it.enabled }
                key.name.startsWith("library_channel_backups_") -> codec.decodeFromString<LibraryOptions>(value).autoSources.isNotEmpty()
                else -> false
            }
        }
    }.distinctUntilChanged()

    private lateinit var appScope: CoroutineScope
    suspend fun autoCopy(drive: Long, source: Long, enabled: Boolean) {
        require(source != drive)
        val prefs = settings.preferences.first()
        check(prefs.storageChatId == drive && (!enabled || !prefs.encryptFiles))
        update(key(drive), source) {
            check(it.enabled)
            it.copy(copyFrom = if (enabled) System.currentTimeMillis() / 1000 + 1 else 0)
        }
    }

    suspend fun includeHistory(drive: Long, ids: Set<Long>) {
        require(ids.isNotEmpty() && drive !in ids)
        check(lock.tryLock()) { "Aguarde o fim da sincronização." }
        try {
            val prefs = settings.preferences.first()
            check(prefs.storageChatId == drive && !prefs.encryptFiles)
            val key = key(drive)
            store.edit { data ->
                val selected = decode(data[key])
                check(selected.count { it.id in ids && it.enabled && it.copyFrom > 0 } == ids.size)
                data[key] = codec.encodeToString(selected.map {
                    if (it.id in ids) it.copy(copyFrom = 1L, media = MediaCursor()) else it
                })
            }
        } finally { lock.unlock() }
    }

    // The screen may stop awaiting the result while the application finishes the scan.
    fun reviewHistory(drive: Long, chat: Long) =
        appScope.async(Dispatchers.IO) { run(drive, reindex = chat) }

    fun syncNow(drive: Long) { appScope.launch(Dispatchers.IO) { run(drive) } }

    fun stop(drive: Long) {
        if (status.value.busy && status.value.drive == drive) {
            stopRequested = true
            mutableStatus.update { it.copy(text = "Parando após concluir a indexação atual…") }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
    fun start(scope: CoroutineScope, poll: Boolean = true) {
        appScope = scope
        scope.launch(Dispatchers.IO) {
            combine(client.authState, settings.preferences) { auth, prefs ->
                prefs.storageChatId.takeIf { auth == TelegramAuthState.Ready && prefs.onboardingComplete }
            }.distinctUntilChanged().flatMapLatest { drive ->
                if (drive == null) flowOf(null)
                else combine(observeSelected(drive), options(drive)) { channels, options ->
                    Triple(drive, channels.filter { it.enabled && it.automaticSource == null }.associate { it.id to it.topicIds }, options.autoSources)
                }.retryWhen { _, _ -> delay(15_000L); true }
            }.distinctUntilChanged().debounce(1_000L).collect { selection ->
                if (selection != null && (selection.second.isNotEmpty() || selection.third.isNotEmpty())) {
                    status.first { !it.busy }
                    run(selection.first)
                }
            }
        }
        if (client is ChannelEvents) scope.launch(Dispatchers.IO) {
            combine(client.authState, settings.preferences) { auth, prefs ->
                prefs.storageChatId.takeIf { auth == TelegramAuthState.Ready && prefs.onboardingComplete }
            }.distinctUntilChanged().flatMapLatest { drive ->
                if (drive == null) kotlinx.coroutines.flow.emptyFlow()
                else observeSelected(drive).map { list -> list.filter { it.enabled }.map { it.id }.toSet() }
                    .distinctUntilChanged().flatMapLatest { ids ->
                        client.events().map { event -> if (event.chat in ids) drive to event else null }
                    }.retryWhen { _, _ -> delay(15_000); true }
            }.collect { pair ->
                val (drive, event) = pair ?: return@collect
                try {
                    if (client.authState.value != TelegramAuthState.Ready) return@collect
                    if (settings.preferences.first().storageChatId != drive) return@collect
                    val id = key(drive)
                    if (decode(store.data.first()[id]).none { it.enabled && it.id == event.chat }) return@collect
                    when (val change = event.change) {
                        is MessageChange.Deleted -> catalog.remove(id.name, event.chat, change.messageIds)
                        is MessageChange.Updated -> {
                            val item = client.getDocument(event.chat, change.messageId) ?: return@collect
                            if (key(drive) != id || decode(store.data.first()[id]).none {
                                it.id == event.chat && it.enabled && it.includes(item.forumTopicId)
                            }) return@collect
                            val mime = MimeTypes.effective(item.mimeType, item.fileName)
                            catalog.add(id.name, item, mime, ChannelKind.of(mime, item.animation))
                        }
                    }
                    changes.update { it + 1 }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { SafeLog.w("ChannelBackups", "Live update failed", e) }
            }
        }
        // Android uses WorkManager for periodic checks.
        if (!poll) return
        scope.launch(Dispatchers.IO) {
            while (true) {
                delay(15 * 60_000L)
                if (client.authState.value == TelegramAuthState.Ready) {
                    val prefs = settings.preferences.first()
                    if (prefs.onboardingComplete) prefs.storageChatId?.let { run(it) }
                }
            }
        }
    }

    suspend fun summary(drive: Long, chat: Long) = catalog.summary(key(drive).name, chat)

    suspend fun run(drive: Long, reindex: Long? = null): Boolean {
        if (!lock.tryLock()) return false
        var accountKey: Preferences.Key<String>? = null
        stopRequested = false
        mutableStatus.value = ChannelBackupStatus(busy = true, drive = drive, text = "Preparando sincronização…")
        try {
            val key = key(drive)
            accountKey = key
            ensureActive(key, drive)
            val types = options(drive).first().autoSources
            val discovered = if (types.isEmpty() || reindex != null) null else client.conversationChoices()
            if (discovered != null) {
                ensureActive(key, drive)
                applyDiscovery(key, drive, types, discovered, false)
            }
            val sources = decode(store.data.first()[key]).filter { it.enabled && (reindex == null || it.id == reindex) }
            if (sources.isEmpty()) {
                mutableStatus.value = ChannelBackupStatus(drive = drive, text = "Selecione pelo menos um canal para sincronizar.")
                return true
            }
            mutableStatus.value = ChannelBackupStatus(busy = true, drive = drive, text = "Carregando canais…")
            log(key, "Sincronização iniciada: ${sources.size} canal(is).")
            val failures = java.util.concurrent.ConcurrentLinkedQueue<String>()
            val channels = (discovered ?: choices(drive)).associateBy { it.id }
            // Rotate after each page so a large archive cannot starve newer posts in other channels.
            data class Work(val source: ChannelSelection, val added: Int = 0, val existing: Int = 0, val started: Boolean = false)
            val pending = java.util.concurrent.ConcurrentLinkedQueue(sources.map { Work(it) })
            suspend fun worker() {
              while (true) {
                val task = pending.poll() ?: break
                val source = task.source
                ensureActive(key, drive)
                try {
                    if (decode(store.data.first()[key]).none { it.id == source.id && it.enabled }) continue
                    val channel = channels[source.id] ?: error("Canal indisponível")
                    mutableStatus.update { it.copy(text = "Sincronizando ${channel.title}") }
                    val resume = if ((!task.started && reindex != null) || source.topic != null || source.metadataVersion < 2)
                        source.copy(topic = null, media = MediaCursor(), metadataVersion = 2) else source
                    if (!task.started) {
                        if (resume.group == SourceGroup.SUPERGROUP && resume.media == MediaCursor())
                            catalog.filterTopics(key.name, source.id, resume.topicIds)
                        log(key, "Verificando mídias e retomando do último ponto salvo.", channel = channel.title)
                        update(key, source.id) {
                            it.copy(title = channel.title, topic = null, media = resume.media, group = channel.group, metadataVersion = 2)
                        }
                    }
                    // Read new posts before resuming an interrupted archive. Only the historical
                    // scan can advance its checkpoint, so intervening pages remain reachable.
                    if (!task.started && resume.media.page > 0 && resume.media.newest > 0) {
                        try {
                            scanPage(key, drive, resume.copy(media = MediaCursor(latest = resume.media.newest)), false)
                        } catch (e: CancellationException) { throw e }
                        catch (e: SyncInterrupted) { throw e }
                        catch (_: Exception) { log(key, "Novidades pendentes. Retomando o histórico.", "AVISO", source.title) }
                    }
                    val (cursor, added, existing) = scanPage(key, drive, resume)
                    if (cursor.page != 0L) {
                        pending.add(Work(resume.copy(media = cursor), task.added + added, task.existing + existing, true))
                    } else {
                        log(key, "Canal processado: ${task.added + added} indexada(s), ${task.existing + existing} já existente(s).", channel = channel.title)
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: SyncInterrupted) { throw e }
                catch (e: Exception) {
                    val message = e.message ?: "Falha ao processar o canal"
                    failures += "${source.title}: $message"
                    log(key, message, "ERRO", source.title)
                }
              }
            }
            coroutineScope { repeat(minOf(2, sources.size)) { launch { worker() } } }
            ensureActive(key, drive)
            val text = if (failures.isEmpty()) "Sincronização concluída" else "Sincronização concluída com avisos.\n${failures.joinToString("\n")}"
            mutableStatus.update { it.copy(text = text, failed = failures.isNotEmpty()) }
            log(key, "$text\n${status.value.copied} indexada(s), ${status.value.existing} já existente(s).", if (failures.isEmpty()) "INFO" else "AVISO")
            return failures.isEmpty()
        } catch (e: CancellationException) {
            mutableStatus.update { it.copy(text = "Sincronização interrompida. O progresso foi salvo.", failed = true) }
            withContext(NonCancellable) {
                accountKey?.let { savedKey ->
                    runCatching { log(savedKey, "Sincronização interrompida pelo sistema. O progresso foi salvo.", "AVISO") }
                }
            }
            throw e
        } catch (e: Exception) {
            val text = e.message ?: "Falha ao sincronizar"
            mutableStatus.update { it.copy(drive = drive, text = text, failed = true) }
            accountKey?.let { log(it, text, if (e is SyncInterrupted) "AVISO" else "ERRO") }
            return false
        }
        finally {
            changes.update { it + 1 }
            mutableStatus.update { it.copy(busy = false) }
            lock.unlock()
        }
    }

    private suspend fun ensureActive(key: Preferences.Key<String>, drive: Long) {
        ensureResponsive(drive)
        if (key(drive) != key)
            throw SyncInterrupted("A conta ou unidade ativa mudou. Sincronização interrompida com progresso salvo.")
    }

    /** Cheap checks that run for every indexed item, without asking Telegram for the account. */
    private suspend fun ensureResponsive(drive: Long) {
        if (stopRequested) throw SyncInterrupted("Sincronização interrompida pelo usuário. O progresso foi salvo; use Sincronizar agora para retomar.")
        if (client.authState.value != TelegramAuthState.Ready) throw SyncInterrupted("Conexão com o Telegram indisponível. O progresso foi salvo.")
        if (settings.preferences.first().storageChatId != drive)
            throw SyncInterrupted("A conta ou unidade ativa mudou. Sincronização interrompida com progresso salvo.")
    }

    private suspend fun update(key: Preferences.Key<String>, id: Long, change: (ChannelSelection) -> ChannelSelection) {
        store.edit { prefs -> prefs[key] = codec.encodeToString(decode(prefs[key]).map { if (it.id == id) change(it) else it }) }
    }

    private suspend fun scanPage(key: Preferences.Key<String>, drive: Long, source: ChannelSelection, checkpoint: Boolean = true): Triple<MediaCursor, Int, Int> {
        var added = 0
        var existing = 0
        var cursor = source.media
        ensureActive(key, drive)
        if (decode(store.data.first()[key]).none { it.id == source.id && it.enabled })
            throw SyncInterrupted("O canal foi desmarcado. Sincronização interrompida com progresso salvo.")
        var page = client.channelMediaPage(source.id, cursor.page)
        // A temporary empty response must not seal the archive prematurely.
        if (page.documents.isEmpty() && page.nextFromMessageId == 0L && page.newestScannedId == 0L &&
            (cursor.page != 0L || cursor.latest == 0L)) {
            delay(350)
            ensureActive(key, drive)
            page = client.channelMediaPage(source.id, cursor.page)
        }
        val newest = maxOf(cursor.newest, page.newestScannedId)
        var copyTopic: Long? = null
        for (item in page.documents.sortedByDescending { it.messageId }) {
            if (item.messageId <= cursor.latest) break
            if (!source.includes(item.forumTopicId)) continue
            ensureResponsive(drive)
            check(item.chatId == source.id)
            val mime = MimeTypes.effective(item.mimeType, item.fileName)
            val inserted = catalog.add(key.name, item, mime, ChannelKind.of(mime, item.animation))
            if (source.copyFrom > 0 && source.id != drive && item.dateSeconds.toLong() >= source.copyFrom &&
                ChannelKind.of(mime, item.animation) != ChannelKind.FILE) {
                ensureActive(key, drive)
                val current = decode(store.data.first()[key]).find { it.id == source.id && it.enabled }
                if (current?.copyFrom == source.copyFrom) {
                    check(!settings.preferences.first().encryptFiles) { "Cópia pausada por criptografia. Progresso salvo." }
                    val title = "DiskGram • ${source.id}"
                    val topic = copyTopic ?: (client.listTopics(drive).firstOrNull { it.name == title }?.topicId
                        ?: client.createTopic(drive, title) ?: error("Falha ao criar a pasta do canal"))
                    copyTopic = topic
                    val marker = "DGcopy${source.id.toString().replace("-", "n")}m${item.messageId}"
                    try {
                        if (!client.backupMarkerExists(drive, topic, item, marker)) {
                            client.copyChannelMedia(item, drive, topic, marker)
                        }
                    } catch (_: com.drdisagree.diskgram.core.telegram.ChannelMediaRestricted) {
                        mutableStatus.update { it.copy(restricted = it.restricted + 1) }
                        log(key, "O canal restringiu a cópia desta mídia.", channel = source.title)
                    }
                }
            }
            if (inserted) added++ else existing++
            mutableStatus.update { if (inserted) it.copy(copied = it.copied + 1) else it.copy(existing = it.existing + 1) }
        }
        val done = page.nextFromMessageId == 0L || page.nextFromMessageId <= cursor.latest
        check(done || cursor.page == 0L || page.nextFromMessageId < cursor.page) { "O Telegram não avançou a página de mídias. Tente novamente." }
        cursor = if (done) MediaCursor(latest = maxOf(newest, cursor.latest))
            else cursor.copy(page = page.nextFromMessageId, newest = newest)
        if (checkpoint) update(key, source.id) { it.copy(media = cursor) }
        return Triple(cursor, added, existing)
    }
}
