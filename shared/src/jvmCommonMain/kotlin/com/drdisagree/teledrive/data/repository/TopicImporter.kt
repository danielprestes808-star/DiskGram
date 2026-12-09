package com.drdisagree.teledrive.data.repository

import com.drdisagree.teledrive.core.common.SafeLog
import com.drdisagree.teledrive.core.telegram.TelegramClient
import com.drdisagree.teledrive.core.telegram.TopicInfo
import com.drdisagree.teledrive.data.local.dao.FolderDao
import com.drdisagree.teledrive.data.local.entity.FolderEntity
import com.drdisagree.teledrive.domain.repository.SettingsRepository
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first

class TopicImporter(
    private val telegramClient: TelegramClient,
    private val folderDao: FolderDao,
    private val settingsRepository: SettingsRepository
) {
    private val mutex = Mutex()

    suspend fun importTopicsForChat(chatId: Long): Int {
        return mutex.withLock {
            val existingTopics = listExistingTopicFolders(chatId)
            val remoteTopics = telegramClient.listTopics(chatId)
            val now = System.currentTimeMillis()
            var imported = 0

            for (topic in remoteTopics) {
                if (topic.topicId in existingTopics.values) continue

                val name = sanitizeFolderName(topic.name)
                val folderId = UUID.randomUUID().toString()
                val folder = FolderEntity(
                    id = folderId,
                    chatId = chatId,
                    topicId = topic.topicId,
                    parentId = null,
                    name = name,
                    isHidden = false,
                    isArchived = false,
                    isFavorite = false,
                    isAvailableOffline = false,
                    trashedAt = null,
                    preTrashParentId = null,
                    pendingPublish = false,
                    createdAt = now,
                    modifiedAt = now,
                    changedAt = now
                )
                folderDao.upsert(folder)
                existingTopics[folderId] = topic.topicId
                imported++
                SafeLog.d(TAG, "Imported topic '$name' as folder $folderId")
            }

            if (imported > 0) {
                folderDao.markPendingPublish()
                SafeLog.d(TAG, "Imported $imported topics as folders for chat $chatId")
            }

            imported
        }
    }

    suspend fun mergeGalleryFoldersWithTopics(chatId: Long): Int {
        return mutex.withLock {
            val prefs = settingsRepository.preferences.first()
            val galleryFolders: Set<String> = prefs.backupFolders
            val topics: List<TopicInfo> = telegramClient.listTopics(chatId)
            val topicNames = topics.associate { it.topicId to sanitizeFolderName(it.name) }
                .withEntriesReverse()
            var merged = 0

            for (galleryPath in galleryFolders) {
                val parts = galleryPath.split(java.io.File.separatorChar)
                val folderName = parts.lastOrNull()?.let { sanitizeFolderName(it) }
                    ?: continue
                val existingTopicId = topicNames[folderName.lowercase()]
                if (existingTopicId == null) continue
                val existingFolder = folderDao.allFolders(chatId)
                    .firstOrNull { it.name.equals(folderName, ignoreCase = true) }
                if (existingFolder == null) continue

                val currentTopicId = existingFolder.topicId
                if (currentTopicId != existingTopicId) {
                    folderDao.setTopicId(existingFolder.id, existingTopicId)
                    merged++
                    SafeLog.d(TAG, "Merged gallery folder '$folderName' with topic $existingTopicId")
                }
            }

            if (merged > 0) folderDao.markPendingPublish()
            merged
        }
    }

    suspend fun hideEmptyFolders(chatId: Long): Int {
        val folders = folderDao.allFolders(chatId)
            .filter { it.trashedAt == null }
        var hidden = 0

        for (folder in folders) {
            val fileCount = folderDao.fileCount(folder.id)
            val childCount = folderDao.childCount(folder.id)
            if (fileCount == 0 && childCount == 0) {
                folderDao.setHidden(folder.id, true, System.currentTimeMillis())
                hidden++
                SafeLog.d(TAG, "Hid empty folder '${folder.name}'")
            }
        }

        return hidden
    }

    private suspend fun listExistingTopicFolders(chatId: Long): MutableMap<String, Long> {
        return folderDao.allFolders(chatId)
            .filter { it.topicId != null }
            .associate { it.id to it.topicId!! }
            .toMutableMap()
    }

    private fun sanitizeFolderName(name: String): String {
        return name.trim()
            .replace(Regex("[\\\\\\\\/:*?\"<>|]"), "_")
            .take(255)
    }

    private companion object {
        const val TAG = "TopicImporter"
    }
}

private fun <K, V> Map<K, V>.withEntriesReverse(): Map<V, K> =
    map { (k, v) -> v to k }.toMap()