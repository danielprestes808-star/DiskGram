package com.drdisagree.diskgram.domain.repository

import com.drdisagree.diskgram.core.common.AppResult
import kotlinx.coroutines.flow.Flow

data class MediaCoverage(val origin: String, val photos: Int, val videos: Int, val audio: Int)

interface SyncRepository {
    fun mediaCoverage(drive: Long): Flow<List<MediaCoverage>>

    val syncing: Flow<Boolean>

    val indexedSoFar: Flow<Int>

    val lockedFileCounts: Flow<Map<Long, Int>>

    /**
     * Safe after a local wipe: rows whose message vanished become local-only, missing documents are
     * inserted.
     */
    suspend fun fullResync(): AppResult<SyncStats>

    suspend fun incrementalSync(): AppResult<SyncStats>

    /** Runs on every start, so a drive that failed to index during setup does not stay empty. */
    suspend fun syncOnStart(): AppResult<SyncStats>

    /**
     * Renames and moves edit existing messages, which [incrementalSync] never reads.
     * Reports no progress, and returns null when skipped.
     */
    suspend fun catchUpWithRemote(): AppResult<SyncStats>?

    /** Runs until canceled, while the app is in the foreground. */
    suspend fun followRemoteChanges()
}
