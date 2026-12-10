package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.domain.model.FileOrigin
import com.drdisagree.diskgram.testing.unused
import java.io.File

internal class FakeStoragePaths : AppStoragePaths by unused() {
    private val root = File.createTempFile("diskgram-paths", "").also {
        it.delete()
        it.mkdirs()
    }
    override val cacheDir: File = File(root, "cache").also { it.mkdirs() }
    override val filesDir: File = File(root, "files").also { it.mkdirs() }
    override val fileOrigin = FileOrigin.UNKNOWN
}
