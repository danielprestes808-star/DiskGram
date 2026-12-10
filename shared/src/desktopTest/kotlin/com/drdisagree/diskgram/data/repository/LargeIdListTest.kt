package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.crypto.StreamCrypto
import com.drdisagree.diskgram.data.local.database.inImmediateTransaction
import com.drdisagree.diskgram.data.local.entity.FileEntity
import com.drdisagree.diskgram.domain.model.BackupState
import com.drdisagree.diskgram.domain.model.FileCategory
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeIdListTest {

    private val harness = SyncHarness()
    private val database = harness.database
    private val ids = List(COUNT) { "f$it" }

    @After
    fun tearDown() = harness.close()

    @Test
    fun `sync drops more files deleted elsewhere than one statement can bind`() = runBlocking {
        insertAll()

        harness.newSync().fullResync()

        assertEquals(0, database.fileDao().fileCount(TEST_CHAT))
    }

    @Test
    fun `bulk actions on a selection larger than one statement can bind`() = runBlocking {
        insertAll()
        val repository = repository()

        repository.setFilesFavorite(ids, true)

        assertEquals(COUNT, repository.getFiles(ids).count { it.isFavorite })
        assertEquals(COUNT, repository.observeFilesByIds(ids).first().size)
        assertTrue(repository.moveFiles(ids, null) is AppResult.Success)
    }

    private suspend fun insertAll() {
        database.inImmediateTransaction {
            ids.forEachIndexed { index, id -> database.fileDao().upsert(row(id, index + 1L)) }
        }
    }

    private fun row(id: String, messageId: Long) = FileEntity(
        id = id,
        folderId = null,
        name = "$id.jpg",
        sizeBytes = 10,
        mimeType = "image/jpeg",
        category = FileCategory.IMAGE,
        localPath = null,
        contentHash = null,
        chatId = TEST_CHAT,
        messageId = messageId,
        remoteFileId = "remote-$id",
        remoteUniqueId = "unique-$id",
        backupState = BackupState.BACKED_UP,
        createdAt = 1,
        modifiedAt = 1,
        addedAt = 1
    )

    private fun repository() = FileRepositoryImpl(
        fileDao = database.fileDao(),
        folderDao = database.folderDao(),
        publishScheduler = harness.scheduler,
        localCopyDeleter = unused(),
        telegramClient = harness.telegram,
        manifestCodec = harness.codec,
        folderPathResolver = harness.folderPaths,
        activeChannel = harness.activeChannel,
        noteStore = harness.noteStore,
        streamCrypto = StreamCrypto(),
        wrappedKeyRepository = unused(),
        settingsRepository = harness.settings,
        fileImporter = unused(),
        mediaMetadataExtractor = unused(),
        storagePaths = harness.storagePaths
    )

    private companion object {
        const val COUNT = 33_000
    }
}
