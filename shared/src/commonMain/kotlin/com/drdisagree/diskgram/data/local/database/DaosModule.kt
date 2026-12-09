package com.drdisagree.diskgram.data.local.database

import org.koin.dsl.module

val daosModule = module {
    single { get<DiskGramDatabase>().storageChannelDao() }
    single { get<DiskGramDatabase>().fileDao() }
    single { get<DiskGramDatabase>().folderDao() }
    single { get<DiskGramDatabase>().transferDao() }
    single { get<DiskGramDatabase>().backupDao() }
    single { get<DiskGramDatabase>().exclusionDao() }
    single { get<DiskGramDatabase>().thumbnailDao() }
    single { get<DiskGramDatabase>().cacheDao() }
    single { get<DiskGramDatabase>().pendingDeleteDao() }
    single { get<DiskGramDatabase>().filePartDao() }
    single { get<DiskGramDatabase>().proxyDao() }
    single { get<DiskGramDatabase>().folderTombstoneDao() }
}
