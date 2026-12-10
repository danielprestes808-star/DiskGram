package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.data.local.FileQueryBuilder
import com.drdisagree.diskgram.data.local.entity.FileEntity
import com.drdisagree.diskgram.data.local.entity.FolderEntity
import com.drdisagree.diskgram.domain.model.BackupState
import com.drdisagree.diskgram.domain.model.FileCategory
import com.drdisagree.diskgram.domain.model.FileOrigin
import com.drdisagree.diskgram.domain.model.FileQuerySpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class FileOriginQueryTest {

    private val harness = SyncHarness()
    private val database = harness.database

    @After
    fun tearDown() = harness.close()

    @Test
    fun `source filter separates files and hides empty folders recursively`() = runBlocking {
        val folders = database.folderDao()
        val files = database.fileDao()
        folders.upsert(folder("empty", "Empty"))
        folders.upsert(folder("computer", "Computer"))
        folders.upsert(folder("nested", "Nested", parentId = "computer"))
        folders.upsert(folder("phone", "Phone"))
        files.upsert(file("pc-file", "nested", FileOrigin.COMPUTER))
        files.upsert(file("phone-file", "phone", FileOrigin.PHONE))

        val allFolders = folders.observeChildrenWithCountsScoped(
            parentId = null,
            chatId = TEST_CHAT,
            showHidden = false,
            showArchived = false,
            origin = null
        ).first()
        val computerFolders = folders.observeChildrenWithCountsScoped(
            parentId = null,
            chatId = TEST_CHAT,
            showHidden = false,
            showArchived = false,
            origin = FileOrigin.COMPUTER.name
        ).first()

        assertEquals(listOf("computer", "phone"), allFolders.map { it.folder.id })
        assertEquals(listOf("computer"), computerFolders.map { it.folder.id })
        assertEquals(
            listOf("phone-file"),
            files.idList(
                FileQueryBuilder.buildIds(
                    FileQuerySpec(chatId = TEST_CHAT, origin = FileOrigin.PHONE)
                )
            )
        )
    }

    private fun folder(id: String, name: String, parentId: String? = null) = FolderEntity(
        id = id,
        chatId = TEST_CHAT,
        parentId = parentId,
        name = name,
        createdAt = 1,
        modifiedAt = 1,
        changedAt = 1
    )

    private fun file(id: String, folderId: String, origin: FileOrigin) = FileEntity(
        id = id,
        folderId = folderId,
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
        createdAt = 1,
        modifiedAt = 1,
        addedAt = 1,
        origin = origin
    )
}
