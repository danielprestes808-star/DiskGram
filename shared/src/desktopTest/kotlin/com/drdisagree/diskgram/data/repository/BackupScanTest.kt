package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.dispatchers.DispatcherProvider
import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.core.files.Hashing
import com.drdisagree.diskgram.core.files.StorageInspector
import com.drdisagree.diskgram.core.media.MediaInfo
import com.drdisagree.diskgram.core.media.MediaMetadataExtractor
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.core.telegram.TelegramLimits
import com.drdisagree.diskgram.core.transfer.CountingBackupSessionTracker
import com.drdisagree.diskgram.core.transfer.TransferScheduler
import com.drdisagree.diskgram.data.local.entity.BackupRecordEntity
import com.drdisagree.diskgram.domain.model.BackupSessionStatus
import com.drdisagree.diskgram.domain.model.BackupState
import com.drdisagree.diskgram.domain.model.BackupTrigger
import com.drdisagree.diskgram.domain.model.Exclusion
import com.drdisagree.diskgram.domain.model.ExclusionType
import com.drdisagree.diskgram.domain.model.FileOrigin
import com.drdisagree.diskgram.domain.repository.ChannelRepository
import com.drdisagree.diskgram.domain.repository.ExclusionRepository
import com.drdisagree.diskgram.domain.repository.FileRepository
import com.drdisagree.diskgram.domain.usecase.DecideBackupActionUseCase
import com.drdisagree.diskgram.domain.usecase.EvaluateExclusionsUseCase
import com.drdisagree.diskgram.domain.usecase.ValidateUploadUseCase
import com.drdisagree.diskgram.testing.unused
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import com.drdisagree.diskgram.domain.model.TransferState
import com.drdisagree.diskgram.domain.model.TransferType
import com.drdisagree.diskgram.domain.model.TransferSection
import com.drdisagree.diskgram.data.local.entity.TransferEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupScanTest {

    private val harness = SyncHarness()
    private val database = harness.database
    private val root: File = Files.createTempDirectory("storage").toFile()
    private val media = File(root, "WhatsApp/Media").apply { mkdirs() }
    private var kicks = 0

    @After
    fun tearDown() {
        harness.close()
        root.deleteRecursively()
    }

    @Test fun laterBackupIsOnlyASuggestionForTheSameDrive() = runBlocking {
        val file = File(media, "a.jpg").apply { writeText("sample") }
        backups(exclude = null).startBackup(BackupTrigger.MANUAL)
        val saved = database.fileDao().byLocalPath(file.absolutePath, TEST_CHAT)!!
        database.fileDao().upsert(saved.copy(contentHash = Hashing.sha256(file)))
        markBackedUp(saved.id, file)
        val old = TransferEntity("old", TransferType.BACKUP, "gone", file.name, null, TEST_CHAT,
            null, null, sizeBytes = file.length(), state = TransferState.FAILED, createdAt = 1, updatedAt = 2)
        database.transferDao().upsert(old)
        val later = old.copy(id = "later", fileId = saved.id, state = TransferState.COMPLETED, completedAt = 3)
        database.transferDao().upsert(later)
        assertEquals(1, transfers().backupCandidates(TEST_CHAT).single().matches)
        database.transferDao().upsert(later.copy(chatId = TEST_CHAT + 1))
        assertTrue(transfers().backupCandidates(TEST_CHAT).isEmpty())
        assertEquals(TransferState.FAILED, database.transferDao().byId("old")!!.state)
    }

    @Test fun missingBackupsAreNotRequeuedAndRemainVisible() = runBlocking {
        val task = TransferEntity("old", TransferType.BACKUP, "gone", "old.jpg", null, TEST_CHAT,
            null, null, sizeBytes = 100, state = TransferState.FAILED, createdAt = 1, updatedAt = 2)
        database.transferDao().upsert(task)
        val repo = transfers()
        assertEquals(1, repo.missingBackupCount(TEST_CHAT).first())
        assertEquals(0, repo.missingBackupCount(TEST_CHAT + 1).first())
        assertEquals(true, repo.observeSection(TransferSection.FAILED, 5).first().single().missingBackupRecord)
        assertEquals(0, repo.backupCandidates(TEST_CHAT).size)
        repo.retry("old")
        assertEquals(TransferState.FAILED, database.transferDao().byId("old")!!.state)
    }

    @Test
    fun `a scan creates drive folders only for files it backs up`() = runBlocking {
        File(media, "Images").mkdirs()
        File(media, "Images/a.jpg").writeText("a")
        File(media, "Private").mkdirs()
        File(media, "Private/b.jpg").writeText("b")

        backups(exclude = File(media, "Private").absolutePath).startBackup(BackupTrigger.MANUAL)

        val names = database.folderDao().allFolders(TEST_CHAT).map { it.name }
        assertTrue(names.any { it.endsWith("Images") })
        assertTrue(names.none { "Private" in it })
    }

    @Test
    fun `queueing files that are already queued still wakes the queue`() = runBlocking {
        File(media, "a.jpg").writeText("a")
        backups(exclude = null).startBackup(BackupTrigger.MANUAL)
        val fileId = database.fileDao().byLocalPath(File(media, "a.jpg").absolutePath, TEST_CHAT)!!.id
        val before = kicks

        transfers().enqueueBackupBatch(listOf(fileId), "later")

        assertEquals(before + 1, kicks)
    }

    @Test
    fun `a backed up photo is dated by when it was taken, not when the file was written`() =
        runBlocking {
            val photo = File(media, "old.jpg").apply { writeText("a") }
            val taken = 1_683_000_000_000L

            backups(exclude = null, capturedAt = taken).startBackup(BackupTrigger.MANUAL)

            val entity = database.fileDao().byLocalPath(photo.absolutePath, TEST_CHAT)!!
            assertEquals(taken, entity.createdAt)
            assertEquals(photo.lastModified(), entity.modifiedAt)
        }

    @Test
    fun `a different file at a backed up path keeps the old backup and gets a numbered name`() =
        runBlocking {
            val path = File(media, "doc.pdf").apply { writeText("first") }
            backups(exclude = null).startBackup(BackupTrigger.MANUAL)
            val old = database.fileDao().byLocalPath(path.absolutePath, TEST_CHAT)!!
            markBackedUp(old.id, path)

            path.delete()
            path.writeText("a different document")
            backups(exclude = null).startBackup(BackupTrigger.MANUAL)

            val kept = database.fileDao().byId(old.id)!!
            assertEquals(10L, kept.messageId)
            assertEquals("doc.pdf", kept.name)
            assertNull(kept.localPath)
            val added = database.fileDao().byLocalPath(path.absolutePath, TEST_CHAT)!!
            assertNotEquals(old.id, added.id)
            assertEquals("doc (1).pdf", added.name)
            assertNull(added.messageId)
        }

    @Test
    fun `an unchanged backed up file is not uploaded again`() = runBlocking {
        val path = File(media, "doc.pdf").apply { writeText("first") }
        backups(exclude = null).startBackup(BackupTrigger.MANUAL)
        val old = database.fileDao().byLocalPath(path.absolutePath, TEST_CHAT)!!
        markBackedUp(old.id, path)

        assertEquals(
            AppResult.Success(null),
            backups(exclude = null).startBackup(BackupTrigger.MANUAL)
        )
        assertEquals(old.id, database.fileDao().byLocalPath(path.absolutePath, TEST_CHAT)!!.id)
    }

    private suspend fun markBackedUp(fileId: String, source: File) {
        database.backupDao().activeSession()?.let {
            database.backupDao().setSessionStatus(it.id, BackupSessionStatus.COMPLETED, 1)
        }
        database.fileDao().setRemoteMapping(
            id = fileId,
            chatId = TEST_CHAT,
            messageId = 10,
            remoteFileId = "r10",
            remoteUniqueId = "u10",
            state = BackupState.BACKED_UP,
            encrypted = false,
            iconFileId = null
        )
        database.backupDao().upsertRecord(
            BackupRecordEntity(
                id = "record",
                sourcePath = source.absolutePath,
                fileId = fileId,
                sizeBytes = source.length(),
                modifiedAt = source.lastModified(),
                contentHash = Hashing.sha256(source),
                backedUpAt = 1,
                chatId = TEST_CHAT
            )
        )
    }

    private fun transfers() = TransferRepositoryImpl(
        transferDao = database.transferDao(),
        fileDao = database.fileDao(),
        telegramClient = object : TelegramClient by unused() {
            override suspend fun getLimits() = TelegramLimits.REGULAR
        },
        transferScheduler = object : TransferScheduler {
            override fun kick(allowMetered: Boolean) {
                kicks++
            }

            override fun rekick(allowMetered: Boolean) = kick(allowMetered)
        },
        settingsRepository = harness.settings,
        validateUpload = ValidateUploadUseCase(),
        storageInspector = StorageInspector(paths),
        backupSessionTracker = CountingBackupSessionTracker(
            database.transferDao(),
            database.backupDao()
        )
    )

    private val paths = object : AppStoragePaths by unused() {
        override val fileOrigin = FileOrigin.UNKNOWN
        override val filesDir: File = root
        override val externalStorageRoot: File = root
    }

    private fun backups(exclude: String?, capturedAt: Long? = null) = BackupRepositoryImpl(
        backupDao = database.backupDao(),
        fileDao = database.fileDao(),
        transferDao = database.transferDao(),
        transferRepository = transfers(),
        backupSessionTracker = CountingBackupSessionTracker(
            database.transferDao(),
            database.backupDao()
        ),
        exclusionRepository = object : ExclusionRepository by unused() {
            override suspend fun getEnabled() = listOfNotNull(
                exclude?.let { Exclusion("x", ExclusionType.FOLDER_PATH, it, true, 1) }
            )
        },
        settingsRepository = harness.settings,
        decideBackupAction = DecideBackupActionUseCase(EvaluateExclusionsUseCase()),
        mediaMetadataExtractor = object : MediaMetadataExtractor {
            override fun extract(file: File, mimeType: String) =
                MediaInfo(null, null, null, capturedAt)
        },
        folderPathResolver = harness.folderPaths,
        fileRepository = object : FileRepository by unused() {
            override suspend fun reviveTrashedCopy(
                localPath: String,
                folderId: suspend () -> String?
            ) = null
        },
        channelRepository = object : ChannelRepository by unused() {
            override suspend fun activeBackupFolders(chatId: Long) = setOf(media.absolutePath)
        },
        storagePaths = paths,
        dispatchers = object : DispatcherProvider {
            override val main = Dispatchers.Unconfined
            override val io = Dispatchers.IO
            override val default = Dispatchers.Default
        }
    )
}
