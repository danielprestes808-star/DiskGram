package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.core.telegram.TopicInfo
import com.drdisagree.diskgram.data.local.createLegacyDatabase
import com.drdisagree.diskgram.data.local.openMigrated
import java.io.File
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicImporterTest {
    @Test
    fun upgradingAnAlreadyLinkedFolderKeepsItsTopic() = runBlocking {
        val file = File.createTempFile("diskgram-linked-v19", ".db")
        try {
            createLegacyDatabase(file, 19, """INSERT INTO folders
                (id, chatId, topicId, name, isHidden, isArchived, isFavorite, isAvailableOffline,
                 pendingPublish, createdAt, modifiedAt, changedAt)
                VALUES ('photos', 7, 12, 'Fotos', 0, 0, 0, 0, 0, 1, 1, 1)""")
            val db = openMigrated(file)
            try {
                assertEquals("photos", db.folderDao().folderForTopic(7, 12))
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun mergesSelectedRootsAndCreatesMissingTopicsOnce() = runBlocking {
        SyncHarness().use { harness ->
            val dao = harness.database.folderDao()
            val original = harness.folderPaths.resolveOrCreate("Fotos", chatId = TEST_CHAT)
            val topics = mutableListOf(TopicInfo(11, "FOTOS"), TopicInfo(12, "Viagens"))
            val created = mutableListOf<String>()
            val telegram = object : TelegramClient by unused() {
                override suspend fun listTopics(chatId: Long, enableForum: Boolean): List<TopicInfo> {
                    assertTrue(enableForum)
                    return topics.toList()
                }
                override suspend fun createTopic(chatId: Long, name: String): Long {
                    created += name
                    topics += TopicInfo(13, name)
                    return 13
                }
            }
            val importer = TopicImporter(telegram, dao)
            val paths = setOf("/storage/emulated/0/Fotos", "D:\\Backup\\Projetos")
            repeat(2) { importer.synchronize(TEST_CHAT, paths) }
            assertEquals(listOf("Projetos"), created)
            assertEquals(original, dao.folderForTopic(TEST_CHAT, 11))
            val roots = dao.childrenOf(null, TEST_CHAT)
            assertEquals(setOf("Fotos", "Viagens", "Projetos"), roots.map { it.name }.toSet())
            assertTrue(roots.none { it.isHidden })
            val child = harness.folderPaths.resolveOrCreate("Projetos/2026", chatId = TEST_CHAT)!!
            assertEquals(13L, dao.nearestTopic(child))
        }
    }
}
