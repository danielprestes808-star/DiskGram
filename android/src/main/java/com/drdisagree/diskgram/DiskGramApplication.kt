package com.drdisagree.diskgram

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.drdisagree.diskgram.core.common.AppNotifications
import com.drdisagree.diskgram.core.common.SafeLog
import com.drdisagree.diskgram.core.logging.DebugLogController
import com.drdisagree.diskgram.core.proxy.ProxyFailover
import com.drdisagree.diskgram.core.telegram.ForegroundReconnector
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.core.publish.PublishScheduler
import com.drdisagree.diskgram.core.transfer.MaintenanceScheduler
import com.drdisagree.diskgram.core.transfer.MediaStoreWatcher
import com.drdisagree.diskgram.di.appModules
import com.drdisagree.diskgram.data.repository.FolderOwnershipRepair
import com.drdisagree.diskgram.domain.repository.FileRepository
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.domain.repository.TransferRepository
import com.drdisagree.diskgram.domain.repository.TrashRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin

class DiskGramApplication : Application(), SingletonImageLoader.Factory {

    private val imageLoader: ImageLoader by inject()

    private val appNotifications: AppNotifications by inject()

    private val maintenanceScheduler: MaintenanceScheduler by inject()

    private val settingsRepository: SettingsRepository by inject()

    private val transferRepository: TransferRepository by inject()

    private val fileRepository: FileRepository by inject()

    private val folderOwnershipRepair: FolderOwnershipRepair by inject()

    private val trashRepository: TrashRepository by inject()

    private val mediaStoreWatcher: MediaStoreWatcher by inject()

    private val publishScheduler: PublishScheduler by inject()

    private val proxyFailover: ProxyFailover by inject()

    private val debugLogController: DebugLogController by inject()

    private val telegramClient: TelegramClient by inject()

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader

    override fun onCreate() {
        super.onCreate()
        SafeLog.verbose = BuildConfig.DEBUG
        startKoin {
            androidContext(this@DiskGramApplication)
            workManagerFactory()
            modules(appModules)
        }
        val channelBackups: com.drdisagree.diskgram.data.repository.ChannelBackups by inject()
        channelBackups.start(applicationScope, poll = false)
        val continuity: com.drdisagree.diskgram.data.repository.Continuity by inject()
        continuity.start(applicationScope)
        applicationScope.launch {
            channelBackups.monitorSummaries(fileRepository, appNotifications::notifyArrivals)
        }
        val lock: com.drdisagree.diskgram.core.security.AppLockManager by inject()
        applicationScope.launch {
            combine(settingsRepository.preferences,lock.locked) { prefs,locked ->
                Triple(prefs.storageChatId,prefs.onboardingComplete,locked || (prefs.appLockEnabled && !lock.hasStarted))
            }.distinctUntilChanged().collect {
                contentResolver.notifyChange(android.provider.DocumentsContract.buildRootsUri("$packageName.documents"),null)
            }
        }
        applicationScope.launch {
            combine(channelBackups.hasSelections, continuity.state) { channels, linked ->
                when {
                    channels -> true
                    linked.busy || linked.drive == null -> null
                    else -> linked.enabled && linked.backgroundActivity
                }
            }.distinctUntilChanged().collect { enabled ->
                if (enabled != null) com.drdisagree.diskgram.core.transfer.ChannelBackupWorker.schedule(this@DiskGramApplication, enabled)
            }
        }
        com.drdisagree.diskgram.core.transfer.OfflineRefreshWorker.schedule(this)
        appNotifications.createChannels()
        mediaStoreWatcher.start()
        proxyFailover.start(applicationScope)
        ForegroundReconnector(
            scope = applicationScope,
            connectionState = { telegramClient.connectionState.value },
            reconnect = telegramClient::reconnect
        ).register(this)
        debugLogController.start(applicationScope, alwaysVerbose = BuildConfig.DEBUG)
        applicationScope.launch {
            transferRepository.recoverOrphanedTransfers()
            fileRepository.sweepImportOrphans()
            folderOwnershipRepair.runOnce()
            folderOwnershipRepair.refileStrayFiles()
            publishScheduler.kick()
            trashRepository.repairTrashTree()
            val prefs = settingsRepository.preferences.first()
            maintenanceScheduler.scheduleAll(
                backupEnabled = prefs.autoBackupEnabled && prefs.backupIntervalHours > 0,
                backupIntervalHours = prefs.backupIntervalHours,
                wifiOnly = prefs.backupWifiOnly,
                chargingOnly = prefs.backupChargingOnly,
                instantBackup = prefs.instantBackupEnabled,
                updateChecks = prefs.updateCheckEnabled
            )
        }
    }
}
