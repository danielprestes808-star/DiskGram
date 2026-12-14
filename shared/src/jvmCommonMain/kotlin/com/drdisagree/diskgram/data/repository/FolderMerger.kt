package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.files.FileNameUtils
import com.drdisagree.diskgram.data.remote.telegram.ExtraFields
import kotlinx.serialization.json.*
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

    data class Group(val chatId: Long, val parent: String?, val title: String, val names: Map<String,String>)

    private fun base(name: String) = name.replace(Regex("""\s+\([1-9]\d{0,2}\)$"""), "").trim().ifEmpty { name }

    private fun candidates(chatId: Long, parent: String?, rows: List<FolderEntity>): List<Group> =
        rows.groupBy { base(it.name).lowercase() }.values.mapNotNull { siblings ->
            if (siblings.size < 2 || siblings.any { it.isHidden || it.isArchived }) return@mapNotNull null
            val sorted = siblings.sortedWith(compareBy({ base(it.name) != it.name }, { it.createdAt }, { it.id }))
            Group(chatId,parent,base(sorted.first().name),sorted.associate { it.id to it.name })
        }.sortedBy { it.title.lowercase() }

    suspend fun preview(chatId: Long, parent: String?): List<Group> =
        candidates(chatId,parent,folderDao.childrenOf(parent,chatId))

    suspend fun mergeSelected(chatId: Long, parent: String?, selected: List<Group>): Int =
        execute(chatId,parent,selected)

    suspend fun mergeDuplicates(chatId: Long): Int = execute(chatId,null,null)

    private suspend fun execute(chatId: Long, parent: String?, selected: List<Group>?): Int {
        val redirects = mutableMapOf<String,String>()
        database.inImmediateTransaction {
            val affected = mutableSetOf<String>()
            if (selected != null) {
                val current = preview(chatId,parent)
                check(selected.isNotEmpty() && selected.distinct().size == selected.size && current.containsAll(selected)) {
                    "As pastas mudaram. Reabra a prévia."
                }
                for (group in selected) {
                    val rows = group.names.keys.map { requireNotNull(folderDao.byId(it)) }
                    mergeGroup(chatId,rows,group.title,redirects)
                    affected += rows.first().id
                }
            }
            // A parent merge can bring two same-name child folders together.
            repeat(64) {
                val duplicates = folderDao.allFolders(chatId).filter {
                    it.trashedAt == null && (selected == null || it.parentId in affected)
                }.groupBy { listOf(it.parentId,it.name.lowercase(),it.isHidden,it.isArchived) }
                    .values.filter { it.size > 1 }
                if (duplicates.isEmpty()) return@inImmediateTransaction
                for (group in duplicates) {
                    val rows = group.sortedWith(compareBy({ it.createdAt },{ it.id }))
                        .map { requireNotNull(folderDao.byId(it.id)) }
                    mergeGroup(chatId,rows,rows.first().name,redirects)
                    affected += rows.first().id
                }
            }
            error("Estrutura de pastas muito profunda.")
        }
        redirects.forEach { (from,to) -> mergedFolders.record(from,to) }
        return redirects.size
    }

    internal suspend fun applyRedirect(chatId: Long, from: String, to: String, deletedAt: Long) {
        val redirects = mutableMapOf<String,String>()
        database.inImmediateTransaction {
            val source = folderDao.byId(from) ?: return@inImmediateTransaction
            val target = folderDao.byId(to) ?: return@inImmediateTransaction
            if (source.chatId != chatId || target.chatId != chatId || source.changedAt > deletedAt ||
                source.id == target.id || source.parentId != target.parentId ||
                source.trashedAt != null || target.trashedAt != null ||
                source.isHidden != target.isHidden || source.isArchived != target.isArchived ||
                !target.hasAlias("dgFolders",from)) return@inImmediateTransaction
            mergeGroup(chatId,listOf(target,source),target.name,redirects)
        }
        redirects.forEach { (old,new) -> mergedFolders.record(old,new) }
    }

    private suspend fun mergeGroup(chatId: Long, rows: List<FolderEntity>, title: String,
        redirects: MutableMap<String,String>) {
        val survivor = rows.first()
        val now = maxOf(System.currentTimeMillis(),rows.maxOf { it.changedAt } + 1)
        val primary = rows.firstNotNullOfOrNull { it.topicId }
        val extra = ExtraFields.fromText(survivor.extra).toMutableMap()
        fun remember(key:String, values:List<String>) {
            val all = (rows.flatMap { it.aliases(key) } + values).distinct()
            if (all.isNotEmpty()) extra[key] = JsonArray(all.map { JsonPrimitive(it) })
        }
        remember("dgTopics",rows.mapNotNull { it.topicId?.takeUnless { id -> id == primary }?.toString() })
        remember("dgFolders",rows.drop(1).map { it.id })
        remember("dgNames",rows.map { it.name.lowercase() }.filterNot { it == title.lowercase() })
        folderDao.update(survivor.copy(name=title,topicId=primary,changedAt=now,modifiedAt=now,
            pendingPublish=true,extra=ExtraFields.toText(extra),isFavorite=rows.any { it.isFavorite },
            isAvailableOffline=rows.any { it.isAvailableOffline }))
        if (title != survivor.name) fileDao.markPendingPublishInFolders(listOf(survivor.id))
        val taken = fileDao.namesInFolder(survivor.id).mapTo(mutableSetOf()) { it.lowercase() }
        for (loser in rows.drop(1)) {
            for (file in fileDao.filesInFolder(loser.id,chatId)) {
                val name = FileNameUtils.uniqueName(file.name) { it.lowercase() in taken }
                if (name != file.name) fileDao.rename(file.id,name,now)
                taken += name.lowercase()
            }
            fileDao.markPendingPublishInFolders(listOf(loser.id))
            fileDao.moveAllBetweenFolders(loser.id,survivor.id)
            fileDao.retargetTrashedBetweenFolders(loser.id,survivor.id)
            folderDao.reparentChildren(loser.id,survivor.id,now)
            folderDao.retargetTrashedChildren(loser.id,survivor.id,now)
            tombstoneDao.upsert(listOf(FolderTombstoneEntity(loser.id,chatId,now)))
            folderDao.delete(loser.id)
            redirects[loser.id] = survivor.id
        }
    }
}

private fun FolderEntity.aliases(key:String): List<String> =
    (ExtraFields.fromText(extra)[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()

internal fun FolderEntity.hasAlias(key:String, value:String): Boolean = value in aliases(key)
