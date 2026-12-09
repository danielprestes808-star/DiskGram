package com.drdisagree.diskgram.presentation

import com.drdisagree.diskgram.presentation.di.sharedUiModule
import com.drdisagree.diskgram.presentation.platform.AndroidPlatformCapabilities
import com.drdisagree.diskgram.presentation.platform.AndroidPowerSaveMonitor
import com.drdisagree.diskgram.presentation.platform.AndroidStandardFolderPaths
import com.drdisagree.diskgram.presentation.platform.PlatformCapabilities
import com.drdisagree.diskgram.presentation.platform.PowerSaveMonitor
import com.drdisagree.diskgram.presentation.platform.StandardFolderPaths
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

val presentationModule = module {
    singleOf(::AndroidStandardFolderPaths) bind StandardFolderPaths::class
    singleOf(::AndroidPlatformCapabilities) bind PlatformCapabilities::class
    singleOf(::AndroidPowerSaveMonitor) bind PowerSaveMonitor::class
    includes(sharedUiModule)
}
