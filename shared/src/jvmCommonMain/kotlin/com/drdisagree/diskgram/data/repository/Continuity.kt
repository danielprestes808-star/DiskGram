package com.drdisagree.diskgram.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.drdisagree.diskgram.core.crypto.*
import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.core.telegram.*
import com.drdisagree.diskgram.domain.repository.SettingsRepository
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

@Serializable
internal data class PortableLibrary(
    val channels: List<Long>, val pinned: List<Long>, val columns: Int, val grouping: String
)

@Serializable
internal data class ContinuitySnapshot(
    val scope: String, val device: String, val platform: String, val updated: Long,
    val seen: List<String>, val history: List<HistoryPoint>, val version: Int = 1,
    val positions: Map<String, FilePosition> = emptyMap(), val library: PortableLibrary? = null
)

data class Peer(val id: String, val label: String, val updated: Long, val sources: Int? = null)
data class ConnectState(val drive: Long? = null, val enabled: Boolean = false, val busy: Boolean = false,
    val message: String = "", val peers: List<Peer> = emptyList(), val lastSync: Long = 0, val library: Boolean = false)

class Continuity(
    private val client: TelegramClient, private val catalog: ChannelCatalog,
    private val settings: SettingsRepository, private val store: DataStore<Preferences>,
    private val channels: ChannelBackups, private val keys: WrappedKeyRepository,
    private val crypto: StreamCrypto, private val paths: AppStoragePaths
) {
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
            channels.configure(drive) { old ->
                old.copy(columns = layout.columns.coerceIn(1, 8),
                    grouping = layout.grouping.takeIf { it in listOf("Dia","Mês","Ano","Sem grupos") } ?: old.grouping,
                    pinned = layout.pinned.intersect(active))
            }
            true
        }
    }

    suspend fun sync(drive: Long, enable: Boolean? = null, library: Boolean? = null) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (settings.preferences.first().storageChatId != drive) return@withLock
            current.update { it.copy(drive = drive, busy = true) }
            try {
                val scope = "channel_backups_${client.getCurrentUser().id}_$drive"
                val flag = booleanPreferencesKey("connect_$scope")
                val libraryKey = booleanPreferencesKey("connect_library_$scope")
                if (library != null || enable == false) store.edit { it[libraryKey] = library == true && enable != false }
                if (enable != null) store.edit { it[flag] = enable }
                val config = store.data.first()
                if (config[flag] != true) {
                    cache.clear()
                    current.value = ConnectState(drive)
                    return@withLock
                }
                val share = config[libraryKey] == true
                current.value = ConnectState(drive, enabled = true, busy = true, library = share)
                val key = keys.get(CryptoKeys.CONTENT)
                if (key == null || !settings.preferences.first().keyBackupCreated) {
                    current.update { it.copy(message = "Crie ou restaure a chave de recuperação em Segurança.") }
                    return@withLock
                }
                val deviceKey = stringPreferencesKey("connect_device_$scope")
                val device = config[deviceKey] ?: UUID.randomUUID().toString().also { id -> store.edit { it[deviceKey] = id } }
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
                    peers.add(Peer(snapshot.device, snapshot.platform, snapshot.updated, snapshot.library?.channels?.size))
                    seen.addAll(snapshot.seen)
                    for ((id, point) in snapshot.positions) {
                        if (point.ms >= 0 && point.updated > (incoming[id]?.updated ?: 0L)) incoming[id] = point
                    }
                }
                val recovered = if (share) channels.recoverSelections(drive, scope,
                    snapshots.flatMap { it.library?.channels.orEmpty().take(2000) }.toSet().take(2000).toSet()) else 0
                val selections = channels.selected(drive).filter { it.enabled }
                val allowed = selections.map { it.id }
                val portable = if (share) {
                    val options = channels.options(drive).first()
                    val ids = selections.filter { it.group == com.drdisagree.diskgram.core.telegram.SourceGroup.CHANNEL ||
                        it.group == com.drdisagree.diskgram.core.telegram.SourceGroup.SUPERGROUP }.map { it.id }.sorted().take(2000)
                    PortableLibrary(ids, options.pinned.intersect(ids.toSet()).sorted(), options.columns, options.grouping)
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
                val data = ContinuitySnapshot(scope, device, paths.fileOrigin.name, 0,
                    store.data.first()[seenKey].orEmpty().toList().takeLast(10000).sorted(),
                    catalog.history(scope, allowed), positions = decode(store.data.first()[positionKey]), library = portable)
                val digest = MessageDigest.getInstance("SHA-256").digest(codec.encodeToString(data).toByteArray())
                    .joinToString("") { "%02x".format(it) }
                val hashKey = stringPreferencesKey("connect_hash_$scope")
                val messageKey = longPreferencesKey("connect_msg_$scope")
                val caption = "#DiskGramContinuity $device"
                val saved = config[messageKey]
                val own = if (saved == null) null else docs.find { it.messageId == saved }
                    ?: client.getDocument(drive, saved)
                if (own == null || config[hashKey] != digest) {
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
                        store.edit { it[messageKey] = result.messageId; it[hashKey] = digest }
                    } finally { file.delete() }
                }
                current.value = ConnectState(drive, true, false,
                    when {
                        skipped > 0 -> "$skipped registros não puderam ser lidos"
                        recovered > 0 -> "$recovered fontes recuperadas para indexação"
                        share -> "Biblioteca e histórico sincronizados"
                        else -> "Histórico sincronizado"
                    }, peers, now, share)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { current.update { it.copy(message = "Falha ao sincronizar. Confira a conexão e a chave da unidade.") } }
            finally { current.update { it.copy(busy = false) } }
        }
    }

    private companion object { const val MAX_BYTES = 2_000_000L }
}
