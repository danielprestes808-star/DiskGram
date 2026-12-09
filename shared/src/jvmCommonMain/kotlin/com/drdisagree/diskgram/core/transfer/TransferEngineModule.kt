package com.drdisagree.diskgram.core.transfer

import com.drdisagree.diskgram.core.media.LocalStreamServer
import com.drdisagree.diskgram.core.media.MediaSourceFactory
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val transferEngineModule = module {
    singleOf(::ApkIconUploader)
    singleOf(::PartUploader)
    singleOf(::PartDownloader)
    single { UploadVerifier(get(), get(), get()) }
    singleOf(::DamagedUploads)
    singleOf(::LocalStreamServer)
    singleOf(::MediaSourceFactory)
    singleOf(::TransferExecutor)
    singleOf(::TransferQueueDrainer)
}
