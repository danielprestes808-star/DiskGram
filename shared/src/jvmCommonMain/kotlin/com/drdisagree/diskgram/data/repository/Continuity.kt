package com.drdisagree.diskgram.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.drdisagree.diskgram.core.crypto.*
import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.core.telegram.*
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.domain.model.UserPreferences
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class HistoryPoint(
    val chat: Long, val message: Long, val position: Long, val played: Long,
    val favorite: Boolean, val later: Boolean, val album: String, val edited: Long
)

@Serializable
internal data class FilePosition(val ms: Long, val updated: Long)

internal fun UserPreferences.portableSettings(): Map<String, String> = mapOf(
    "theme" to theme.name,
    "themeStyle" to themeStyle.name,
    "layoutDensity" to layoutDensity.name,
    "viewMode" to viewMode.name,
    "galleryViewMode" to galleryViewMode.name,
    "sortField" to sortField.name,
    "sortDirection" to sortDirection.name,
    "gallerySortField" to gallerySortField.name,
    "gallerySortDirection" to gallerySortDirection.name,
    "themeColor" to themeColor?.name.orEmpty(), "grid" to gridSize.toString(),
    "galleryGrid" to galleryGridSize.toString(), "albums" to albumGridSize.toString(),
    "textScale" to textPreviewScale.toString(), "audio" to preferredAudioLanguage,
    "subtitles" to preferredSubtitleLanguage
)

private inline fun <reified T : Enum<T>> T.restore(value: String?) =
    enumValues<T>().firstOrNull { it.name == value } ?: this

internal fun UserPreferences.withPortableSettings(values: Map<String, String>): UserPreferences = copy(
    theme = theme.restore(values["theme"]),
    themeStyle = themeStyle.restore(values["themeStyle"]),
    layoutDensity = layoutDensity.restore(values["layoutDensity"]),
    viewMode = viewMode.restore(values["viewMode"]),
    galleryViewMode = galleryViewMode.restore(values["galleryViewMode"]),
    sortField = sortField.restore(values["sortField"]),
    sortDirection = sortDirection.restore(values["sortDirection"]),
    gallerySortField = gallerySortField.restore(values["gallerySortField"]),
    gallerySortDirection = gallerySortDirection.restore(values["gallerySortDirection"]),
    themeColor = when (val color = values["themeColor"]) {
        null -> themeColor
        "" -> null
        else -> com.drdisagree.diskgram.domain.model.ThemeColor.entries.firstOrNull { it.name == color } ?: themeColor
    },
    gridSize = values["grid"]?.toIntOrNull()?.takeIf { it in 1..8 } ?: gridSize,
    galleryGridSize = values["galleryGrid"]?.toIntOrNull()?.takeIf { it in 1..8 } ?: galleryGridSize,
    albumGridSize = values["albums"]?.toIntOrNull()?.takeIf { it in 1..8 } ?: albumGridSize,
    textPreviewScale = values["textScale"]?.toFloatOrNull()?.takeIf { it in 0.5f..3f } ?: textPreviewScale,
    preferredAudioLanguage = values["audio"]?.take(40) ?: preferredAudioLanguage,
    preferredSubtitleLanguage = values["subtitles"]?.take(40) ?: preferredSubtitleLanguage
)

@Serializable
internal data class PortableLibrary(
    val channels: List<Long>, val pinned: List<Long>, val columns: Int, val grouping: String, val preferences: Map<String, String> = emptyMap()
)

@Serializable
data class DeviceNote(val target: String, val body: String, val created: Long)

@Serializable
internal data class ContinuitySnapshot(
    val scope: String, val device: String, val platform: String, val updated: Long,
    val seen: List<String>, val history: List<HistoryPoint>, val version: Int = 1,
    val positions: Map<String, FilePosition> = emptyMap(), val library: PortableLibrary? = null, val alias: String = "", val note: DeviceNote? = null, val links: LinkRecord = LinkRecord(), val nearby: NearbyOffer? = null
)

data class Peer(val id: String, val label: String, val updated: Long, val sources: Int? = null, val alias: String = "", val note: String? = null,
    val paired: Boolean = false, val pendingLink: Boolean = false, val requested: Long? = null, val reply: String = "", val catalogRequested: Boolean = false, val nearby: NearbyOffer? = null)
data class ConnectState(val drive: Long? = null, val enabled: Boolean = false, val busy: Boolean = false,
    val message: String = "", val peers: List<Peer> = emptyList(), val lastSync: Long = 0, val library: Boolean = false, val localId: String = "", val alias: String = "", val code: String = "", val expires: Long = 0, val backgroundActivity: Boolean = false, val followDevice: String = "")

class Continuity(
    private val client: TelegramClient, private val catalog: ChannelCatalog,
    private val settings: SettingsRepository, private val store: DataStore<Preferences>,
    private val channels: ChannelBackups, private val keys: WrappedKeyRepository,
    private val crypto: StreamCrypto, private val paths: AppStoragePaths
) {
    private data class LocalOffer(val drive: Long, val sender: String, val file: NearbyOffer)
    private val outgoing = java.util.concurrent.atomic.AtomicReference<LocalOffer?>()
    @Volatile private var published: NearbyOffer? = null

    suspend fun advertise(drive: Long, sender: String, file: NearbyOffer): Boolean {
        val state = current.value
        require(state.drive == drive && state.localId == sender && state.enabled &&
            state.peers.any { it.id == file.target && it.paired })
        check(outgoing.compareAndSet(null, LocalOffer(drive, sender, file)))
        sync(drive)
        return published === file
    }

    fun withdraw(drive: Long, file: NearbyOffer) {
        val value = outgoing.get() ?: return
        if (value.file === file && outgoing.compareAndSet(value, null) && ::background.isInitialized) {
            background.launch(Dispatchers.IO) { sync(drive) }
        }
    }

    private val pairing = DevicePairing()
    private val mutex = Mutex()
    private val current = MutableStateFlow(ConnectState())
    val state = current.asStateFlow()
    private val codec = Json { ignoreUnknownKeys = true }
    private val cache = mutableMapOf<String, ContinuitySnapshot>()

    private lateinit var background: CoroutineScope
    private fun positions(scope: String) = stringPreferencesKey("positions_$scope")
    private fun decode(text: String?): Map<String, FilePosition> =
        text?.let { codec.decodeFromString<Map<String, FilePosition>>(it) }.orEmpty()

    suspend fun filePlayback(drive: Long, file: String): Pair<Long, (Long) -> Unit> {
        val scope = "channel_backups_${client.getCurrentUser().id}_$drive"
        val id = positions(scope)
        val ms = decode(store.data.first()[id])[file]?.ms ?: 0L
        return ms to { position: Long ->
            val point = FilePosition(position, System.currentTimeMillis())
            background.launch(Dispatchers.IO) {
                try {
                    store.edit {
                        val old = decode(it[id])
                        if ((old[file]?.updated ?: 0L) <= point.updated)
                            it[id] = codec.encodeToString(bounded(old + (file to point)))
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { current.update { it.copy(message = "Falha ao salvar posição.") } }
            }
            Unit
        }
    }

    private fun bounded(points: Map<String, FilePosition>) = points.entries.sortedByDescending { it.value.updated }
        .take(1000).associate { it.key to it.value }

    fun start(scope: CoroutineScope) {
        background = scope
        scope.launch(Dispatchers.IO) {
            combine(client.authState, settings.preferences.map { it.storageChatId }.distinctUntilChanged()) { auth, drive ->
                drive.takeIf { auth == TelegramAuthState.Ready }
            }.distinctUntilChanged().collectLatest { drive ->
                mutex.withLock { cache.clear(); current.value = ConnectState(drive) }
                if (drive != null) while (isActive) {
                    sync(drive)
                    delay(120_000)
                }
            }
        }
    }

    suspend fun restoreLayout(drive: Long, peer: Peer): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val scope = "channel_backups_${client.getCurrentUser().id}_$drive"
            if (settings.preferences.first().storageChatId != drive || !current.value.library ||
                peer !in current.value.peers) return@withLock false
            val layout = cache.values.firstOrNull {
                it.scope == scope && it.device == peer.id && it.updated == peer.updated
            }?.library ?: return@withLock false
            val active = channels.selected(drive).filter { it.enabled }.map { it.id }.toSet()
            check(settings.preferences.first().storageChatId == drive && scope == "channel_backups_${client.getCurrentUser().id}_$drive")
            settings.update { if (it.storageChatId == drive) it.withPortableSettings(layout.preferences) else it }
            channels.configure(drive) { old ->
                old.copy(columns = layout.columns.coerceIn(1, 8),
                    grouping = layout.grouping.takeIf { it in listOf("Dia","Mês","Ano","Sem grupos") } ?: old.grouping,
                    pinned = layout.pinned.intersect(active))
            }
            true
        }
    }

    suspend fun sync(drive: Long, enable: Boolean? = null, library: Boolean? = null, rename: String? = null, send: DeviceNote? = null, link: LinkAction? = null, announce: Boolean = false, backgroundActivity: Boolean? = null, followDevice: String? = null) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (settings.preferences.first().storageChatId != drive) return@withLock
            current.update { if (it.drive == drive) it.copy(busy = true) else ConnectState(drive, busy = true) }
            try {
                val scope = "channel_backups_${client.getCurrentUser().id}_$drive"
                val flag = booleanPreferencesKey("connect_$scope")
                val libraryKey = booleanPreferencesKey("connect_library_$scope")
                if (library != null || enable == false) store.edit { it[libraryKey] = library == true && enable != false }
                if (enable != null) store.edit { it[flag] = enable }
                val followKey = stringPreferencesKey("connect_layout_source_$scope")
                if (enable == false || library == false || followDevice == "") store.edit { it.remove(followKey) }
                val presenceKey = booleanPreferencesKey("connect_presence_$scope")
                if (backgroundActivity != null || enable == false) store.edit {
                    it[presenceKey] = backgroundActivity == true && enable != false
                }
                val config = store.data.first()
                val presence = config[presenceKey] == true
                if (config[flag] != true) {
                    cache.clear()
                    outgoing.set(null)
                    published = null
                    pairing.clear()
                    store.edit { it.remove(stringPreferencesKey("device_links_$scope")) }
                    current.value = ConnectState(drive)
                    return@withLock
                }
                val share = config[libraryKey] == true
                current.update { it.copy(enabled = true, busy = true, library = share) }
                val key = keys.get(CryptoKeys.CONTENT)
                if (key == null || !settings.preferences.first().keyBackupCreated) {
                    current.update { it.copy(message = "Crie ou restaure a chave de recuperação em Segurança.") }
                    return@withLock
                }
                val deviceKey = stringPreferencesKey("connect_device_$scope")
                val device = config[deviceKey] ?: UUID.randomUUID().toString().also { id -> store.edit { it[deviceKey] = id } }
                val aliasKey = stringPreferencesKey("connect_alias_$scope")
                val alias = (rename ?: config[aliasKey].orEmpty()).trim().take(40)
                if (rename != null) store.edit { it[aliasKey] = alias }
                val noteKey = stringPreferencesKey("connect_note_$scope")
                val docs = client.continuityDocuments(drive)
                val peers = mutableListOf<Peer>()
                val snapshots = mutableListOf<ContinuitySnapshot>()
                val seenKey = stringSetPreferencesKey("arrivals_seen_$scope")
                val seen = mutableSetOf<String>()
                val incoming = mutableMapOf<String, FilePosition>()
                var skipped = 0
                val latest = mutableSetOf<String>()
                val remote = docs.filter { it.sizeBytes in 1..MAX_BYTES }.distinctBy { it.caption }.take(20)
                for (doc in remote) {
                    if (doc.caption == "#DiskGramContinuity $device") continue
                    val snapshot = try {
                        val id = scope + ":" + doc.remoteFileId + ":" + doc.uniqueFileId
                        latest.add(id)
                        cache.getOrPut(id) {
                            val download = client.downloadDocument(doc.remoteFileId).first { it is TelegramDownloadEvent.Completed }
                                as TelegramDownloadEvent.Completed
                            val file = File(download.localPath)
                            check(file.length() in 1..MAX_BYTES)
                            val plain = crypto.decryptBytes(key, file.readBytes())
                            codec.decodeFromString<ContinuitySnapshot>(plain.decodeToString()).also {
                                check(it.version == 1 && it.scope == scope && it.history.size <= 2000 &&
                                    it.seen.size <= 10000 && doc.caption == "#DiskGramContinuity ${it.device}")
                            }
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { skipped++; continue }
                    if (snapshot.device == device) continue
                    snapshots.add(snapshot)
                    peers.add(Peer(snapshot.device, snapshot.platform, snapshot.updated, snapshot.library?.channels?.size,
                        snapshot.alias.take(40), snapshot.note?.takeIf {
                            it.target == device && System.currentTimeMillis() - it.created in 0L..86_400_000L
                        }?.body?.take(2000)))
                    seen.addAll(snapshot.seen)
                    for ((id, point) in snapshot.positions) {
                        if (point.ms >= 0 && point.updated > (incoming[id]?.updated ?: 0L)) incoming[id] = point
                    }
                }
                val recovered = if (share) channels.recoverSelections(drive, scope,
                    snapshots.flatMap { it.library?.channels.orEmpty().take(2000) }.toSet().take(2000).toSet()) else 0
                val selections = channels.selected(drive).filter { it.enabled }
                val allowed = selections.map { it.id }
                var portable = if (share) {
                    val options = channels.options(drive).first()
                    val ids = selections.filter { it.topicIds.isEmpty() }.filter { it.group == com.drdisagree.diskgram.core.telegram.SourceGroup.CHANNEL ||
                        it.group == com.drdisagree.diskgram.core.telegram.SourceGroup.SUPERGROUP }.map { it.id }.sorted().take(2000)
                    PortableLibrary(ids, options.pinned.intersect(ids.toSet()).sorted(), options.columns, options.grouping, settings.preferences.first().portableSettings())
                } else null
                for (snapshot in snapshots) {
                    if (catalog.restoreHistory(scope, snapshot.history.filter { it.chat in allowed })) channels.refreshHistory()
                }
                cache.keys.retainAll(latest)
                if (seen.isNotEmpty()) store.edit { it[seenKey] = it[seenKey].orEmpty() + seen }
                val positionKey = positions(scope)
                if (incoming.isNotEmpty()) store.edit { prefs ->
                    val merged = decode(prefs[positionKey]).toMutableMap()
                    for ((id, point) in incoming) if ((merged[id]?.updated ?: 0L) < point.updated) merged[id] = point
                    prefs[positionKey] = codec.encodeToString(bounded(merged))
                }
                val now = System.currentTimeMillis()
                val pending = if (send != null) {
                    require(send.body.length <= 2000 && peers.any { it.id == send.target })
                    send
                } else config[noteKey]?.let {
                    runCatching {
                        codec.decodeFromString<DeviceNote>(crypto.decryptBytes(key, java.util.Base64.getDecoder().decode(it)).decodeToString())
                    }.getOrNull()
                }
                val note = pending?.takeIf { now - it.created in 0L..86_400_000L && it.body.isNotBlank() }
                val linksKey = stringPreferencesKey("device_links_$scope")
                val previous = config[linksKey]?.let { codec.decodeFromString<LinkRecord>(it) } ?: LinkRecord()
                val remoteLinks = snapshots.associate { it.device to it.links }
                val links = pairing.advance(scope, device, previous, remoteLinks, link, now)
                var follow = config[followKey].orEmpty()
                if (!followDevice.isNullOrBlank()) {
                    require(share && links.proofs[followDevice] != null &&
                        links.proofs[followDevice] == remoteLinks[followDevice]?.proofs?.get(device))
                    store.edit { it[followKey] = followDevice }
                    follow = followDevice
                }
                if (follow.isNotEmpty() && (!share || links.proofs[follow] == null ||
                    (follow in remoteLinks && links.proofs[follow] != remoteLinks[follow]?.proofs?.get(device)))) {
                    store.edit { it.remove(followKey) }
                    follow = ""
                }
                if (follow.isNotEmpty() && portable != null) {
                    val layout = snapshots.firstOrNull { it.device == follow }?.library
                    if (layout != null) {
                        check(scope == "channel_backups_${client.getCurrentUser().id}_$drive")
                        val prefs = settings.preferences.first()
                        check(prefs.storageChatId == drive)
                        if (prefs != prefs.withPortableSettings(layout.preferences)) {
                            settings.update { if (it.storageChatId == drive) it.withPortableSettings(layout.preferences) else it }
                        }
                        val options = channels.options(drive).first()
                        val desired = options.copy(columns = layout.columns.coerceIn(1, 8),
                            grouping = layout.grouping.takeIf { it in listOf("Dia","Mês","Ano","Sem grupos") } ?: options.grouping,
                            pinned = layout.pinned.intersect(allowed.toSet()))
                        if (options != desired) channels.configure(drive) { old ->
                            old.copy(columns = desired.columns, grouping = desired.grouping, pinned = desired.pinned)
                        }
                        portable = portable.copy(columns = desired.columns, grouping = desired.grouping,
                            pinned = desired.pinned.intersect(portable.channels.toSet()).sorted(),
                            preferences = settings.preferences.first().portableSettings())
                    }
                }
                val nearby = outgoing.get()?.takeIf { it.drive == drive && it.sender == device }?.file?.takeIf {
                    val proof = links.proofs[it.target]
                    proof != null && proof == remoteLinks[it.target]?.proofs?.get(device) && it.validFor(it.target, now)
                }
                val data = ContinuitySnapshot(scope, device, paths.fileOrigin.name, 0,
                    store.data.first()[seenKey].orEmpty().toList().takeLast(10000).sorted(),
                    catalog.history(scope, allowed), positions = decode(store.data.first()[positionKey]), library = portable, alias = alias, note = note, links = links, nearby = nearby)
                val digest = MessageDigest.getInstance("SHA-256").digest(codec.encodeToString(data).toByteArray())
                    .joinToString("") { "%02x".format(it) }
                val hashKey = stringPreferencesKey("connect_hash_$scope")
                val messageKey = longPreferencesKey("connect_msg_$scope")
                val caption = "#DiskGramContinuity $device"
                val saved = config[messageKey]
                val own = if (saved == null) null else docs.find { it.messageId == saved }
                    ?: client.getDocument(drive, saved)
                val pulse = longPreferencesKey("connect_pulse_$scope")
                val last = config[pulse] ?: 0L
                val refresh = (announce || presence) && links.proofs.isNotEmpty() &&
                    (last > now || now - last >= if (announce) 60_000L else 600_000L)
                if (own == null || config[hashKey] != digest || refresh) {
                    check(settings.preferences.first().storageChatId == drive && scope == "channel_backups_${client.getCurrentUser().id}_$drive")
                    val encrypted = crypto.encryptBytes(key, codec.encodeToString(data.copy(updated = now)).toByteArray())
                    check(encrypted.size <= MAX_BYTES)
                    val file = File.createTempFile("dg-connect-", ".bin", paths.cacheDir)
                    try {
                        file.writeBytes(encrypted)
                        val result = if (own != null) {
                            check(own.caption == caption && own.chatId == drive)
                            client.editDocument(drive, own.messageId, file.path, caption)
                        } else {
                            check(saved == null) { "Missing device record" }
                            val sent = client.uploadDocument(drive, null, file.path, file.name,
                                "application/octet-stream", caption).first { it is TelegramUploadEvent.Completed }
                            (sent as TelegramUploadEvent.Completed).document
                        }
                        store.edit {
                            it[linksKey] = codec.encodeToString(links)
                            it[messageKey] = result.messageId
                            it[hashKey] = digest
                            it[pulse] = now
                            if (note == null) it.remove(noteKey)
                            else if (send != null) it[noteKey] = java.util.Base64.getEncoder().encodeToString(
                                crypto.encryptBytes(key, codec.encodeToString(note).toByteArray()))
                        }
                    } finally { file.delete() }
                }
                published = nearby
                val offer = pairing.offer(scope, now)
                val devices = peers.map { peer ->
                    val other = remoteLinks.getValue(peer.id)
                    val proof = links.proofs[peer.id]
                    val paired = proof != null && proof == other.proofs[device]
                    val requested = (other.requests[device] ?: other.catalogs[device])?.takeIf {
                        paired && now - it in 0L..86_400_000L && kotlin.math.abs(links.answers[peer.id] ?: 0L) != it
                    }
                    val sent = links.requests[peer.id] ?: links.catalogs[peer.id]
                    val reply = if (!paired || sent == null) "" else when (other.answers[device]) {
                        sent -> "Pedido aceito"
                        -sent -> "Pedido recusado"
                        else -> "Aguardando resposta"
                    }
                    peer.copy(paired = paired, pendingLink = !paired && proof != null, requested = requested, reply = reply,
                        catalogRequested = requested != null && other.requests[device] == null,
                        nearby = snapshots.firstOrNull { it.device == peer.id }?.nearby?.takeIf { paired && it.validFor(device, now) })
                }
                current.value = ConnectState(drive, true, false,
                    when {
                        skipped > 0 -> "$skipped registros não puderam ser lidos"
                        recovered > 0 -> "$recovered fontes recuperadas para indexação"
                        share -> "Biblioteca e histórico sincronizados"
                        else -> "Histórico sincronizado"
                    }, devices, now, share, device, alias, offer?.code.orEmpty(), offer?.expires ?: 0L, presence, follow)
            } catch (e: CancellationException) { throw e }
            catch (_: InvalidInvite) { current.update { it.copy(message = "Código inválido ou expirado. Confira a unidade e gere outro código.") } }
            catch (_: Exception) { current.update { it.copy(message = "Falha ao sincronizar. Confira a conexão e a chave da unidade.") } }
            finally { current.update { it.copy(busy = false) } }
        }
    }

    private companion object { const val MAX_BYTES = 2_000_000L }
}
