package com.drdisagree.diskgram.data.repository

import androidx.paging.PagingSource
import com.drdisagree.diskgram.data.local.FileQueryBuilder
import com.drdisagree.diskgram.data.local.entity.FileEntity
import com.drdisagree.diskgram.domain.model.BackupState
import com.drdisagree.diskgram.domain.model.FileCategory
import com.drdisagree.diskgram.domain.model.FileOrigin
import com.drdisagree.diskgram.domain.model.FileQuerySpec
import com.drdisagree.diskgram.domain.model.FileSortField
import com.drdisagree.diskgram.domain.model.SortDirection
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryQueryTest {

    private val harness = SyncHarness()
    private val files = harness.database.fileDao()

    @After
    fun tearDown() = harness.close()

    @Test
    fun `newest first puts one header before each day`() = runBlocking {
        files.upsert(photo("a", at(2026, 3, 1, 9)))
        files.upsert(photo("b", at(2026, 3, 1, 18)))
        files.upsert(photo("c", at(2026, 3, 2, 12)))
        files.upsert(photo("d", at(2026, 2, 27, 8)))

        assertEquals(
            listOf("2026-03-02", "c", "2026-03-01", "b", "a", "2026-02-27", "d"),
            rows(SortDirection.DESCENDING)
        )
    }

    @Test
    fun `oldest first still puts each header before its day`() = runBlocking {
        files.upsert(photo("a", at(2026, 3, 1, 9)))
        files.upsert(photo("b", at(2026, 3, 1, 18)))
        files.upsert(photo("c", at(2026, 3, 2, 12)))

        assertEquals(
            listOf("2026-03-01", "a", "b", "2026-03-02", "c"),
            rows(SortDirection.ASCENDING)
        )
    }

    @Test
    fun `days and their photo counts follow the display order`() = runBlocking {
        files.upsert(photo("a", at(2026, 3, 1, 9)))
        files.upsert(photo("b", at(2026, 3, 1, 18)))
        files.upsert(photo("c", at(2026, 3, 2, 12)))

        val query = FileQueryBuilder.buildGalleryDays(spec(SortDirection.DESCENDING))
        val days = files.observeGalleryDays(query).first()

        assertEquals(listOf("2026-03-02" to 1, "2026-03-01" to 2), days.map { it.day to it.count })
    }

    @Test
    fun `file origin is applied to paging and gallery queries`() = runBlocking {
        files.upsert(photo("computer", at(2026, 3, 1, 9)).copy(origin = FileOrigin.COMPUTER))
        files.upsert(photo("phone", at(2026, 3, 1, 10)).copy(origin = FileOrigin.PHONE))

        val spec = FileQuerySpec(
            categories = listOf(FileCategory.IMAGE),
            chatId = TEST_CHAT,
            origin = FileOrigin.PHONE
        )
        val result = files.pagingSource(FileQueryBuilder.build(spec)).load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 10, placeholdersEnabled = true)
        ) as PagingSource.LoadResult.Page

        assertEquals(listOf("phone"), result.data.map { it.id })
        assertEquals(listOf("phone"), files.idList(FileQueryBuilder.buildIds(spec)))
    }

    @Test
    fun `media origins filter timeline counts selections and audio albums`() = runBlocking {
        val taken = at(2026, 3, 1, 9)
        files.upsert(photo("phone", taken).copy(origin = FileOrigin.PHONE))
        files.upsert(photo("computer", taken).copy(origin = FileOrigin.COMPUTER))
        files.upsert(photo("channel-audio", taken).copy(origin = FileOrigin.SYNC_CHANNEL,
            category = FileCategory.AUDIO, mimeType = "audio/mpeg", name = "song.mp3"))
        files.upsert(photo("unknown", taken))
        files.upsert(photo("other-drive", taken + 1000).copy(chatId = TEST_CHAT + 1,
            origin = FileOrigin.PHONE))
        files.upsert(photo("hidden", taken).copy(origin = FileOrigin.PHONE, isHidden = true))
        files.upsert(photo("trashed", taken).copy(origin = FileOrigin.PHONE, trashedAt = taken))
        val media = listOf(FileCategory.IMAGE, FileCategory.VIDEO, FileCategory.AUDIO)
        files.upsert(photo("archived", taken).copy(isArchived = true, backupState = BackupState.BACKED_UP))
        files.upsert(photo("phone", taken).copy(origin = FileOrigin.PHONE, backupState = BackupState.BACKED_UP))
        assertEquals(listOf("phone"), files.galleryIndex(TEST_CHAT, recent = true).first().map { it.id })
        assertEquals(setOf("phone", "computer", "unknown", "channel-audio"),
            files.galleryIndex(TEST_CHAT).first().map { it.id }.toSet())
        for ((origin, expected) in listOf(null to setOf("phone", "computer", "unknown"),
            FileOrigin.PHONE to setOf("phone"), FileOrigin.COMPUTER to setOf("computer"),
            FileOrigin.SYNC_CHANNEL to setOf("channel-audio"))) {
            val spec = spec(SortDirection.DESCENDING).copy(categories = media, origin = origin, personalMedia = origin != FileOrigin.SYNC_CHANNEL)
            val page = files.galleryPagingSource(FileQueryBuilder.buildGallery(spec)).load(
                PagingSource.LoadParams.Refresh(key = null, loadSize = 50, placeholdersEnabled = true)
            ) as PagingSource.LoadResult.Page
            assertEquals(expected, page.data.mapNotNull { it.file?.id }.toSet())
            assertEquals(expected, files.idList(FileQueryBuilder.buildIds(spec)).toSet())
            assertEquals(expected.size, files.observeGalleryDays(FileQueryBuilder.buildGalleryDays(spec))
                .first().sumOf { it.count })
            if (expected.isEmpty()) {
                assertEquals(0, files.observeAlbumsScoped(false, false, TEST_CHAT, origin?.name).first().size)
                continue
            }
            val album = files.observeAlbumsScoped(false, false, TEST_CHAT, origin?.name).first().single()
            assertEquals(expected.size, album.itemCount)
            org.junit.Assert.assertTrue(album.coverFileId in expected)
        }
    }

    private fun spec(direction: SortDirection) = FileQuerySpec(
        categories = listOf(FileCategory.IMAGE),
        sortField = FileSortField.DATE_TAKEN,
        sortDirection = direction,
        chatId = TEST_CHAT
    )

    private suspend fun rows(direction: SortDirection): List<String> {
        val spec = FileQuerySpec(
            categories = listOf(FileCategory.IMAGE),
            sortField = FileSortField.DATE_TAKEN,
            sortDirection = direction,
            chatId = TEST_CHAT
        )
        val result = files.galleryPagingSource(FileQueryBuilder.buildGallery(spec))
            .load(PagingSource.LoadParams.Refresh(key = null, loadSize = 50, placeholdersEnabled = true))
        val page = result as PagingSource.LoadResult.Page
        assertEquals(0, page.itemsAfter)
        return page.data.map { row -> row.file?.id ?: row.day }
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int): Long =
        LocalDateTime.of(year, month, day, hour, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun photo(id: String, takenAt: Long) = FileEntity(
        id = id,
        folderId = null,
        name = "$id.jpg",
        sizeBytes = 10,
        mimeType = "image/jpeg",
        category = FileCategory.IMAGE,
        localPath = null,
        contentHash = null,
        chatId = TEST_CHAT,
        messageId = null,
        remoteFileId = null,
        remoteUniqueId = null,
        backupState = BackupState.NONE,
        createdAt = takenAt,
        modifiedAt = takenAt,
        addedAt = takenAt
    )
    @Test fun installationTagsAreStableAndScopedToDrive() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val a = mediaFileId(dir, 1)
            val b = mediaFileId(dir, 1)
            org.junit.Assert.assertNotEquals(a, b)
            assertEquals(8, java.util.UUID.fromString(a).version())
            assertEquals(a.takeLast(8), b.takeLast(8))
            org.junit.Assert.assertNotEquals(a.takeLast(8), mediaFileId(dir, 2).takeLast(8))
        } finally { dir.deleteRecursively() }
    }
}
