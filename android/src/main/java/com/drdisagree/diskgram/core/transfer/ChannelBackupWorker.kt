package com.drdisagree.diskgram.core.transfer

import android.content.Context
import androidx.work.*
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.data.repository.ChannelBackups
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.domain.repository.TelegramAuthRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

class ChannelBackupWorker(context: Context, params: WorkerParameters,
    private val auth: TelegramAuthRepository, private val settings: SettingsRepository, private val backups: ChannelBackups
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val drive = settings.preferences.first().takeIf { it.onboardingComplete }?.storageChatId ?: return Result.success()
        if (auth.startFromStoredCredentials().getOrNull() != true) return Result.retry()
        if (auth.authState.first { it != TelegramAuthState.Initializing } != TelegramAuthState.Ready) return Result.retry()
        return if (backups.run(drive)) Result.success() else Result.retry()
    }
    companion object {
        fun schedule(context: Context, enabled: Boolean) {
            val work = WorkManager.getInstance(context)
            val name = "telegram_channel_media_backup"
            if (!enabled) { work.cancelUniqueWork(name); return }
            val request = PeriodicWorkRequestBuilder<ChannelBackupWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
