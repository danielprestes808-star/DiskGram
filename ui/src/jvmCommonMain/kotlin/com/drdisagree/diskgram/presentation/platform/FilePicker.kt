package com.drdisagree.diskgram.presentation.platform

import androidx.compose.runtime.staticCompositionLocalOf

fun interface NetworkPermission {
    fun request(done: (Boolean) -> Unit)
}

val LocalNetworkPermission = staticCompositionLocalOf { NetworkPermission { it(true) } }

fun interface FilePicker {

    fun pick(onPicked: (PickResult) -> Unit)
}

val LocalFilePicker = staticCompositionLocalOf<FilePicker> {
    error("FilePicker is not provided")
}
