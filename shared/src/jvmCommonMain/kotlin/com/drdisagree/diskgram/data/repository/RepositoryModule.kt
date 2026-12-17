package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.telegram.TelegramSession
import com.drdisagree.diskgram.data.remote.telegram.ManifestCodec
import com.drdisagree.diskgram.domain.repository.BackupRepository
import com.drdisagree.diskgram.domain.repository.CacheRepository
import com.drdisagree.diskgram.domain.repository.ChannelRepository
import com.drdisagree.diskgram.domain.repository.ExclusionRepository
import com.drdisagree.diskgram.domain.repository.FileRepository
import com.drdisagree.diskgram.domain.repository.KeyBackupRepository
import com.drdisagree.diskgram.domain.repository.ProxyRepository
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.domain.repository.SyncRepository
import com.drdisagree.diskgram.domain.repository.TelegramAuthRepository
import com.drdisagree.diskgram.domain.repository.TransferRepository
import com.drdisagree.diskgram.domain.repository.TrashRepository
import com.drdisagree.diskgram.core.files.MergedFolders
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val repositoryModule = module {
    singleOf(::ManifestCodec)
    singleOf(::ActiveChannel)
    singleOf(::ChannelOwnership)
    singleOf(::FolderOwnershipRepair)
    singleOf(::FileManifestPublisher)
    singleOf(::FolderPathResolver)
    singleOf(::MergedFolders)
    singleOf(::FolderMerger)
    singleOf(::IndexSnapshot)
    singleOf(::FolderStateSynchronizer)
    singleOf(::SettingsRepositoryImpl) bind SettingsRepository::class
    singleOf(::FileRepositoryImpl) bind FileRepository::class
    singleOf(::TrashRepositoryImpl) bind TrashRepository::class
    singleOf(::TransferRepositoryImpl) bind TransferRepository::class
    singleOf(::BackupRepositoryImpl) bind BackupRepository::class
    singleOf(::ExclusionRepositoryImpl) bind ExclusionRepository::class
    singleOf(::TelegramAuthRepositoryImpl) bind TelegramAuthRepository::class
    singleOf(::TelegramSession)
    singleOf(::ProxyRepositoryImpl) bind ProxyRepository::class
    singleOf(::SyncRepositoryImpl) bind SyncRepository::class
    singleOf(::ChannelRepositoryImpl) bind ChannelRepository::class
    singleOf(::CacheRepositoryImpl) bind CacheRepository::class
    singleOf(::KeyBackupRepositoryImpl) bind KeyBackupRepository::class
    single { com.drdisagree.diskgram.data.repository.ChannelCatalog(
        java.io.File(get<com.drdisagree.diskgram.core.files.AppStoragePaths>().filesDir, "channel-library.db")
    ) }
    singleOf(::ChannelBackups)
    singleOf(::Continuity)
    singleOf(::TopicImporter)
}
