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

    private val fileDao: com.drdisagree.diskgram.data.local.dao.FileDao by inject()
    private val folders: com.drdisagree.diskgram.data.local.dao.FolderDao by inject()
    private val ROOT_DOCUMENT_ID get() = "diskgram-root-" + drive()
    private val storage get() = File(requireNotNull(context).filesDir, "provider")
    private val writing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun missing(): Nothing = throw FileNotFoundException("Documento indisponível")
    private fun drive(): Long {
        val prefs = runBlocking(Dispatchers.IO) { settings.preferences.first() }
        if (!prefs.onboardingComplete || appLock.locked.value || (prefs.appLockEnabled && !appLock.hasStarted)) missing()
        return prefs.storageChatId ?: missing()
    }

    private fun verify(id: String): List<String> {
        val current = drive()
        val root = "diskgram-root-$current"
        if (id == root) return emptyList()
        return runBlocking(Dispatchers.IO) {
            val parents = mutableListOf<String>()
            val file = fileId(id)
            var next: String? = if (file != null) {
                val row = fileDao.byId(file) ?: missing()
                if (row.chatId != current || row.isHidden || row.isArchived || row.trashedAt != null) missing()
                row.folderId
            } else folderId(id) ?: missing()
            while (next != null) {
                val folder = folders.byId(next) ?: missing()
                if (folder.chatId != current || folder.isHidden || folder.isArchived || folder.trashedAt != null) missing()
                val parent = folderDocumentId(folder.id)
                if (parent in parents || (parent == id && parents.isNotEmpty()) || folder.parentId == folder.id) missing()
                if (parent != id) parents.add(parent)
                next = folder.parentId
            }
            parents + root
        }
    }

    override fun findDocumentPath(parentDocumentId: String?, childDocumentId: String): DocumentsContract.Path {
        val ancestors = verify(childDocumentId).asReversed() + childDocumentId
        val start = if (parentDocumentId == null) 0 else ancestors.indexOf(parentDocumentId)
        if (start < 0) missing()
        return DocumentsContract.Path(if (parentDocumentId == null) ROOT_ID else null, ancestors.drop(start))
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        runCatching { parentDocumentId in verify(documentId) }.getOrDefault(false)

    private fun changed(parent: String) {
        context?.contentResolver?.notifyChange(DocumentsContract.buildChildDocumentsUri(AUTHORITY,parent),null)
    }

    private fun newFile(file: DriveFile): Boolean {
        val path = file.localPath?.let(::File) ?: return false
        return !file.hasRemoteCopy && path.parentFile == storage && path.isFile && path.length() == 0L
    }

    private fun openNew(file: DriveFile, current: Long, mode: String): ParcelFileDescriptor {
        if (!newFile(file) || !writing.add(file.id)) missing()
        val path = File(requireNotNull(file.localPath))
        try {
            return ParcelFileDescriptor.open(path, ParcelFileDescriptor.parseMode(mode),
                android.os.Handler(android.os.Looper.getMainLooper())) { error ->
                transferScope.launch {
                    try {
                        val count = fileDao.finalizeDocument(file.id,path.path,current,path.length(),path.lastModified())
                        if (count == 1 && current == drive()) {
                            if (error == null && path.length() > 0) transferRepository.enqueueUpload(file.id)
                            changed(file.folderId?.let(::folderDocumentId) ?: ROOT_DOCUMENT_ID)
                        }
                    } catch (_: FileNotFoundException) {
                        // A locked or switched profile must not receive the upload.
                    } finally { writing.remove(file.id) }
                }
            }
        } catch (e: Exception) {
            writing.remove(file.id)
            throw e
        }
    }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        if (runCatching { drive() }.isFailure) return MatrixCursor(projection ?: ROOT_PROJECTION)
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
                    DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD or DocumentsContract.Root.FLAG_SUPPORTS_SEARCH or DocumentsContract.Root.FLAG_SUPPORTS_RECENTS),
                DocumentsContract.Root.COLUMN_ICON to R.mipmap.ic_launcher,
                DocumentsContract.Root.COLUMN_MIME_TYPES to "*/*"
            )
        }
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        verify(documentId)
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
        if (rootId != ROOT_ID || runCatching { drive() }.isFailure) return result
        if (query == null && runBlocking(Dispatchers.IO) { settings.preferences.first().appLockEnabled }) return result
        val items = runBlocking(Dispatchers.IO) {
            fileRepository.observeFiles(FileQuerySpec(nameQuery = query)).first()
        }
        items.asSequence().filter { !it.isHidden && !it.isArchived && !it.isTrashed }
            .sortedByDescending { it.modifiedAt }.take(if (query == null) 32 else 100)
            .forEach { if (runCatching { verify(fileDocumentId(it.id)) }.isSuccess) result.addFile(it) }
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        verify(parentDocumentId)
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
        verify(documentId)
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
        val drive = drive()
        verify(documentId)
        val id = fileId(documentId) ?: throw FileNotFoundException("Not a DiskGram file")
        val file = runBlocking(Dispatchers.IO) {
            fileRepository.getFile(id)
        } ?: throw FileNotFoundException("DiskGram file no longer exists")
        if (mode.contains('w')) return openNew(file, drive, mode)
        file.localPath?.let(::File)?.takeIf(File::isFile)?.let {
            return ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY)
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

    private fun validName(name: String) {
        if (name.isBlank() || name == "." || name == ".." || name.length > 240 ||
            name.any { it.code < 32 || it == '/' || it == '\\' }) missing()
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        verify(parentDocumentId)
        if (fileId(parentDocumentId) != null) missing()
        validName(displayName)
        val parent = folderId(parentDocumentId)
        val id = runBlocking(Dispatchers.IO) {
            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                folderDocumentId(fileRepository.createFolder(parent,displayName).getOrNull()?.id ?: missing())
            } else {
                storage.mkdirs()
                val destination = File.createTempFile("saf-", ".data", storage)
                val file = fileRepository.importLocalFile(destination.path,parent,displayName).getOrNull()
                if (file == null) { destination.delete(); missing() }
                fileDocumentId(file.id)
            }
        }
        changed(parentDocumentId)
        return id
    }

    override fun deleteDocument(documentId: String) {
        val parent = verify(documentId).firstOrNull() ?: missing()
        runBlocking(Dispatchers.IO) {
            val file = fileId(documentId)
            val result = if (file != null) trashRepository.moveFilesToTrash(listOf(file))
                else trashRepository.moveFolderToTrash(folderId(documentId) ?: missing())
            if (result is AppResult.Failure) missing()
        }
        changed(parent)
    }

    override fun renameDocument(documentId: String, newName: String): String {
        validName(newName)
        val parent = verify(documentId).firstOrNull() ?: missing()
        runBlocking(Dispatchers.IO) {
            val file = fileId(documentId)
            val result = if (file != null) fileRepository.renameFile(file,newName)
                else fileRepository.renameFolder(folderId(documentId) ?: missing(),newName)
            if (result is AppResult.Failure) missing()
        }
        changed(parent)
        return documentId
    }

    override fun moveDocument(sourceDocumentId: String, sourceParentDocumentId: String, targetParentDocumentId: String): String {
        if (verify(sourceDocumentId).firstOrNull() != sourceParentDocumentId ||
            sourceDocumentId == targetParentDocumentId || sourceDocumentId in verify(targetParentDocumentId) ||
            fileId(targetParentDocumentId) != null) missing()
        val target = folderId(targetParentDocumentId)
        runBlocking(Dispatchers.IO) {
            val file = fileId(sourceDocumentId)
            val result = if (file != null) fileRepository.moveFiles(listOf(file),target)
                else fileRepository.moveFolder(folderId(sourceDocumentId) ?: missing(),target)
            if (result is AppResult.Failure) missing()
        }
        changed(sourceParentDocumentId)
        changed(targetParentDocumentId)
        return sourceDocumentId
    }

    private fun previewable(file: DriveFile) = android.os.Build.VERSION.SDK_INT >= 29 &&
        (file.mimeType.startsWith("image/") || file.mimeType.startsWith("video/")) &&
        file.localPath?.let(::File)?.isFile == true

    override fun openDocumentThumbnail(documentId: String, sizeHint: android.graphics.Point,
        signal: CancellationSignal?): android.content.res.AssetFileDescriptor {
        verify(documentId)
        val file = runBlocking(Dispatchers.IO) { fileRepository.getFile(fileId(documentId) ?: missing()) } ?: missing()
        if (android.os.Build.VERSION.SDK_INT < 29 || !previewable(file)) missing()
        val size = android.util.Size(sizeHint.x.coerceIn(1,512),sizeHint.y.coerceIn(1,512))
        val path = File(file.localPath ?: missing())
        val bitmap = if (file.mimeType.startsWith("video/"))
            android.media.ThumbnailUtils.createVideoThumbnail(path,size,signal)
            else android.media.ThumbnailUtils.createImageThumbnail(path,size,signal)
        val (reader,writer) = ParcelFileDescriptor.createPipe()
        transferScope.launch {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writer).use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,it)
                }
            } catch (_: IOException) {
                // The picker closed the thumbnail.
            } finally { bitmap.recycle() }
        }
        return android.content.res.AssetFileDescriptor(reader,0,android.content.res.AssetFileDescriptor.UNKNOWN_LENGTH)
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
            DocumentsContract.Document.COLUMN_FLAGS to (DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE or
                if (id == ROOT_DOCUMENT_ID) 0 else changeFlags)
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
            DocumentsContract.Document.COLUMN_FLAGS to (changeFlags or
                (if (newFile(file)) DocumentsContract.Document.FLAG_SUPPORTS_WRITE else 0) or
                (if (previewable(file)) DocumentsContract.Document.FLAG_SUPPORTS_THUMBNAIL else 0))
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
        const val changeFlags = DocumentsContract.Document.FLAG_SUPPORTS_RENAME or DocumentsContract.Document.FLAG_SUPPORTS_DELETE or DocumentsContract.Document.FLAG_SUPPORTS_MOVE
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
