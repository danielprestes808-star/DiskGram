package com.drdisagree.diskgram.core.transfer

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.common.SafeLog
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.domain.model.BackupTrigger
import com.drdisagree.diskgram.domain.repository.BackupRepository
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.domain.repository.TelegramAuthRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * Only scans; the trigger belongs to MediaTriggerService, so a run can never cancel the work that
 * woke it.
 */
class MediaWatchWorker(
    appContext: Context,
    params: WorkerParameters,
    private val backupRepository: BackupRepository,
    private val telegramAuthRepository: TelegramAuthRepository,
    private val settingsRepository: SettingsRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = settingsRepository.preferences.first()
        SafeLog.d(
            TAG,
            "Media change seen: auto=${prefs.autoBackupEnabled} " +
                    "instant=${prefs.instantBackupEnabled} wifiOnly=${prefs.backupWifiOnly}"
        )
        if (!prefs.autoBackupEnabled || !prefs.instantBackupEnabled) {
            return Result.success()
        }

        val started = telegramAuthRepository.startFromStoredCredentials()
        if (started is AppResult.Failure || started.getOrNull() != true) return Result.retry()

        val ready = withTimeoutOrNull(AUTH_TIMEOUT_MS.milliseconds) {
            telegramAuthRepository.authState.first { it == TelegramAuthState.Ready }
        } != null
        if (!ready) {
            SafeLog.d(TAG, "Telegram not ready yet, retrying later")
            return Result.retry()
        }

        val scan = backupRepository.startBackup(BackupTrigger.AUTOMATIC)
        if (scan is AppResult.Failure) {
            SafeLog.w(TAG, "Scan unavailable, deferring backup")
            return if (scan.error == com.drdisagree.diskgram.core.common.AppError.BackupAlreadyRunning ||
                runAttemptCount < 3) Result.retry() else Result.failure()
        }
        SafeLog.d(TAG, "Instant backup scan finished")

        return Result.success()
    }

    companion object {
        private const val TAG = "MediaWatchWorker"
        private const val AUTH_TIMEOUT_MS = 45_000L
        const val UNIQUE_NAME = "media_watch"
    }
}
