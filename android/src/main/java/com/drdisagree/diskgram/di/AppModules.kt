package com.drdisagree.diskgram.di

import com.drdisagree.diskgram.core.common.commonModule
import com.drdisagree.diskgram.core.crypto.cryptoModule
import com.drdisagree.diskgram.core.dispatchers.dispatchersModule
import com.drdisagree.diskgram.core.files.filesModule
import com.drdisagree.diskgram.core.files.sharedFilesModule
import com.drdisagree.diskgram.core.logging.debugLogModule
import com.drdisagree.diskgram.core.media.mediaModule
import com.drdisagree.diskgram.core.network.networkModule
import com.drdisagree.diskgram.core.power.powerModule
import com.drdisagree.diskgram.core.permissions.permissionsModule
import com.drdisagree.diskgram.core.proxy.proxyModule
import com.drdisagree.diskgram.core.publish.publishModule
import com.drdisagree.diskgram.core.security.securityModule
import com.drdisagree.diskgram.core.telegram.telegramModule
import com.drdisagree.diskgram.core.transfer.transferEngineModule
import com.drdisagree.diskgram.core.transfer.transferModule
import com.drdisagree.diskgram.core.update.updateModule
import com.drdisagree.diskgram.data.local.database.daosModule
import com.drdisagree.diskgram.data.local.database.databaseModule
import com.drdisagree.diskgram.data.local.preferences.preferencesModule
import com.drdisagree.diskgram.data.repository.localDataModule
import com.drdisagree.diskgram.data.repository.repositoryModule
import com.drdisagree.diskgram.domain.usecase.useCaseModule
import com.drdisagree.diskgram.presentation.presentationModule

val appModules = listOf(
    commonModule,
    cryptoModule,
    dispatchersModule,
    filesModule,
    mediaModule,
    networkModule,
    powerModule,
    permissionsModule,
    proxyModule,
    publishModule,
    securityModule,
    telegramModule,
    transferModule,
    updateModule,
    databaseModule,
    daosModule,
    preferencesModule,
    repositoryModule,
    localDataModule,
    sharedFilesModule,
    debugLogModule,
    transferEngineModule,
    useCaseModule,
    presentationModule
)
