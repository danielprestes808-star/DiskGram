package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.transfer.FileParts
import com.drdisagree.diskgram.data.remote.telegram.RemoteFileManifest
import com.drdisagree.diskgram.data.remote.telegram.RemoteFolderEntry
import com.drdisagree.diskgram.data.remote.telegram.RemoteFolderState
import com.drdisagree.diskgram.domain.repository.SyncStats
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class RepeatSyncTest {

    private val harness = SyncHarness()
    private val telegram = harness.telegram

    @After
    fun tearDown() = harness.close()

    @Test
    fun duplicatesAndMemoriesAreScopedAndExcludeHiddenMedia() = runBlocking {
        val date = java.time.LocalDate.of(2020, 5, 17).atTime(12, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val image = manifest("first", "one.jpg").copy(mimeType = "image/jpeg", contentHash = "abc", createdAt = date)
        telegram.documents = listOf(document(25, harness.caption(image)),
            document(26, harness.caption(image.copy(fileId = "second", name = "two.jpg"))))
        stats(harness.newSync().fullResync())
        val dao = harness.database.fileDao()
        assertEquals(2, dao.duplicateFiles(TEST_CHAT).first().size)
        assertEquals(0, dao.duplicateFiles(TEST_CHAT + 1).first().size)
        assertEquals(2, dao.memories(TEST_CHAT, "05-17", date + 1).first().size)
        dao.setHidden(listOf("second"), true)
        assertEquals(0, dao.duplicateFiles(TEST_CHAT).first().size)
        assertEquals(1, dao.memories(TEST_CHAT, "05-17", date + 1).first().size)
    }

    @Test
    fun arrivalsUseRemoteTimeAndExcludePrivateFiles() = runBlocking {
        val image = manifest("photo", "old.jpg").copy(mimeType = "image/jpeg")
        telegram.documents = listOf(document(25, harness.caption(image)).copy(dateSeconds = 123))
        stats(harness.newSync().fullResync())
        val dao = harness.database.fileDao()
        val rows = dao.observeArrivals(TEST_CHAT, 20)
        assertEquals(123000L, rows.first().single().addedAt)
        assertEquals(1000L, rows.first().single().createdAt)
        assertEquals(0, dao.observeArrivals(TEST_CHAT + 1, 20).first().size)
        val ids = listOf("photo")
        dao.setHidden(ids, true)
        assertEquals(0, rows.first().size)
        dao.setHidden(ids, false)
        dao.setArchived(ids, true)
        assertEquals(0, rows.first().size)
        dao.setArchived(ids, false)
        dao.moveToTrash(ids, 456000L)
        assertEquals(0, rows.first().size)
    }

    @Test
    fun `syncing an unchanged channel again rewrites nothing`() = runBlocking {
        telegram.publishFolderState(
            RemoteFolderState(folders = listOf(RemoteFolderEntry(id = "trips", name = "Trips", createdAt = 1, modifiedAt = 1)))
        )
        val split = manifest("f3", "big.mkv", size = 9_000_000_000)
        telegram.documents = listOf(
            document(20, harness.caption(manifest("f1", "a.jpg"))),
            document(21, harness.caption(manifest("f2", "b.jpg", folderPath = "Trips", folderId = "trips"))),
            document(22, harness.caption(FileParts.asFirstPart(split, 2))),
            document(
                23,
                harness.caption(
                    split.copy(
                        version = RemoteFileManifest.PART_VERSION,
                        partCount = 2,
                        partIndex = 1,
                        partOffset = FileParts.offsetOf(1),
                        partSize = FileParts.sizeOf(1, split.sizeBytes)
                    )
                )
            ),
            document(24, "")
        )

        stats(harness.newSync().fullResync())
        telegram.documents = telegram.documents.map {
            it.copy(remoteFileId = "${it.remoteFileId}-next-session")
        }
        val second = stats(harness.newSync().fullResync())

        assertEquals(0, second.inserted)
        assertEquals(0, second.updated)
        val stored = harness.database.fileDao().byIds(listOf("f1", "f2"))
        assertEquals(2, stored.size)
        stored.forEach { entity ->
            assertEquals("remote-${entity.messageId}-next-session", entity.remoteFileId)
        }
    }

    private fun stats(result: AppResult<SyncStats>): SyncStats =
        (result as AppResult.Success).value
}
