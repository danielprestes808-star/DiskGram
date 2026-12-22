package com.drdisagree.diskgram.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.drdisagree.diskgram.core.common.AppError
import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.telegram.*
import com.drdisagree.diskgram.domain.repository.SyncRepository
import com.drdisagree.diskgram.domain.repository.SyncStats
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test

class ChannelSyncRecoveryTest {
    private class Fixture : AutoCloseable {
        val h = SyncHarness()
        val source = BackupChannel(10, "Fotos", false)
        var sources = listOf(source)
        var account = 1L
        var copies = 0
        var indexFails = false
        var failSource: Long? = null
        var restrict = false
        var onCopy: suspend () -> Unit = {}
        var onDiscover: suspend () -> Unit = {}
        var page: (Long) -> RemoteDocumentPage = { cursor ->
            RemoteDocumentPage(listOf(3L, 2L, 1L).filter { cursor == 0L || it < cursor }
                .map { document(it, "").copy(fileName = "photo.jpg") }, 0)
        }
        val markers = mutableSetOf<String>()
        val store = object : DataStore<Preferences> {
            private val lock = Mutex()
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = lock.withLock {
                transform(data.value).also { data.value = it }
            }
        }
        val telegram = object : TelegramClient by unused() {
            override val authState = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Ready)
            override suspend fun getCurrentUser() = TelegramUser(account, "A", "", null, "", false)
            override suspend fun conversationChoices() = sources
            override suspend fun backupChannels(): List<BackupChannel> { onDiscover(); return sources }
            override suspend fun listTopics(chatId: Long, enableForum: Boolean) = listOf(TopicInfo(55, "Fotos"))
            override suspend fun createTopic(chatId: Long, name: String) = 56L
            override suspend fun renameTopic(chatId: Long, topicId: Long, title: String) = Unit
            override suspend fun channelMediaPage(source: Long, cursor: Long) = page(cursor).let {
                it.copy(documents = it.documents.map { doc -> doc.copy(chatId = source) })
            }
        }
        private val index = object : ChannelCatalog(java.io.File("unused")) {
            override suspend fun add(scope: String, item: RemoteDocument, mime: String, kind: String): Boolean {
                if (item.chatId == failSource || indexFails) error("Falha no catálogo")
                if (!markers.add("$scope/${item.chatId}/${item.messageId}")) return false
                copies++
                onCopy()
                return true
            }
        }
        fun service() = ChannelBackups(telegram, index, h.settings, store)
        override fun close() = h.close()
    }

    @Test fun automaticSyncOnLoginAndSelectionIgnoresProgressWrites() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            val job = SupervisorJob()
            try {
                service.select(TEST_CHAT, f.source, true)
                service.start(CoroutineScope(job), poll = false)
                f.h.settings.update { it.copy(onboardingComplete = true) }
                withTimeout(5000) { service.observeSelected(TEST_CHAT).first { it.first().media.latest > 0 } }
                val second = BackupChannel(11, "Videos", false)
                f.sources = f.sources + second
                service.select(TEST_CHAT, second, true)
                withTimeout(5000) { service.observeSelected(TEST_CHAT).first { it.last().media.latest > 0 } }
                service.status.first { !it.busy }
                val logCount = service.logs(TEST_CHAT).first().size
                delay(1300)
                assertEquals(logCount, service.logs(TEST_CHAT).first().size)
                assertEquals(6, f.copies)
            } finally {
                job.cancelAndJoin()
            }
        }
    }

    @Test fun librarySettingsAndPinAreScopedByAccountAndDrive() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.configure(TEST_CHAT) { it.copy(pinned = setOf(10), covers = mapOf(10L to 12L), columns = 5) }
            assertTrue(service.unlock(TEST_CHAT, "123456", true))
            assertFalse(service.unlock(TEST_CHAT, "654321", true))
            assertTrue(service.unlock(TEST_CHAT, "123456", false))
            assertFalse(service.hasPin(TEST_CHAT + 1))
            assertFalse(service.hasSelections.first())
            assertEquals(12L, f.service().options(TEST_CHAT).first().covers[10L])
            f.account++
            assertEquals(LibraryOptions(), service.options(TEST_CHAT).first())
            assertFalse(service.hasPin(TEST_CHAT))
        }
    }

    @Test fun automaticDiscoveryRespectsConsentAndManualExclusions() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            val chat = BackupChannel(50, "Private", false, broadcast = false, privateChat = true)
            f.sources = listOf(f.source, chat, BackupChannel(90, "Protected", true))
            service.discovery(TEST_CHAT, setOf(ChatSource.CHANNELS))
            assertEquals(listOf(10L), service.selected(TEST_CHAT).map { it.id })
            service.select(TEST_CHAT, f.source, false)
            f.sources += BackupChannel(20, "New", false)
            assertTrue(service.run(TEST_CHAT))
            assertEquals(listOf(20L), service.selected(TEST_CHAT).filter { it.enabled }.map { it.id })
            service.discovery(TEST_CHAT, setOf(ChatSource.PRIVATE))
            assertEquals(listOf(50L), service.selected(TEST_CHAT).filter { it.enabled }.map { it.id })
            service.discovery(TEST_CHAT, emptySet())
            assertFalse(service.hasSelections.first())
        }
    }

    @Test fun audioAndDocumentsAreIndexed() = runBlocking {
        Fixture().use { f ->
            f.page = { RemoteDocumentPage(listOf(
                document(3, "").copy(fileName = "song.mp3", mimeType = "audio/mpeg"),
                document(2, "").copy(fileName = "report.pdf", mimeType = "application/pdf")
            ), 0) }
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            assertTrue(service.run(TEST_CHAT))
            assertEquals(2, f.copies)
            assertTrue(service.run(TEST_CHAT))
            assertEquals(2, f.copies)
        }
    }

    @Test fun temporaryEmptyPageIsCheckedBeforeClosingHistory() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            var attempts = 0
            f.page = { cursor ->
                when {
                    cursor == 0L -> RemoteDocumentPage(listOf(document(7, "")), 7)
                    attempts++ == 0 -> RemoteDocumentPage(emptyList(), 0)
                    else -> RemoteDocumentPage(listOf(document(1, "")), 0)
                }
            }
            assertTrue(service.run(TEST_CHAT))
            assertEquals(2, attempts)
            assertEquals(2, f.copies)
            assertEquals(7L, service.selected(TEST_CHAT).single().media.latest)
        }
    }

    @Test fun resetRescansHistoryWithoutDuplicatingEntries() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            assertTrue(service.run(TEST_CHAT))
            assertEquals(3, f.copies)
            assertEquals(3L, service.selected(TEST_CHAT).single().media.latest)
            service.reset(TEST_CHAT)
            assertEquals(0L, service.selected(TEST_CHAT).single().media.latest)
            assertEquals(0L, service.selected(TEST_CHAT).single().media.page)
            assertTrue(service.run(TEST_CHAT))
            assertEquals(3, f.copies)
            assertEquals(3, f.markers.size)
            assertEquals(3L, service.selected(TEST_CHAT).single().media.latest)
        }
    }

    @Test fun protectedChannelIsSelectableAndIndexed() = runBlocking {
        Fixture().use { f ->
            f.sources = listOf(BackupChannel(10, "Fotos", true))
            val service = f.service()
            service.select(TEST_CHAT, f.sources.single(), true)
            assertTrue(service.run(TEST_CHAT))
            assertEquals(3, f.copies)
        }
    }

    @Test fun recentPostsAppearBeforeResumingTheArchive() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            var live = false
            f.page = { cursor ->
                if (cursor == 0L) RemoteDocumentPage(listOf(document(if (live) 10L else 8L, "")), 8)
                else {
                    if (!live) error("interrupted")
                    check(f.copies == 2)
                    RemoteDocumentPage(listOf(document(1L, "")), 0)
                }
            }
            assertFalse(service.run(TEST_CHAT))
            live = true
            assertTrue(service.run(TEST_CHAT))
            assertEquals(3, f.copies)
            assertEquals(8L, service.selected(TEST_CHAT).single().media.latest)
            assertTrue(service.run(TEST_CHAT))
            assertEquals(10L, service.selected(TEST_CHAT).single().media.latest)
        }
    }

    @Test fun stopPreservesCursorAndResumeDoesNotDuplicate() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            f.onCopy = { service.stop(TEST_CHAT) }
            assertFalse(service.run(TEST_CHAT))
            assertEquals(1, f.copies)
            assertEquals(0L, service.selected(TEST_CHAT).single().media.page)
            assertFalse(service.status.value.busy)
            assertTrue(service.status.value.failed)
            assertTrue(service.logs(TEST_CHAT).first().any { it.level == "AVISO" && it.message.contains("interrompida") })
            f.onCopy = {}
            val restarted = f.service()
            assertTrue(restarted.run(TEST_CHAT))
            assertEquals(3, f.copies)
            assertEquals(3L, restarted.selected(TEST_CHAT).single().media.latest)
            assertTrue(restarted.run(TEST_CHAT))
            assertEquals(3, f.copies)
        }
    }

    @Test fun changingDriveNeverReportsSuccessfulSync() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            f.onCopy = { f.h.settings.update { it.copy(storageChatId = TEST_CHAT + 1) } }
            assertFalse(service.run(TEST_CHAT))
            assertEquals(1, f.copies)
            assertTrue(service.status.value.text.contains("unidade ativa mudou"))
            assertEquals(0L, service.selected(TEST_CHAT).single().media.page)
        }
    }

    @Test fun failingChannelDoesNotPreventNextChannelAndLogsSurviveRestart() = runBlocking {
        Fixture().use { f ->
            f.sources = listOf(f.source, BackupChannel(20, "Vídeos", false))
            f.failSource = 10
            val service = f.service()
            service.selectMany(TEST_CHAT, f.sources, true)
            assertFalse(service.run(TEST_CHAT))
            assertEquals(3, f.copies)
            val logs = f.service().logs(TEST_CHAT).first()
            assertTrue(logs.any { it.channel == "Fotos" && it.level == "ERRO" })
            assertTrue(logs.any { it.channel == "Vídeos" && it.message.startsWith("Canal processado:") })
            assertTrue(service.hasSelections.first())
            assertTrue(service.logs(TEST_CHAT + 1).first().isEmpty())
            f.account = 2
            assertTrue(service.logs(TEST_CHAT).first().isEmpty())
        }
    }

    @Test fun busyIsVisibleDuringDiscoveryAndConcurrentRunDoesNotStart() = runBlocking {
        Fixture().use { f ->
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            f.onDiscover = { entered.complete(Unit); release.await() }
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            val first = async { service.run(TEST_CHAT) }
            entered.await()
            assertTrue(service.status.value.busy)
            assertFalse(service.run(TEST_CHAT))
            release.complete(Unit)
            assertTrue(first.await())
            assertEquals(3, f.copies)
        }
    }

    @Test fun bulkSelectionIsAtomicAndLogsAreNotDecodedAsSelections() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            val result = runCatching { service.selectMany(TEST_CHAT, listOf(f.source, BackupChannel(TEST_CHAT, "Unidade", false)), true) }
            assertTrue(result.isFailure)
            assertTrue(service.selected(TEST_CHAT).isEmpty())
            service.select(TEST_CHAT, f.source, true)
            assertTrue(service.run(TEST_CHAT))
            service.select(TEST_CHAT, f.source, false)
            assertFalse(service.hasSelections.first())
            assertTrue(service.logs(TEST_CHAT).first().isNotEmpty())
        }
    }

    @Test fun catalogWriteFailureRetriesFromCheckpoint() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)

            f.indexFails = true
            assertFalse(service.run(TEST_CHAT))
            assertEquals(0, f.copies)
            assertEquals(0L, service.selected(TEST_CHAT).single().media.page)
            assertTrue(service.status.value.text.contains("catálogo"))
            f.indexFails = false
            assertTrue(service.run(TEST_CHAT))
            assertEquals(0, service.status.value.restricted)
        }
    }

    @Test fun repeatedPageFailsWithoutLoopingAndCanBeRetried() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            f.page = { RemoteDocumentPage(emptyList(), 5, 6) }
            assertFalse(service.run(TEST_CHAT))
            assertTrue(service.status.value.text.contains("não avançou"))
            assertEquals(5L, service.selected(TEST_CHAT).single().media.page)
        }
    }

    @Test fun logsHaveBoundedHistory() = runBlocking {
        Fixture().use { f ->
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            f.sources = emptyList()
            repeat(75) { assertFalse(service.run(TEST_CHAT)) }
            assertEquals(200, service.logs(TEST_CHAT).first().size)
        }
    }

    @Test fun coroutineCancellationIsLoggedAndReleasesLock() = runBlocking {
        Fixture().use { f ->
            val entered = CompletableDeferred<Unit>()
            f.onDiscover = { entered.complete(Unit); awaitCancellation() }
            val service = f.service()
            service.select(TEST_CHAT, f.source, true)
            val job = launch { service.run(TEST_CHAT) }
            entered.await()
            job.cancelAndJoin()
            assertFalse(service.status.value.busy)
            assertTrue(service.logs(TEST_CHAT).first().last().message.contains("sistema"))
            f.onDiscover = {}
            assertTrue(service.run(TEST_CHAT))
        }
    }
}
