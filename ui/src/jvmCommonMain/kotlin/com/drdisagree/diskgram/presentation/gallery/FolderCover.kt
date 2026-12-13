package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drdisagree.diskgram.data.repository.ChannelBackups
import com.drdisagree.diskgram.domain.model.*
import com.drdisagree.diskgram.domain.repository.*
import com.drdisagree.diskgram.presentation.components.FileThumbnail
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
private fun currentCover(folder: String, select: String?, content: @Composable (Long, DriveFile, Boolean) -> Unit) {
    val prefs by koinInject<SettingsRepository>().preferences.collectAsStateWithLifecycle(UserPreferences())
    val drive = prefs.storageChatId ?: return
    val service = koinInject<ChannelBackups>()
    val options by remember(drive) { service.options(drive).catch { } }.collectAsStateWithLifecycle(null)
    val cover = options?.folderCovers?.get(folder)
    val id = select ?: cover ?: return
    val repo = koinInject<FileRepository>()
    val current by remember(id) { repo.observeFile(id) }.collectAsStateWithLifecycle(null)
    val file = current ?: return
    if (file.id == id && file.folderId == folder && !file.isHidden && !file.isArchived && !file.isTrashed &&
        file.category == FileCategory.IMAGE) content(drive, file, id == cover)
}

@Composable
internal fun FolderCover(folder: String) {
    currentCover(folder, null) { _, file, _ -> FileThumbnail(file, Modifier.fillMaxSize()) }
}

@Composable
internal fun SetFolderCover(folder: String, id: String, done: () -> Unit) {
    currentCover(folder, id) { drive, _, selected ->
        val service = koinInject<ChannelBackups>()
        val scope = rememberCoroutineScope()
        TextButton({
            scope.launch {
                service.configure(drive) {
                    it.copy(folderCovers = if (selected) it.folderCovers - folder else it.folderCovers + (folder to id))
                }
                done()
            }
        }) { Text(if (selected) "Remover capa da pasta" else "Usar como capa da pasta") }
    }
}
