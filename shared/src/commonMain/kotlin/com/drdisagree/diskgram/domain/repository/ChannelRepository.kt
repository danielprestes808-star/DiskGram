package com.drdisagree.diskgram.domain.repository

import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.domain.model.DriveChannel
import com.drdisagree.diskgram.core.telegram.StorageChannel
import kotlinx.coroutines.flow.Flow

interface ChannelRepository {

    fun observeChannels(): Flow<List<DriveChannel>>

    suspend fun refresh(): AppResult<List<DriveChannel>>

    suspend fun refreshKnown(): AppResult<Unit>

    /** True only when the active drive's channel is confirmed gone. */
    suspend fun activeDriveMissing(): Boolean

    /** Lists existing supergroups that can be used as media storage drives. */
    suspend fun listPossibleDiscos(): AppResult<List<StorageChannel>>

    /**
     * Registers an existing supergroup chosen by the user as a drive so it can be opened.
     * Idempotent: a chat already known to the local store is left untouched.
     */
    suspend fun adoptDrive(disco: StorageChannel): AppResult<Unit>

    suspend fun pruneDeleted(): AppResult<Int>

    suspend fun create(label: String): AppResult<DriveChannel>

    /** [index] false lets onboarding defer indexing to the pass it runs at the end of setup. */
    suspend fun switchTo(chatId: Long, index: Boolean = true): AppResult<Unit>

    suspend fun rename(chatId: Long, label: String): AppResult<Unit>

    suspend fun setPhoto(chatId: Long, imagePath: String?): AppResult<Unit>

    suspend fun setGeneratedPhoto(chatId: Long, pixels: IntArray, size: Int): AppResult<Unit>

    suspend fun deleteRemotely(chatId: Long): AppResult<Unit>

    suspend fun backupFolders(chatId: Long): Set<String>

    suspend fun setBackupFolders(chatId: Long, folders: Set<String>): AppResult<Unit>

    suspend fun activeBackupFolders(chatId: Long): Set<String>

    suspend fun setBackupFolderPaused(chatId: Long, folder: String, paused: Boolean)
}
