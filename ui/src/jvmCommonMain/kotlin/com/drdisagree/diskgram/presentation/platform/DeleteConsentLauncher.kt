package com.drdisagree.diskgram.presentation.platform

import androidx.compose.runtime.staticCompositionLocalOf
import com.drdisagree.diskgram.core.files.DeleteConsentRequest

fun interface DeleteConsentLauncher {

    fun launch(request: DeleteConsentRequest, onResult: (Boolean) -> Unit)
}

val LocalDeleteConsentLauncher = staticCompositionLocalOf<DeleteConsentLauncher> {
    error("DeleteConsentLauncher is not provided")
}
