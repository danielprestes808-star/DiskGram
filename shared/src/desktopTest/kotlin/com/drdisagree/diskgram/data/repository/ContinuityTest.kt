package com.drdisagree.diskgram.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.drdisagree.diskgram.core.crypto.*
import com.drdisagree.diskgram.core.telegram.*
import com.drdisagree.diskgram.domain.model.UserPreferences
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ContinuityTest {
    private class Prefs : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
            transform(data.value).also { data.value = it }
    }

    @Test fun restoresCompatiblePreferencesWithoutChangingBackupOrSecurity() {
        val source = UserPreferences(gridSize = 6, preferredAudioLanguage = "pt", deleteAfterUpload = true)
        val local = UserPreferences(appLockEnabled = true, storageChatId = 12, encryptFiles = true)
        val restored = local.withPortableSettings(source.portableSettings() + ("albums" to "-1"))
        assertEquals(local.copy(gridSize = 6, preferredAudioLanguage = "pt"), restored)
    }

    @Test fun inviteIsLimitedToItsScopeAndTime() {
        val sender = DevicePairing()
        val receiver = DevicePairing()
        val offer = sender.advance("one", "pc", LinkRecord(), emptyMap(), LinkAction.Invite, 1L)
        val join = LinkAction.Join(sender.offer("one", 1L)!!.code)
        for ((scope, now) in listOf("two" to 2L, "one" to 300001L)) {
            assertTrue(runCatching {
                receiver.advance(scope, "mobile", LinkRecord(), mapOf("pc" to offer), join, now)
            }.exceptionOrNull() is InvalidInvite)
        }
    }

    @Test fun twoDevicesShareEncryptedHistoryOnlyWhenEnabled() = runBlocking {
        val settings = FakeSettings(UserPreferences(storageChatId = TEST_CHAT, keyBackupCreated = true))
        val docs = mutableListOf<RemoteDocument>()
        val files = mutableMapOf<String, File>()
        val client = object : TelegramClient by unused() {
            override suspend fun getCurrentUser() = TelegramUser(1, "A", "", null, "", false)
            override suspend fun conversationChoices() = listOf(
                BackupChannel(11, "Grupo", false, broadcast = false, supergroup = true),
                BackupChannel(12, "Localmente desmarcado", false),
                BackupChannel(13, "Protegido", true),
                BackupChannel(14, "Privado", false, broadcast = false, privateChat = true)
            )
            override suspend fun continuityDocuments(drive: Long) = docs.toList()
            override fun uploadDocument(chatId: Long, topicId: Long?, localPath: String, fileName: String,
                mimeType: String, caption: String, thumbnailPath: String?): Flow<TelegramUploadEvent> {
                val id = docs.size + 1L
                val doc = document(id, caption, File(localPath).length())
                files[doc.remoteFileId] = File(localPath).copyTo(File.createTempFile("dg-test-", ".bin"), true)
                docs.add(doc)
                return flowOf(TelegramUploadEvent.Completed(doc))
            }
            override suspend fun editDocument(chatId: Long, messageId: Long, localPath: String, caption: String): RemoteDocument {
                val index = docs.indexOfFirst { it.messageId == messageId }
                val doc = docs[index].copy(uniqueFileId = "update-${System.nanoTime()}", sizeBytes = File(localPath).length())
                File(localPath).copyTo(files.getValue(doc.remoteFileId), true)
                docs[index] = doc
                return doc
            }
            override fun downloadDocument(remoteFileId: String) = files.getValue(remoteFileId).let {
                flowOf(TelegramDownloadEvent.Completed(it.path, it.length()))
            }
        }
        val scope = "channel_backups_1_$TEST_CHAT"
        val keys = object : WrappedKeyRepository by unused() {
            override fun get(name: String) = ByteArray(32) { 7 }
        }
        suspend fun device(sender: Boolean = false): Triple<Continuity, ChannelCatalog, Prefs> {
            val paths = FakeStoragePaths()
            val db = ChannelCatalog(File(paths.filesDir, "channels.db"))
            val prefs = Prefs()
            val channels = ChannelBackups(client, db, settings, prefs)
            channels.select(TEST_CHAT, BackupChannel(10, "Cinema", false), true)
            if (sender) {
                for (i in 11L..14L) channels.select(TEST_CHAT, BackupChannel(i, "Origem", false), true)
                channels.configure(TEST_CHAT) { it.copy(columns = 6, grouping = "Ano", pinned = setOf(11L, 12L)) }
            } else channels.select(TEST_CHAT, BackupChannel(12, "Local", false), false)
            db.add(scope, document(23, "").copy(chatId = 10), "video/mp4")
            return Triple(Continuity(client, db, settings, prefs, channels, keys, StreamCrypto(), paths), db, prefs)
        }
        try {
            val (pc, first, a) = device(true)
            val (mobile, second, b) = device()
            val point = HistoryPoint(10, 23, 25000, 80, true, false, "Cinema", 75)
            first.restoreHistory(scope, listOf(point))
            val seen = stringSetPreferencesKey("arrivals_seen_$scope")
            a.edit { it[seen] = setOf("c:10:23") }
            val positionKey = stringPreferencesKey("positions_$scope")
            a.edit { it[positionKey] = """{"video":{"ms":15000,"updated":100}}""" }
            pc.sync(TEST_CHAT)
            assertTrue(docs.isEmpty())
            pc.sync(TEST_CHAT, true, library = true)
            assertEquals(pc.state.value.message, 1, docs.size)
            assertFalse(files.values.single().readBytes().decodeToString().contains("Cinema"))
            mobile.sync(TEST_CHAT, true, library = true)
            assertEquals(mobile.state.value.message, 1, mobile.state.value.peers.size)
            val restored = ChannelBackups(client, second, settings, b)
            assertEquals(setOf(10L,11L), restored.selected(TEST_CHAT).filter { it.enabled }.map { it.id }.toSet())
            assertTrue(restored.selected(TEST_CHAT).all { it.copyFrom == 0L })
            assertEquals(3, restored.options(TEST_CHAT).first().columns)
            assertEquals(point, second.history(scope, listOf(10L)).single())
            assertEquals(setOf("c:10:23"), b.data.value[seen])
            assertEquals(15000L, mobile.filePlayback(TEST_CHAT, "video").first)
            mobile.sync(TEST_CHAT)
            assertEquals(2, docs.size)
            assertTrue(mobile.restoreLayout(TEST_CHAT, mobile.state.value.peers.single()))
            assertEquals(6, restored.options(TEST_CHAT).first().columns)
            assertEquals(setOf(11L), restored.options(TEST_CHAT).first().pinned)
            val recipient = mobile.state.value.peers.single().id
            mobile.sync(TEST_CHAT, rename = "Telefone", send = DeviceNote(recipient, "Teste de recado", System.currentTimeMillis()))
            assertFalse(files.values.any { it.readBytes().decodeToString().contains("Teste de recado") })
            pc.sync(TEST_CHAT)
            assertEquals("Telefone", pc.state.value.peers.single().alias)
            assertEquals("Teste de recado", pc.state.value.peers.single().note)
            pc.sync(TEST_CHAT, link = LinkAction.Invite)
            val code = pc.state.value.code
            assertEquals(12, code.length)
            mobile.sync(TEST_CHAT, link = LinkAction.Join("DG1:$code"))
            assertTrue(mobile.state.value.peers.single().pendingLink)
            pc.sync(TEST_CHAT)
            assertTrue(pc.state.value.code.isEmpty())
            assertTrue(pc.state.value.peers.single().paired)
            val outgoing = NearbyOffer(mobile.state.value.localId, "photo.jpg", 123, "192.168.0.2",
                50001, System.currentTimeMillis()+120000, "a".repeat(44), "b".repeat(44))
            assertTrue(pc.advertise(TEST_CHAT, recipient, outgoing))
            mobile.sync(TEST_CHAT)
            assertEquals(outgoing.name, mobile.state.value.peers.single().nearby?.name)
            pc.withdraw(TEST_CHAT, outgoing)
            pc.sync(TEST_CHAT)
            mobile.sync(TEST_CHAT)
            assertNull(mobile.state.value.peers.single().nearby)
            pc.sync(TEST_CHAT, backgroundActivity = true)
            assertTrue(pc.state.value.backgroundActivity)
            pc.sync(TEST_CHAT, backgroundActivity = false)
            assertFalse(pc.state.value.backgroundActivity)
            val pulse = longPreferencesKey("connect_pulse_$scope")
            a.edit { it.remove(pulse) }
            pc.sync(TEST_CHAT, announce = true)
            val edits = docs.map { it.uniqueFileId }
            assertTrue((a.data.first()[pulse] ?: 0L) > 0L)
            pc.sync(TEST_CHAT, announce = true)
            assertEquals(edits, docs.map { it.uniqueFileId })
            assertEquals(2, docs.size)
            mobile.sync(TEST_CHAT, followDevice = recipient)
            assertEquals(recipient, mobile.state.value.followDevice)
            mobile.sync(TEST_CHAT, link = LinkAction.Request(recipient))
            pc.sync(TEST_CHAT)
            val incoming = pc.state.value.peers.single()
            assertNotNull(incoming.requested)
            pc.sync(TEST_CHAT, link = LinkAction.Answer(incoming.id, incoming.requested!!, true))
            mobile.sync(TEST_CHAT)
            assertEquals("Pedido aceito", mobile.state.value.peers.single().reply)
            mobile.sync(TEST_CHAT, link = LinkAction.Request(recipient, catalog = true))
            pc.sync(TEST_CHAT)
            assertTrue(pc.state.value.peers.single().catalogRequested)
            mobile.sync(TEST_CHAT, link = LinkAction.Withdraw(recipient))
            pc.sync(TEST_CHAT)
            assertNull(pc.state.value.peers.single().requested)
            mobile.sync(TEST_CHAT, link = LinkAction.Forget(recipient))
            assertEquals("", mobile.state.value.followDevice)
            pc.sync(TEST_CHAT)
            assertFalse(pc.state.value.peers.single().paired)
            mobile.sync(TEST_CHAT, false)
            assertFalse(mobile.state.value.enabled)
        } finally { files.values.forEach { it.delete() } }
    }
}
