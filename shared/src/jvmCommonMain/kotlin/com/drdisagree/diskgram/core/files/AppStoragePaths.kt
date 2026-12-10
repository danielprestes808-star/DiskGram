package com.drdisagree.diskgram.core.files

import com.drdisagree.diskgram.domain.model.FileOrigin
import java.io.File

interface AppStoragePaths {

    val fileOrigin: FileOrigin
        get() = FileOrigin.UNKNOWN

    val filesDir: File

    val cacheDir: File

    val externalCacheDir: File?

    val externalStorageRoot: File?
}
