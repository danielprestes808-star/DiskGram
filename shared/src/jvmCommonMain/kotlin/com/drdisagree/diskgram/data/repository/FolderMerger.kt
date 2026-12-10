package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.common.SafeLog
import com.drdisagree.diskgram.core.files.MergedFolders
import com.drdisagree.diskgram.data.local.dao.FileDao
import com.drdisagree.diskgram.data.local.dao.FolderDao
import com.drdisagree.diskgram.data.local.dao.FolderTombstoneDao
import com.drdisagree.diskgram.data.local.database.DiskGramDatabase
import com.drdisagree.diskgram.data.local.database.inImmediateTransaction
import com.drdisagree.diskgram.data.local.entity.FolderEntity
import com.drdisagree.diskgram.data.local.entity.FolderTombstoneEntity

class FolderMerger(
    private val folderDao: FolderDao,
    private val fileDao: FileDao,
    private val tombstoneDao: FolderTombstoneDao,
    private val database: DiskGramDatabase,
    private val mergedFolders: MergedFolders
) {

    suspend fun mergeDuplicates(chatId: Long): Int {
        val merged = database.inImmediateTransaction { mergeAll(chatId) }
        if (merged > 0) SafeLog.d(TAG, "Merged $merged duplicate folders")
        return merged
    }

    private suspend fun mergeAll(chatId: Long): Int {
        var merged = 0
        repeat(MAX_PASSES) {
            val groups = folderDao.allFolders(chatId)
                .filter { it.trashedAt == null }
                .groupBy { it.parentId to it.name.lowercase() }
                .values
                .filter { it.size > 1 }
            if (groups.isEmpty()) return merged
            val now = System.currentTimeMillis()
            val before = merged
            for (group in groups) {
                val ordered = group.sortedWith(compareBy<FolderEntity>({ it.createdAt }, { it.id }))
                val survivor = ordered.first()
                val topicIds = ordered.mapNotNull { it.topicId }.distinct()
                if (topicIds.size > 1) continue
                if (survivor.topicId == null && topicIds.isNotEmpty()) {
                    folderDao.setTopicId(survivor.id, topicIds.single())
                }
                ordered.drop(1).forEach { loser ->
                    fileDao.moveAllBetweenFolders(loser.id, survivor.id)
                    fileDao.retargetTrashedBetweenFolders(loser.id, survivor.id)
                    folderDao.reparentChildren(loser.id, survivor.id, now)
                    folderDao.retargetTrashedChildren(loser.id, survivor.id, now)
                    tombstoneDao.upsert(listOf(FolderTombstoneEntity(loser.id, chatId, now)))
                    folderDao.delete(loser.id)
                    mergedFolders.record(loser.id, survivor.id)
                    merged++
                }
            }
            if (merged == before) return merged
            folderDao.markPendingPublish()
        }
        return merged
    }

    private companion object {
        const val TAG = "FolderMerger"
        const val MAX_PASSES = 64
    }
}
