package com.drdisagree.diskgram.presentation.platform

import kotlinx.coroutines.flow.Flow

interface PowerSaveMonitor {

    val powerSaving: Flow<Boolean>
}
