package com.drdisagree.diskgram.core.update

import com.drdisagree.diskgram.BuildConfig
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val updateModule = module {
    single { UpdateChecker(BuildConfig.VERSION_NAME, AndroidUpdateInstaller(get())) }
    workerOf(::UpdateCheckWorker)
}
