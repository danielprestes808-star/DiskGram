package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.files.FileNameUtils
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.data.local.dao.FolderDao
import com.drdisagree.diskgram.data.local.entity.FolderEntity
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TopicImporter(
    private val telegramClient: TelegramClient,
    private val folderDao: FolderDao
) {
    private val mutex = Mutex()

    suspend fun synchronize(chatId: Long, backupPaths: Set<String>) = mutex.withLock {
        val folders = folderDao.allFolders(chatId).toMutableList()
        val remote = telegramClient.listTopics(chatId, enableForum = backupPaths.isNotEmpty()).sortedBy { it.topicId }
        for (topic in remote) {
            bind(chatId, topic.topicId, FileNameUtils.sanitize(topic.name), folders)
        }
        val existingNames = remote.mapTo(mutableSetOf()) { FileNameUtils.sanitize(it.name).lowercase() }
        for (name in backupPaths.mapNotNull(::backupTopicName)) {
            if (!existingNames.add(name.lowercase())) continue
            val id = telegramClient.createTopic(chatId, name) ?: continue
            bind(chatId, id, name, folders)
        }
    }

    suspend fun channelTopic(chatId: Long, title: String, linked: Long?, reserved: Set<Long>): Long = mutex.withLock {
        val topics = telegramClient.listTopics(chatId, enableForum = true)
        val name = title.take(128)
        val topic = topics.firstOrNull { it.topicId == linked }
            ?: topics.firstOrNull { it.name == name && it.topicId !in reserved }
        val id = topic?.topicId ?: requireNotNull(telegramClient.createTopic(chatId, name)) {
            "Escolha um supergrupo com tópicos para guardar os backups."
        }
        val folders = folderDao.allFolders(chatId).toMutableList()
        if (topic != null && topic.name != name) {
            telegramClient.renameTopic(chatId, id, name)
            folders.firstOrNull { it.topicId == id }?.let { current ->
                val newName = FileNameUtils.uniqueName(FileNameUtils.sanitize(name)) { candidate ->
                    folders.any { it.id != current.id && it.parentId == current.parentId && it.trashedAt == null && it.name.equals(candidate, true) }
                }
                val now = System.currentTimeMillis()
                folderDao.update(current.copy(name = newName, pendingPublish = true, modifiedAt = now, changedAt = now))
            }
        }
        bind(chatId, id, FileNameUtils.sanitize(name), folders)
        id
    }

    private suspend fun bind(chatId: Long, topicId: Long, name: String, folders: MutableList<FolderEntity>) {
        if (folders.any { it.topicId == topicId || it.hasAlias("dgTopics",topicId.toString()) }) return
        // A merge can commit while Telegram is listing topics.
        if (folderDao.aliasCandidates(chatId).any { it.hasAlias("dgTopics",topicId.toString()) }) return
        val now = System.currentTimeMillis()
        val roots = folders.filter { it.parentId == null && it.trashedAt == null }
        val match = roots.firstOrNull { it.topicId == null && it.name.equals(name, ignoreCase = true) }
        if (match != null) {
            val linked = match.copy(topicId = topicId, pendingPublish = true, changedAt = now)
            folderDao.update(linked)
            folders[folders.indexOf(match)] = linked
        } else {
            val folder = FolderEntity(
                id = UUID.nameUUIDFromBytes("telegram-topic:$chatId:$topicId".toByteArray()).toString(),
                chatId = chatId,
                topicId = topicId,
                parentId = null,
                name = FileNameUtils.uniqueName(name) { candidate -> roots.any { it.name.equals(candidate, true) } },
                pendingPublish = true,
                createdAt = now,
                modifiedAt = now,
                changedAt = now
            )
            folderDao.upsert(folder)
            folders.add(folder)
        }
    }
}

internal fun backupTopicName(path: String): String? {
    val leaf = path.replace('\\', '/').trimEnd('/').substringAfterLast('/')
    if (leaf.isBlank() || leaf.endsWith(':')) return null
    return FileNameUtils.sanitize(leaf).take(128)
}
