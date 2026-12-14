package com.drdisagree.diskgram.core.transfer

import android.content.Context
import androidx.work.*
import com.drdisagree.diskgram.core.telegram.TelegramSession
import com.drdisagree.diskgram.domain.repository.*
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class OfflineRefreshWorker(context: Context, params: WorkerParameters,
    private val session: TelegramSession, private val files: FileRepository,
    private val settings: SettingsRepository, private val transfers: TransferRepository
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val drive = settings.preferences.first().takeIf { it.onboardingComplete }?.storageChatId ?: return Result.success()
        val missing = files.observeAvailableOfflineMissingIds().first()
        if (missing.isEmpty()) return Result.success()
        var budget = applicationContext.filesDir.usableSpace - (512L shl 20)
        if (budget <= 0) return Result.success()
        if (!session.ensureReady()) return Result.retry()
        for (file in files.filesByIds(missing.take(100))) {
            if (isStopped || settings.preferences.first().storageChatId != drive) break
            if (file.sizeBytes !in 1L..budget || file.isTrashed || file.isHidden || file.isArchived ||
                !file.hasRemoteCopy || file.hasLocalCopy) continue
            if (file.id !in files.observeAvailableOfflineMissingIds().first()) continue
            transfers.enqueueDownload(file.id)
            budget -= file.sizeBytes
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresStorageNotLow(true).setRequiresBatteryNotLow(true).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("diskgram_offline_refresh",
                ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<OfflineRefreshWorker>(1,TimeUnit.HOURS)
                    .setConstraints(constraints).build())
        }
    }
}
