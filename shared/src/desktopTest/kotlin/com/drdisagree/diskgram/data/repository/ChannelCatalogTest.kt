package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.telegram.RemoteDocument
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ChannelCatalogTest {
    private fun document(id: Long, name: String, mime: String, date: Int = id.toInt(), animation: Boolean = false) =
        RemoteDocument(TEST_CHAT, id, "remote-$id", "unique-$id", name, mime, 10, "", date,
            miniThumbnail = byteArrayOf(1), animation = animation)

    private suspend fun withCatalog(block: suspend (ChannelCatalog) -> Unit) {
        val directory = Files.createTempDirectory("catalog").toFile()
        try {
            block(ChannelCatalog(File(directory, "catalog.db")))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun continuityKeepsNewestPlaybackAndEditsIndependentAndRespectsHidden() = runBlocking {
        withCatalog { db ->
            val media = document(4, "clip.mp4", "video/mp4")
            db.add("a", media, media.mimeType)
            val point = HistoryPoint(TEST_CHAT, 4, 3000, 10, true, true, "Cinema", 20)
            assertTrue(db.restoreHistory("a", listOf(point)))
            assertFalse(db.restoreHistory("a", listOf(point)))
            assertTrue(db.restoreHistory("a", listOf(point.copy(position = 0, played = 30, edited = 12, favorite = false))))
            assertEquals(point.copy(played = 30, position = 0), db.history("a", listOf(TEST_CHAT)).single())
            assertTrue(db.history("b", listOf(TEST_CHAT)).isEmpty())
            assertTrue(db.history("a", listOf(99L)).isEmpty())
            val row = db.list("a", listOf(TEST_CHAT), "", "", 0).single()
            db.save(row.copy(hidden = true), false)
            assertTrue(db.history("a", listOf(TEST_CHAT)).isEmpty())
            assertFalse(db.restoreHistory("a", listOf(point.copy(played = 40))))
        }
    }

    @Test fun topicSelectionPreservesHistoryAndExcludesUnclassifiedMedia() = runBlocking {
        withCatalog { db ->
            val ids = listOf(TEST_CHAT)
            val doc = document(1, "a.jpg", "image/jpeg").copy(forumTopicId = 12)
            db.add("a", doc, doc.mimeType)
            db.add("a", doc.copy(messageId = 2, forumTopicId = 19), doc.mimeType)
            db.add("a", doc.copy(messageId = 3, forumTopicId = null), doc.mimeType)
            db.restoreHistory("a", listOf(HistoryPoint(TEST_CHAT, 1, 100, 10, true, false, "", 1)))
            db.filterTopics("a", TEST_CHAT, setOf(19))
            assertEquals(1, db.list("a", ids, "", "", 0).size)
            assertEquals(1, db.explorer("a", ids).size)
            assertEquals(1L, db.summary("a", TEST_CHAT).photos)
            assertEquals(0L, db.summary("different", TEST_CHAT).count)
            assertTrue(db.history("a", ids).isEmpty())
            db.filterTopics("a", TEST_CHAT, emptySet())
            db.add("a", doc, doc.mimeType)
            assertEquals(3, db.list("a", ids, "", "", 0).size)
            assertTrue(db.history("a", ids).single().favorite)
        }
    }

    @Test fun storesEveryKindFiltersAndPaginates() = runBlocking {
        withCatalog { catalog ->
            val scope = "scope"
            assertTrue(catalog.add(scope, document(5, "photo.jpg", "image/jpeg"), "image/jpeg"))
            assertTrue(catalog.add(scope, document(4, "clip.mp4", "video/mp4"), "video/mp4"))
            assertTrue(catalog.add(scope, document(3, "song.mp3", "audio/mpeg"), "audio/mpeg"))
            assertTrue(catalog.add(scope, document(2, "animation_2.mp4", "video/mp4", animation = true), "video/mp4", ChannelKind.GIF))
            assertTrue(catalog.add(scope, document(1, "report.pdf", "application/pdf"), "application/pdf"))
            assertFalse(catalog.add(scope, document(1, "report.pdf", "application/pdf"), "application/pdf"))
            assertTrue(catalog.add("other", document(9, "other.jpg", "image/jpeg"), "image/jpeg"))

            assertEquals(listOf(5L, 4L, 3L, 2L, 1L),
                catalog.list(scope, listOf(TEST_CHAT), "", "", 0).map { it.message })
            assertEquals(listOf(5L), catalog.list(scope, listOf(TEST_CHAT), ChannelKind.IMAGE, "", 0).map { it.message })
            assertEquals(listOf(2L), catalog.list(scope, listOf(TEST_CHAT), ChannelKind.GIF, "", 0).map { it.message })
            assertEquals(listOf(1L), catalog.list(scope, listOf(TEST_CHAT), ChannelKind.FILE, "", 0).map { it.message })
            assertEquals(listOf(3L), catalog.list(scope, listOf(TEST_CHAT), ChannelKind.AUDIO, "", 0).map { it.message })
            assertEquals(listOf(4L), catalog.list(scope, listOf(TEST_CHAT), ChannelKind.VIDEO, "", 0).map { it.message })
            assertEquals(listOf(3L), catalog.list(scope, listOf(TEST_CHAT), "", "SONG", 0).map { it.message })
            assertEquals(listOf(2L, 1L), catalog.list(scope, listOf(TEST_CHAT), "", "", 3).map { it.message })
            assertTrue(catalog.list(scope, emptyList(), "", "", 0).isEmpty())
            assertEquals(ChannelKind.GIF, catalog.list(scope, listOf(TEST_CHAT), ChannelKind.GIF, "", 0).single().kind)
        }
    }

    @Test fun filtersPrivacyAndPlaybackSurviveReindexing() = runBlocking {
        withCatalog { db ->
            val doc = document(1, "clip.mp4", "video/mp4").copy(
                caption = "Viagem ao Rio", height = 1080, duration = 720, sizeBytes = 500000000)
            db.add("a", doc, doc.mimeType)
            db.add("a", doc.copy(messageId = 2), doc.mimeType)
            db.add("b", doc, doc.mimeType)
            val ids = listOf(TEST_CHAT)
            val pair = db.list("a", ids, "", "rio", 0, MediaFilter(Shelf.DUPLICATES,
                minBytes = 100000000, minHeight = 1080, minDuration = 600))
            assertEquals(2, pair.size)
            assertTrue(db.list("b", ids, "", "", 0, MediaFilter(Shelf.DUPLICATES)).isEmpty())
            val first = pair.first()
            db.save(first.copy(favorite = true, later = true, album = "Praia"), false)
            db.save(first.copy(position = 9000, played = 120), true)
            db.save(first.copy(position = 4000, played = 110), true)
            assertFalse(db.add("a", doc.copy(messageId = first.message), doc.mimeType))
            for (shelf in listOf(Shelf.FAVORITES, Shelf.LATER, Shelf.HISTORY, Shelf.RESUME)) {
                assertEquals(9000L, db.list("a", ids, "", "", 0, MediaFilter(shelf, "Praia")).single().position)
            }
            db.albumVisibility("a", "Praia", true)
            assertEquals(1, db.list("a", ids, "", "", 0).size)
            db.albumVisibility("a", "Praia", false)
            assertEquals(2, db.list("a", ids, "", "", 0).size)
            db.save(first.copy(hidden = true), false)
            assertEquals(1, db.list("a", ids, "", "", 0).size)
            assertTrue(db.list("a", ids, "", "", 0, MediaFilter(Shelf.DUPLICATES)).isEmpty())
            assertEquals(first.message, db.list("a", ids, "", "", 0, MediaFilter(Shelf.HIDDEN)).single().message)
            assertEquals(null, db.cover("a", first.chat, first.message))
            db.remove("a", first.chat, listOf(first.message))
            assertTrue(db.list("a", ids, "", "", 0, MediaFilter(Shelf.HIDDEN)).isEmpty())
        }
    }

    @Test fun cursorDoesNotDuplicateItemsWhenNewMediaArrives() = runBlocking {
        withCatalog { db ->
            for (id in 1L..75) db.add("a", document(id, "p.jpg", "image/jpeg", 42), "image/jpeg")
            val ids = listOf(TEST_CHAT)
            val page = db.list("a", ids, "", "", 0).take(60)
            db.add("a", document(80, "new.jpg", "image/jpeg"), "image/jpeg")
            val tail = db.list("a", ids, "", "", 0, after = page.last())
            assertEquals((75L downTo 1L).toList(), (page + tail).map { it.message })
        }
    }

    @Test fun arrivalsPreserveFirstIndexTimeAndRespectVisibility() = runBlocking {
        withCatalog { db ->
            val ids = listOf(TEST_CHAT)
            val old = document(5, "old.mp4", "video/mp4", date = 1)
            val filter = MediaFilter(arrivals = true)
            suspend fun recent() = db.list("drive", ids, "", "", 0, filter)
            db.add("drive", old, old.mimeType)
            val first = recent().single()
            assertTrue(first.indexedAt > 1000L)
            assertEquals(1L, first.date)
            db.add("drive", old, old.mimeType)
            db.add("drive", document(6, "a.pdf", "application/pdf"), "application/pdf")
            assertEquals(first.indexedAt, recent().single().indexedAt)
            db.save(first.copy(hidden = true), false)
            assertTrue(recent().isEmpty())
        }
    }

    @Test fun unselectedChannelsAreNotListed() = runBlocking {
        withCatalog { catalog ->
            catalog.add("scope", document(1, "photo.jpg", "image/jpeg"), "image/jpeg")
            assertTrue(catalog.list("scope", listOf(TEST_CHAT + 1), "", "", 0).isEmpty())
        }
    }
}
