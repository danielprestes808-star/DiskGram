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

    @Test fun unselectedChannelsAreNotListed() = runBlocking {
        withCatalog { catalog ->
            catalog.add("scope", document(1, "photo.jpg", "image/jpeg"), "image/jpeg")
            assertTrue(catalog.list("scope", listOf(TEST_CHAT + 1), "", "", 0).isEmpty())
        }
    }
}
