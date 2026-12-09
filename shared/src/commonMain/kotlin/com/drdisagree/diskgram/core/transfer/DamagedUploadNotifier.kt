package com.drdisagree.diskgram.core.transfer

fun interface DamagedUploadNotifier {
    fun report(fileName: String)
}
