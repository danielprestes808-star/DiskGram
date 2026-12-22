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
    private val auth: TelegramAuthRepository, private val settings: SettingsRepository, private val backups: ChannelBackups,
    private val connect: com.drdisagree.diskgram.data.repository.Continuity,
    private val sync: com.drdisagree.diskgram.domain.repository.SyncRepository
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val drive = settings.preferences.first().takeIf { it.onboardingComplete }?.storageChatId ?: return Result.success()
        if (auth.startFromStoredCredentials().getOrNull() != true) return Result.retry()
        if (auth.authState.first { it != TelegramAuthState.Initializing } != TelegramAuthState.Ready) return Result.retry()
        connect.sync(drive)
        val linked = connect.state.value
        val refresh = linked.drive == drive && linked.enabled && linked.backgroundActivity && !sync.syncing.first()
        val catalogReady = !refresh || sync.incrementalSync().getOrNull() != null
        val channelsReady = !backups.hasSelections.first() || backups.run(drive)
        return if (catalogReady && channelsReady) Result.success() else Result.retry()
    }
    companion object {
        fun schedule(context: Context, enabled: Boolean) {
            val work = WorkManager.getInstance(context)
            val name = "telegram_channel_media_backup"
            if (!enabled) { work.cancelUniqueWork(name); return }
            val request = PeriodicWorkRequestBuilder<ChannelBackupWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()).build()
            work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
