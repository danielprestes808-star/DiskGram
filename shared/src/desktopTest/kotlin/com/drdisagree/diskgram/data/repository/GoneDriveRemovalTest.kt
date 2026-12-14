package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.core.media.ChannelPhotoPreparer
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.core.telegram.TelegramException
import com.drdisagree.diskgram.data.local.entity.StorageChannelEntity
import com.drdisagree.diskgram.domain.repository.ExclusionRepository
import com.drdisagree.diskgram.domain.repository.SyncRepository
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import com.drdisagree.diskgram.core.telegram.StorageChannel
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoneDriveRemovalTest {

    private val harness = SyncHarness()
    private val channels = harness.database.storageChannelDao()
    private var exists: Boolean? = false

    @After
    fun tearDown() = harness.close()

    @Test
    fun `removing a drive whose channel was deleted in Telegram still removes it`() = runBlocking {
        channels.upsert(StorageChannelEntity(chatId = 1, title = "DiskGram", addedAt = 1, lastOpenedAt = 1))
        channels.upsert(StorageChannelEntity(chatId = 2, title = "DiskGram Teste", addedAt = 1, lastOpenedAt = 0))

        val result = repository().deleteRemotely(2)

        assertTrue(result is AppResult.Success)
        assertNull(channels.byId(2))
    }

    @Test
    fun `a drive that still exists keeps its entry when deleting fails`() = runBlocking {
        exists = true
        channels.upsert(StorageChannelEntity(chatId = 1, title = "DiskGram", addedAt = 1, lastOpenedAt = 1))
        channels.upsert(StorageChannelEntity(chatId = 2, title = "DiskGram Teste", addedAt = 1, lastOpenedAt = 0))

        val result = repository().deleteRemotely(2)

        assertTrue(result is AppResult.Failure)
        assertTrue(channels.byId(2) != null)
    }

    private var recovery: StorageChannel? = null

    @Test
    fun recoversOnlyTheVerifiedDriveAndIndexesPhoneFiles() = runBlocking {
        harness.settings.update { it.copy(storageChatId = null,onboardingComplete = true) }
        harness.folderPaths.resolveOrCreate("Photos",chatId=TEST_CHAT)
        val repo = repository()
        repo.refreshKnown()
        assertNull(harness.activeChannel.id())
        assertTrue(repo.activeDriveMissing())
        recovery = StorageChannel(TEST_CHAT + 1,"Other",1)
        repo.refreshKnown()
        assertNull(harness.activeChannel.id())
        recovery = StorageChannel(TEST_CHAT,"Old drive",1)
        repo.refreshKnown()
        assertEquals(TEST_CHAT,harness.activeChannel.id())
        assertEquals(1,channels.all().size)
        val video = manifest("phone","video.mp4").copy(
            mimeType = "video/mp4", origin = com.drdisagree.diskgram.domain.model.FileOrigin.PHONE)
        harness.telegram.documents = listOf(document(40,harness.caption(video)))
        assertTrue(harness.newSync().syncOnStart() is AppResult.Success)
        assertEquals(1,channels.fileCount(TEST_CHAT))
        val spec = com.drdisagree.diskgram.domain.model.FileQuerySpec(
            chatId = TEST_CHAT, personalMedia = true,
            origin = com.drdisagree.diskgram.domain.model.FileOrigin.PHONE,
            categories = listOf(com.drdisagree.diskgram.domain.model.FileCategory.VIDEO))
        val ids = harness.database.fileDao().idList(com.drdisagree.diskgram.data.local.FileQueryBuilder.buildIds(spec))
        assertEquals(listOf("phone"),ids)
        repo.refreshKnown()
        assertEquals(1,channels.all().size)
    }

    @Test
    fun doesNotPickBetweenDifferentPreviousDrives() = runBlocking {
        harness.settings.update { it.copy(storageChatId = null,onboardingComplete = true) }
        harness.folderPaths.resolveOrCreate("Photos",chatId=TEST_CHAT)
        harness.folderPaths.resolveOrCreate("Photos",chatId=TEST_CHAT+1)
        recovery = StorageChannel(TEST_CHAT,"Old drive",1)
        repository().refreshKnown()
        assertNull(harness.activeChannel.id())
        assertTrue(channels.all().isEmpty())
    }

    private fun repository() = ChannelRepositoryImpl(
        channelDao = channels,
        telegramClient = object : TelegramClient by unused() {
            override suspend fun recoverDrive(chatId: Long) = recovery
            override suspend fun ensureStorageChat(knownChatId: Long?) = requireNotNull(knownChatId)
            override suspend fun fetchChannelPhoto(chatId: Long): String? = null
            override suspend fun deleteStorageChannel(chatId: Long) {
                throw TelegramException(400, "The chat can't be deleted")
            }

            override suspend fun chatExists(chatId: Long): Boolean? = exists
        },
        settingsRepository = harness.settings,
        syncRepository = unused<SyncRepository>(),
        channelOwnership = ChannelOwnership(
            harness.database.fileDao(),
            harness.database.folderDao(),
            harness.database.exclusionDao()
        ),
        exclusionRepository = object : ExclusionRepository by unused() {
            override suspend fun ensureDefaults(chatId: Long) = Unit
        },
        photoPreparer = unused<ChannelPhotoPreparer>(),
        storagePaths = unused<AppStoragePaths>(),
        topicImporter = TopicImporter(harness.telegram, harness.database.folderDao())
    )
}
