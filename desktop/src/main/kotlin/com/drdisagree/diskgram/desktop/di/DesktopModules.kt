package com.drdisagree.diskgram.desktop.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drdisagree.diskgram.core.crypto.CredentialCipher
import com.drdisagree.diskgram.core.crypto.FileWrappedKeyRepository
import com.drdisagree.diskgram.core.crypto.KeyBackupCodec
import com.drdisagree.diskgram.core.crypto.PassphraseKdf
import com.drdisagree.diskgram.core.crypto.SecureFileDeleter
import com.drdisagree.diskgram.core.crypto.StreamCrypto
import com.drdisagree.diskgram.core.crypto.TdlibDatabaseKeyProviderImpl
import com.drdisagree.diskgram.core.crypto.WrappedKeyRepository
import com.drdisagree.diskgram.core.dispatchers.DefaultDispatcherProvider
import com.drdisagree.diskgram.core.dispatchers.DispatcherProvider
import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.core.files.DownloadWriter
import com.drdisagree.diskgram.core.files.FileImporter
import com.drdisagree.diskgram.core.files.LocalCopyDeleter
import com.drdisagree.diskgram.core.files.PendingShare
import com.drdisagree.diskgram.core.files.SpaceCleanupScheduler
import com.drdisagree.diskgram.core.files.sharedFilesModule
import com.drdisagree.diskgram.core.logging.debugLogModule
import com.drdisagree.diskgram.core.media.ChannelPhotoPreparer
import com.drdisagree.diskgram.core.media.MediaMetadataExtractor
import com.drdisagree.diskgram.core.media.ThumbnailMemoryCache
import com.drdisagree.diskgram.core.media.ThumbnailStore
import com.drdisagree.diskgram.core.network.NetworkMonitor
import com.drdisagree.diskgram.core.permissions.PermissionChecker
import com.drdisagree.diskgram.core.power.PowerMonitor
import com.drdisagree.diskgram.core.proxy.ProxyProbe
import com.drdisagree.diskgram.core.publish.PublishOutboxDrainer
import com.drdisagree.diskgram.core.publish.PublishScheduler
import com.drdisagree.diskgram.core.security.AppLockManager
import com.drdisagree.diskgram.core.telegram.DesktopTelegramClient
import com.drdisagree.diskgram.core.telegram.TdlibDatabaseKeyProvider
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.core.telegram.TelegramPacer
import com.drdisagree.diskgram.core.transfer.BackupResumeScheduler
import com.drdisagree.diskgram.core.transfer.BackupSessionTracker
import com.drdisagree.diskgram.core.transfer.CountingBackupSessionTracker
import com.drdisagree.diskgram.core.transfer.DamagedUploadNotifier
import com.drdisagree.diskgram.core.transfer.MaintenanceScheduler
import com.drdisagree.diskgram.core.transfer.TransferErrorMessages
import com.drdisagree.diskgram.core.transfer.TransferScheduler
import com.drdisagree.diskgram.core.transfer.transferEngineModule
import com.drdisagree.diskgram.core.update.UpdateChecker
import com.drdisagree.diskgram.data.local.database.MIGRATION_10_11
import com.drdisagree.diskgram.data.local.database.MIGRATION_11_12
import com.drdisagree.diskgram.data.local.database.MIGRATION_12_13
import com.drdisagree.diskgram.data.local.database.MIGRATION_13_14
import com.drdisagree.diskgram.data.local.database.MIGRATION_14_15
import com.drdisagree.diskgram.data.local.database.MIGRATION_15_16
import com.drdisagree.diskgram.data.local.database.MIGRATION_16_17
import com.drdisagree.diskgram.data.local.database.MIGRATION_17_18
import com.drdisagree.diskgram.data.local.database.MIGRATION_18_19
import com.drdisagree.diskgram.data.local.database.MIGRATION_19_20
import com.drdisagree.diskgram.data.local.database.MIGRATION_20_21
import com.drdisagree.diskgram.data.local.database.MIGRATION_1_2
import com.drdisagree.diskgram.data.local.database.MIGRATION_2_3
import com.drdisagree.diskgram.data.local.database.MIGRATION_3_4
import com.drdisagree.diskgram.data.local.database.MIGRATION_4_5
import com.drdisagree.diskgram.data.local.database.MIGRATION_5_6
import com.drdisagree.diskgram.data.local.database.MIGRATION_6_7
import com.drdisagree.diskgram.data.local.database.MIGRATION_7_8
import com.drdisagree.diskgram.data.local.database.MIGRATION_8_9
import com.drdisagree.diskgram.data.local.database.MIGRATION_9_10
import com.drdisagree.diskgram.data.local.database.DiskGramDatabase
import com.drdisagree.diskgram.data.local.database.daosModule
import com.drdisagree.diskgram.data.repository.LocalDataWiper
import com.drdisagree.diskgram.data.repository.repositoryModule
import com.drdisagree.diskgram.desktop.BuildInfo
import com.drdisagree.diskgram.desktop.DesktopPlatformCapabilities
import com.drdisagree.diskgram.desktop.power.DesktopPowerSaveMonitor
import com.drdisagree.diskgram.desktop.crypto.DpapiCredentialCipher
import com.drdisagree.diskgram.desktop.crypto.LocalKeyCredentialCipher
import com.drdisagree.diskgram.desktop.data.DesktopLocalDataWiper
import com.drdisagree.diskgram.desktop.files.DesktopDownloadWriter
import com.drdisagree.diskgram.desktop.files.DesktopFileImporter
import com.drdisagree.diskgram.desktop.files.DesktopLocalCopyDeleter
import com.drdisagree.diskgram.desktop.files.DesktopPendingShare
import com.drdisagree.diskgram.desktop.files.DesktopSpaceCleanupScheduler
import com.drdisagree.diskgram.desktop.files.DesktopStandardFolderPaths
import com.drdisagree.diskgram.desktop.files.DesktopStoragePaths
import com.drdisagree.diskgram.desktop.media.DesktopChannelPhotoPreparer
import com.drdisagree.diskgram.desktop.media.DesktopMediaMetadataExtractor
import com.drdisagree.diskgram.desktop.media.DesktopThumbnailStore
import com.drdisagree.diskgram.desktop.media.ExternalMediaPlayer
import com.drdisagree.diskgram.desktop.media.MediaStreamServer
import com.drdisagree.diskgram.desktop.media.NoopThumbnailMemoryCache
import com.drdisagree.diskgram.desktop.network.DesktopNetworkMonitor
import com.drdisagree.diskgram.desktop.permissions.DesktopPermissionChecker
import com.drdisagree.diskgram.desktop.power.DesktopPowerMonitor
import com.drdisagree.diskgram.desktop.publish.DesktopPublishScheduler
import com.drdisagree.diskgram.desktop.startup.DesktopAutoStart
import com.drdisagree.diskgram.desktop.transfer.DesktopBackupResumeScheduler
import com.drdisagree.diskgram.desktop.transfer.DesktopDamagedUploadNotifier
import com.drdisagree.diskgram.desktop.transfer.DesktopFolderWatcher
import com.drdisagree.diskgram.desktop.transfer.DesktopMaintenanceScheduler
import com.drdisagree.diskgram.desktop.transfer.DesktopTransferErrorMessages
import com.drdisagree.diskgram.desktop.transfer.DesktopTransferScheduler
import com.drdisagree.diskgram.desktop.tray.DesktopBackgroundPolicy
import com.drdisagree.diskgram.domain.usecase.useCaseModule
import com.drdisagree.diskgram.presentation.di.sharedUiModule
import com.drdisagree.diskgram.presentation.platform.PlatformCapabilities
import com.drdisagree.diskgram.presentation.platform.PowerSaveMonitor
import com.drdisagree.diskgram.presentation.platform.StandardFolderPaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toOkioPath
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val desktopModule = module {
    includes(
        daosModule,
        repositoryModule,
        useCaseModule,
        sharedFilesModule,
        debugLogModule,
        transferEngineModule,
        sharedUiModule
    )

    singleOf(::DesktopStoragePaths) bind AppStoragePaths::class
    single<CredentialCipher> {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        if (os.contains("win")) DpapiCredentialCipher() else LocalKeyCredentialCipher(get())
    }
    singleOf(::FileWrappedKeyRepository) bind WrappedKeyRepository::class
    singleOf(::TdlibDatabaseKeyProviderImpl) bind TdlibDatabaseKeyProvider::class
    singleOf(::DefaultDispatcherProvider) bind DispatcherProvider::class
    singleOf(::StreamCrypto)
    singleOf(::SecureFileDeleter)
    singleOf(::PassphraseKdf)
    singleOf(::KeyBackupCodec)
    singleOf(::TelegramPacer)
    singleOf(::ProxyProbe)
    singleOf(::AppLockManager)
    if (System.getProperty("os.name").startsWith("Windows")) {
        single { com.drdisagree.diskgram.desktop.WindowsUpdateInstaller(get()) }
    }
    single { UpdateChecker(BuildInfo.VERSION, getOrNull<com.drdisagree.diskgram.desktop.WindowsUpdateInstaller>()) }
    singleOf(::DesktopPermissionChecker) bind PermissionChecker::class
    singleOf(::DesktopStandardFolderPaths) bind StandardFolderPaths::class
    singleOf(::DesktopPlatformCapabilities) bind PlatformCapabilities::class
    singleOf(::DesktopPowerSaveMonitor) bind PowerSaveMonitor::class
    singleOf(::PublishOutboxDrainer)
    singleOf(::DesktopNetworkMonitor) bind NetworkMonitor::class
    singleOf(::DesktopPowerMonitor) bind PowerMonitor::class
    singleOf(::DesktopTransferErrorMessages) bind TransferErrorMessages::class
    singleOf(::DesktopDamagedUploadNotifier) bind DamagedUploadNotifier::class
    singleOf(::DesktopDownloadWriter) bind DownloadWriter::class
    single { MediaStreamServer() }
    singleOf(::ExternalMediaPlayer)
    singleOf(::DesktopFileImporter) bind FileImporter::class
    singleOf(::DesktopPendingShare) bind PendingShare::class
    singleOf(::DesktopLocalCopyDeleter) bind LocalCopyDeleter::class
    singleOf(::DesktopSpaceCleanupScheduler) bind SpaceCleanupScheduler::class
    singleOf(::DesktopMediaMetadataExtractor) bind MediaMetadataExtractor::class
    singleOf(::DesktopThumbnailStore) bind ThumbnailStore::class
    singleOf(::DesktopChannelPhotoPreparer) bind ChannelPhotoPreparer::class
    singleOf(::NoopThumbnailMemoryCache) bind ThumbnailMemoryCache::class
    singleOf(::CountingBackupSessionTracker) bind BackupSessionTracker::class
    singleOf(::DesktopTransferScheduler) bind TransferScheduler::class
    singleOf(::DesktopBackupResumeScheduler) bind BackupResumeScheduler::class
    singleOf(::DesktopMaintenanceScheduler) bind MaintenanceScheduler::class
    singleOf(::DesktopFolderWatcher)
    singleOf(::DesktopAutoStart)
    singleOf(::DesktopBackgroundPolicy)
    singleOf(::DesktopLocalDataWiper) bind LocalDataWiper::class
    singleOf(::DesktopPublishScheduler) bind PublishScheduler::class
    single<TelegramClient> {
        DesktopTelegramClient(get(), get(), get(), BuildInfo.VERSION)
    }
    single<DataStore<Preferences>> {
        val storagePaths = get<AppStoragePaths>()
        PreferenceDataStoreFactory.createWithPath {
            File(File(storagePaths.filesDir, "datastore"), "settings.preferences_pb")
                .apply { parentFile?.mkdirs() }
                .toOkioPath()
        }
    }
    single<DiskGramDatabase> {
        val storagePaths = get<AppStoragePaths>()
        Room.databaseBuilder<DiskGramDatabase>(
            name = File(storagePaths.filesDir, "diskgram.db").absolutePath
        )
            .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15,
                MIGRATION_15_16,
                MIGRATION_16_17,
                MIGRATION_17_18,
                MIGRATION_18_19,
                MIGRATION_19_20,
                MIGRATION_20_21
            )
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }
}
