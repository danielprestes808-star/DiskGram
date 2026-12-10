package com.drdisagree.diskgram.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.drdisagree.diskgram.core.files.MimeTypes
import com.drdisagree.diskgram.core.telegram.BackupChannel
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.domain.repository.SyncRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class MediaCursor(val latest: Long = 0, val page: Long = 0, val newest: Long = 0)

@Serializable
data class ChannelSelection(
    val id: Long, val title: String, val enabled: Boolean = true, val topic: Long? = null,
    val media: MediaCursor = MediaCursor(), val restricted: Long = 0
)

data class ChannelBackupStatus(val busy: Boolean = false, val text: String = "")

/** Each Telegram account and destination has independent subscriptions and resumable cursors. */
class ChannelBackups(
    private val client: TelegramClient, private val topics: TopicImporter,
    private val settings: SettingsRepository, private val sync: SyncRepository,
    private val store: DataStore<Preferences>
) {
    private val lock = Mutex()
    val status = MutableStateFlow(ChannelBackupStatus())
    private val codec = Json { ignoreUnknownKeys = true }

    private suspend fun key(drive: Long) =
        stringPreferencesKey("channel_backups_${client.getCurrentUser().id}_$drive")

    private fun decode(value: String?) = value?.let { codec.decodeFromString<List<ChannelSelection>>(it) }.orEmpty()

    suspend fun selected(drive: Long): List<ChannelSelection> = decode(store.data.first()[key(drive)])

    suspend fun choices(drive: Long): List<BackupChannel> = client.backupChannels().filter { it.id != drive }

    suspend fun select(drive: Long, channel: BackupChannel, enabled: Boolean) {
        require(channel.id != drive && (!enabled || !channel.protectedContent))
        val key = key(drive)
        store.edit { prefs ->
            val all = decode(prefs[key]).associateBy { it.id }.toMutableMap()
            all[channel.id] = (all[channel.id] ?: ChannelSelection(channel.id, channel.title))
                .copy(enabled = enabled, title = channel.title)
            prefs[key] = codec.encodeToString(all.values.toList())
        }
    }

    val hasSelections = store.data.map { prefs ->
        prefs.asMap().any { (key, value) ->
            key.name.startsWith("channel_backups_") && value is String && decode(value).any { it.enabled }
        }
    }.distinctUntilChanged()

    private lateinit var appScope: CoroutineScope
    fun syncNow(drive: Long) { appScope.launch(Dispatchers.IO) { run(drive) } }

    fun start(scope: CoroutineScope, poll: Boolean = true) {
        appScope = scope
        if (!poll) return
        scope.launch(Dispatchers.IO) {
            while (true) {
                if (client.authState.value == TelegramAuthState.Ready) {
                    val prefs = settings.preferences.first()
                    if (prefs.onboardingComplete) prefs.storageChatId?.let { run(it) }
                }
                delay(15 * 60_000L)
            }
        }
    }

    suspend fun run(drive: Long) {
        if (!lock.tryLock()) return
        try {
            val key = key(drive)
            val sources = decode(store.data.first()[key]).filter { it.enabled }
            if (sources.isEmpty()) return
            val failures = mutableListOf<String>()
            val channels = choices(drive).associateBy { it.id }
            for (source in sources) {
                if (settings.preferences.first().storageChatId != drive) break
                try {
                    if (decode(store.data.first()[key]).none { it.id == source.id && it.enabled }) continue
                    val channel = channels[source.id] ?: error("Canal indisponível")
                    check(!channel.protectedContent) { "Conteúdo protegido pelo canal" }
                    status.value = ChannelBackupStatus(true, channel.title)
                    val others = decode(store.data.first()[key]).filter { it.id != source.id }.mapNotNull { it.topic }.toSet()
                    val topic = topics.channelTopic(drive, channel.title, source.topic, others)
                    val resume = if (source.topic != null && source.topic != topic)
                        source.copy(media = MediaCursor()) else source
                    update(key, source.id) { it.copy(title = channel.title, topic = topic, media = resume.media) }
                    scan(key, drive, resume, topic)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { failures += "${source.title}: ${e.message}" }
            }
            if (settings.preferences.first().storageChatId == drive && !sync.incrementalSync().isSuccess)
                failures += "As mídias foram processadas. A atualização das pastas ainda está pendente."
            val restricted = decode(store.data.first()[key]).filter { it.enabled }.sumOf { it.restricted }
            if (restricted > 0) failures += "$restricted mídia(s) com cópia restrita pelo Telegram."
            status.value = ChannelBackupStatus(text = failures.joinToString("\n").ifEmpty { "Sincronização concluída" })
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { status.value = ChannelBackupStatus(text = e.message ?: "Falha ao sincronizar") }
        finally {
            status.value = status.value.copy(busy = false)
            lock.unlock()
        }
    }

    private suspend fun update(key: Preferences.Key<String>, id: Long, change: (ChannelSelection) -> ChannelSelection) {
        store.edit { prefs -> prefs[key] = codec.encodeToString(decode(prefs[key]).map { if (it.id == id) change(it) else it }) }
    }

    private suspend fun scan(key: Preferences.Key<String>, drive: Long, source: ChannelSelection, topic: Long) {
        var cursor = source.media
        do {
            if (settings.preferences.first().storageChatId != drive ||
                client.authState.value != TelegramAuthState.Ready || key(drive) != key ||
                decode(store.data.first()[key]).none { it.id == source.id && it.enabled }) return
            val page = client.channelMediaPage(source.id, cursor.page)
            val newest = maxOf(cursor.newest, page.newestScannedId)
            for (item in page.documents) {
                if (item.messageId <= cursor.latest) break
                val mime = MimeTypes.effective(item.mimeType, item.fileName)
                if (!mime.startsWith("image/") && !mime.startsWith("video/")) continue
                if (settings.preferences.first().storageChatId != drive ||
                    decode(store.data.first()[key]).none { it.id == source.id && it.enabled }) return
                val marker = "DGMedia${source.id.toULong().toString(36)}x${item.messageId.toString(36)}"
                var restricted = false
                if (!client.backupMarkerExists(drive, topic, item, marker)) {
                    try { client.copyChannelMedia(item, drive, topic, marker) }
                    catch (_: com.drdisagree.diskgram.core.telegram.ChannelMediaRestricted) { restricted = true }
                }
                update(key, source.id) { it.copy(media = cursor.copy(page = item.messageId, newest = newest),
                    restricted = it.restricted + if (restricted) 1 else 0) }
            }
            val done = page.nextFromMessageId == 0L || page.nextFromMessageId <= cursor.latest
            check(done || page.nextFromMessageId != cursor.page) { "O Telegram repetiu a página de mídias" }
            cursor = if (done) MediaCursor(latest = maxOf(newest, cursor.latest))
                else cursor.copy(page = page.nextFromMessageId, newest = newest)
            update(key, source.id) { it.copy(media = cursor) }
        } while (!done)
    }
}
