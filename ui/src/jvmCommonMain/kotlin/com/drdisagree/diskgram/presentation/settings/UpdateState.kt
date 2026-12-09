package com.drdisagree.diskgram.presentation.settings

import com.drdisagree.diskgram.core.update.AppRelease

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class Available(val release: AppRelease) : UpdateState
}
