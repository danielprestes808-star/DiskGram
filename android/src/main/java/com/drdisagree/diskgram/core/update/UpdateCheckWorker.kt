package com.drdisagree.diskgram.core.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.drdisagree.diskgram.R
import com.drdisagree.diskgram.core.common.AppNotifications
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
    private val updateChecker: UpdateChecker,
    private val settingsRepository: SettingsRepository,
    private val appNotifications: AppNotifications
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = settingsRepository.preferences.first()
        if (!prefs.onboardingComplete || !prefs.updateCheckEnabled) return Result.success()

        val release = try { updateChecker.newerRelease() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { return Result.retry() }
        settingsRepository.update { it.copy(lastUpdateCheckAt = System.currentTimeMillis()) }
        if (release == null) return Result.success()
        if (release.version == prefs.skippedUpdateVersion) return Result.success()

        if (updateChecker.install(release, manual = false) { settingsRepository.preferences.first().updateCheckEnabled }) return Result.success()
        if (release.version == prefs.notifiedUpdateVersion || !settingsRepository.preferences.first().updateCheckEnabled) return Result.success()
        appNotifications.createChannels()
        appNotifications.notifyUpdate(
            title = applicationContext.getString(R.string.notification_update_title),
            message = applicationContext.getString(
                R.string.notification_update_message,
                applicationContext.getString(R.string.app_name),
                release.version
            ),
            version = release.version
        )
        settingsRepository.update { it.copy(notifiedUpdateVersion = release.version) }
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "update-check"
    }
}
