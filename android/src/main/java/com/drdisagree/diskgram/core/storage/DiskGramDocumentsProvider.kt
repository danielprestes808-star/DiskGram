package com.drdisagree.diskgram.core.storage

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import com.drdisagree.diskgram.R
import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.domain.model.DriveFile
import com.drdisagree.diskgram.domain.model.DriveFolder
import com.drdisagree.diskgram.domain.model.FileQuerySpec
import com.drdisagree.diskgram.domain.repository.ChannelRepository
import com.drdisagree.diskgram.domain.repository.FileRepository
import com.drdisagree.diskgram.domain.repository.TrashRepository
import com.drdisagree.diskgram.domain.repository.TransferRepository
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class DiskGramDocumentsProvider : DocumentsProvider(), KoinComponent {

    private val appLock: com.drdisagree.diskgram.core.security.AppLockManager by inject()
    private val settings: com.drdisagree.diskgram.domain.repository.SettingsRepository by inject()
    private val channelRepository: ChannelRepository by inject()
    private val fileRepository: FileRepository by inject()
    private val transferRepository: TransferRepository by inject()
    private val trashRepository: TrashRepository by inject()
    private val transferScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val channels = runBlocking(Dispatchers.IO) {
            channelRepository.observeChannels().first()
        }
        val active = channels.firstOrNull { it.isActive }
        return MatrixCursor(projection ?: ROOT_PROJECTION).apply {
            addValues(
                DocumentsContract.Root.COLUMN_ROOT_ID to ROOT_ID,
                DocumentsContract.Root.COLUMN_DOCUMENT_ID to ROOT_DOCUMENT_ID,
                DocumentsContract.Root.COLUMN_TITLE to
                        (context?.getString(R.string.app_name) ?: ROOT_TITLE),
                DocumentsContract.Root.COLUMN_SUMMARY to (
                        active?.displayName
                            ?: context?.getString(R.string.documents_connect_prompt)
                            ?: CONNECT_PROMPT
                        ),
                DocumentsContract.Root.COLUMN_FLAGS to (DocumentsContract.Root.FLAG_SUPPORTS_CREATE or
                    DocumentsContract.Root.FLAG_SUPPORTS_SEARCH or DocumentsContract.Root.FLAG_SUPPORTS_RECENTS),
                DocumentsContract.Root.COLUMN_ICON to R.mipmap.ic_launcher,
                DocumentsContract.Root.COLUMN_MIME_TYPES to "*/*"
            )
        }
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val cursor = MatrixCursor(projection ?: DOCUMENT_PROJECTION)
        val folderId = folderId(documentId)
        val fileId = fileId(documentId)
        when {
            documentId == ROOT_DOCUMENT_ID -> cursor.addDirectory(
                ROOT_DOCUMENT_ID,
                context?.getString(R.string.app_name) ?: ROOT_TITLE,
                System.currentTimeMillis()
            )

            folderId != null -> {
                val folder = runBlocking(Dispatchers.IO) {
                    fileRepository.getFolder(folderId)
                } ?: throw FileNotFoundException("DiskGram folder no longer exists")
                cursor.addDirectory(folder)
            }

            fileId != null -> {
                val file = runBlocking(Dispatchers.IO) {
                    fileRepository.getFile(fileId)
                } ?: throw FileNotFoundException("DiskGram file no longer exists")
                cursor.addFile(file)
            }

            else -> throw FileNotFoundException("Unknown DiskGram document")
        }
        return cursor
    }

    override fun queryRecentDocuments(rootId: String, projection: Array<out String>?): Cursor =
        matching(rootId, projection, null)

    override fun querySearchDocuments(rootId: String, query: String, projection: Array<out String>?): Cursor =
        matching(rootId, projection, query)

    private fun matching(rootId: String, projection: Array<out String>?, query: String?): Cursor {
        val result = MatrixCursor(projection ?: DOCUMENT_PROJECTION)
        if (rootId != ROOT_ID || appLock.locked.value) return result
        if (query == null && runBlocking(Dispatchers.IO) { settings.preferences.first().appLockEnabled }) return result
        val items = runBlocking(Dispatchers.IO) {
            fileRepository.observeFiles(FileQuerySpec(nameQuery = query)).first()
        }
        items.asSequence().filter { !it.isHidden && !it.isArchived && !it.isTrashed }
            .sortedByDescending { it.modifiedAt }.take(if (query == null) 32 else 100)
            .forEach { result.addFile(it) }
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val parentFolderId = when {
            parentDocumentId == ROOT_DOCUMENT_ID -> null
            folderId(parentDocumentId) != null -> folderId(parentDocumentId)
            else -> throw FileNotFoundException("Unknown DiskGram folder")
        }
        val (folders, files) = runBlocking(Dispatchers.IO) {
            val folders = fileRepository.observeFolders(
                parentId = parentFolderId,
                showHidden = false,
                showArchived = false
            ).first()
            val files = fileRepository.observeFiles(
                FileQuerySpec(folderId = parentFolderId, filterByFolder = true)
            ).first()
            folders to files
        }
        return MatrixCursor(projection ?: DOCUMENT_PROJECTION).apply {
            folders.forEach { addDirectory(it) }
            files.forEach { addFile(it) }
            context?.contentResolver?.let { resolver ->
                setNotificationUri(
                    resolver,
                    DocumentsContract.buildChildDocumentsUri(AUTHORITY, parentDocumentId)
                )
            }
        }
    }

    override fun getDocumentType(documentId: String): String {
        if (documentId == ROOT_DOCUMENT_ID) return DocumentsContract.Document.MIME_TYPE_DIR
        folderId(documentId)?.let { id ->
            return runBlocking(Dispatchers.IO) {
                fileRepository.getFolder(id)
            }?.let { DocumentsContract.Document.MIME_TYPE_DIR }
                ?: throw FileNotFoundException("DiskGram folder no longer exists")
        }
        val fileId = fileId(documentId) ?: throw FileNotFoundException("Unknown DiskGram document")
        return runBlocking(Dispatchers.IO) {
            fileRepository.getFile(fileId)?.mimeType
        } ?: throw FileNotFoundException("DiskGram file no longer exists")
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val id = fileId(documentId) ?: throw FileNotFoundException("Not a DiskGram file")
        val file = runBlocking(Dispatchers.IO) {
            fileRepository.getFile(id)
        } ?: throw FileNotFoundException("DiskGram file no longer exists")
        file.localPath?.let(::File)?.takeIf(File::isFile)?.let { localFile ->
            val accessMode = if (mode.contains("w")) {
                ParcelFileDescriptor.MODE_READ_WRITE
            } else {
                ParcelFileDescriptor.MODE_READ_ONLY
            }
            return ParcelFileDescriptor.open(localFile, accessMode)
        }
        if (!file.hasRemoteCopy) throw FileNotFoundException("No copy of this file is available")

        val (readPipe, writePipe) = ParcelFileDescriptor.createReliablePipe()
        val job = transferScope.launch {
            try {
                val download = transferRepository.enqueueDownload(file.id)
                if (download is AppResult.Failure) {
                    throw IOException("DiskGram could not queue this download: ${download.error}")
                }
                val downloaded = withTimeout(DOWNLOAD_WAIT_TIMEOUT_MS) {
                    fileRepository.observeFile(file.id).first { current ->
                        current?.localPath?.let { File(it).isFile } == true
                    }
                } ?: throw FileNotFoundException("DiskGram download produced no local file")
                val localPath = downloaded.localPath
                    ?: throw FileNotFoundException("DiskGram download produced no local file")
                File(localPath).inputStream().use { input ->
                    ParcelFileDescriptor.AutoCloseOutputStream(writePipe).use { output ->
                        input.copyTo(output)
                    }
                }
            } catch (cancelled: CancellationException) {
                runCatching { writePipe.closeWithError("DiskGram document read was cancelled") }
                throw cancelled
            } catch (failure: Exception) {
                runCatching {
                    writePipe.closeWithError(failure.message ?: "Could not read DiskGram file")
                }
            }
        }
        signal?.setOnCancelListener { job.cancel() }
        return readPipe
    }

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String
    ): String {
        val parentId = when {
            parentDocumentId == ROOT_DOCUMENT_ID -> null
            folderId(parentDocumentId) != null -> folderId(parentDocumentId)
            else -> throw FileNotFoundException("Unknown DiskGram folder")
        }
        val tempFile = File(context?.cacheDir, displayName)
        tempFile.writeBytes(ByteArray(0))
        val result = runBlocking(Dispatchers.IO) {
            fileRepository.importLocalFile(tempFile.absolutePath, parentId, displayName)
        }
        tempFile.delete()
        return result.getOrNull()?.id
            ?: throw FileNotFoundException("Could not create document: $result")
    }

    override fun deleteDocument(documentId: String) {
        val id = fileId(documentId) ?: throw FileNotFoundException("Not a DiskGram file")
        runBlocking(Dispatchers.IO) {
            trashRepository.deleteFilesPermanently(listOf(id))
        }
    }

    override fun renameDocument(documentId: String, newName: String): String {
        val id = fileId(documentId) ?: throw FileNotFoundException("Not a DiskGram file")
        val result = runBlocking(Dispatchers.IO) {
            fileRepository.renameFile(id, newName)
        }
        if (result is AppResult.Failure) {
            throw FileNotFoundException("Could not rename document: $result")
        }
        return documentId
    }

    fun renameFolder(documentId: String, newName: String): String? {
        val id = folderId(documentId) ?: throw FileNotFoundException("Not a DiskGram folder")
        val result = runBlocking(Dispatchers.IO) {
            fileRepository.renameFolder(id, newName)
        }
        return if (result is AppResult.Success) folderDocumentId(id) else null
    }

    private fun MatrixCursor.addDirectory(folder: DriveFolder) {
        addDirectory(folderDocumentId(folder.id), folder.name, folder.modifiedAt)
    }

    private fun MatrixCursor.addDirectory(id: String, name: String, modifiedAt: Long) {
        addValues(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID to id,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME to name,
            DocumentsContract.Document.COLUMN_MIME_TYPE to DocumentsContract.Document.MIME_TYPE_DIR,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED to modifiedAt,
            DocumentsContract.Document.COLUMN_FLAGS to 0
        )
    }

    private fun MatrixCursor.addFile(file: DriveFile) {
        addValues(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID to fileDocumentId(file.id),
            DocumentsContract.Document.COLUMN_DISPLAY_NAME to file.name,
            DocumentsContract.Document.COLUMN_MIME_TYPE to
                    file.mimeType.ifBlank { "application/octet-stream" },
            DocumentsContract.Document.COLUMN_SIZE to file.sizeBytes,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED to file.modifiedAt,
            DocumentsContract.Document.COLUMN_FLAGS to 0
        )
    }

    private fun MatrixCursor.addValues(vararg values: Pair<String, Any?>) {
        val row = newRow()
        values.forEach { (column, value) ->
            if (getColumnIndex(column) >= 0) row.add(column, value)
        }
    }

    private fun fileDocumentId(id: String) = "$FILE_PREFIX$id"

    private fun folderDocumentId(id: String) = "$FOLDER_PREFIX$id"

    private fun fileId(documentId: String): String? =
        documentId.takeIf { it.startsWith(FILE_PREFIX) }?.removePrefix(FILE_PREFIX)
            ?.takeIf(String::isNotBlank)

    private fun folderId(documentId: String): String? =
        documentId.takeIf { it.startsWith(FOLDER_PREFIX) }?.removePrefix(FOLDER_PREFIX)
            ?.takeIf(String::isNotBlank)

    private companion object {
        const val AUTHORITY = "com.drdisagree.diskgram.documents"
        const val ROOT_ID = "diskgram"
        const val ROOT_DOCUMENT_ID = "diskgram-root"
        const val ROOT_TITLE = "DiskGram"
        const val CONNECT_PROMPT = "Open DiskGram to connect a drive"
        const val FILE_PREFIX = "file:"
        const val FOLDER_PREFIX = "folder:"
        const val DOWNLOAD_WAIT_TIMEOUT_MS = 30L * 60L * 1000L

        val ROOT_PROJECTION = arrayOf(
            DocumentsContract.Root.COLUMN_ROOT_ID,
            DocumentsContract.Root.COLUMN_DOCUMENT_ID,
            DocumentsContract.Root.COLUMN_TITLE,
            DocumentsContract.Root.COLUMN_SUMMARY,
            DocumentsContract.Root.COLUMN_FLAGS,
            DocumentsContract.Root.COLUMN_ICON,
            DocumentsContract.Root.COLUMN_MIME_TYPES
        )

        val DOCUMENT_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS
        )
    }
}
