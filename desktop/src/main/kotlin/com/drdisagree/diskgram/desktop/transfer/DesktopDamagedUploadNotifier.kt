package com.drdisagree.diskgram.desktop.transfer

import com.drdisagree.diskgram.core.transfer.DamagedUploadNotifier
import com.drdisagree.diskgram.core.transfer.DamagedUploads

class DesktopDamagedUploadNotifier(
    private val damagedUploads: DamagedUploads
) : DamagedUploadNotifier {

    override fun report(fileName: String) = damagedUploads.add(fileName)
}
