package com.drdisagree.diskgram.desktop.files

import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.domain.model.FileOrigin
import java.io.File

class DesktopStoragePaths : AppStoragePaths {

    override val fileOrigin = FileOrigin.COMPUTER

    private val root: File = run {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val home = System.getProperty("user.home").orEmpty()
        val base = when {
            os.contains("win") -> System.getenv("APPDATA")?.let(::File)
                ?: File(home, "AppData/Roaming")

            os.contains("mac") -> File(home, "Library/Application Support")
            else -> System.getenv("XDG_DATA_HOME")?.let(::File)
                ?: File(home, ".local/share")
        }
        val main = File(base, "DiskGram")
        val profile = System.getProperty("diskgram.profile")
        (if (profile == null) main else {
            require(profile.matches(Regex("[a-z0-9_-]{1,24}")))
            File(main, "profiles/account-$profile")
        }).apply { mkdirs() }
    }

    override val filesDir: File
        get() = File(root, "files").apply { mkdirs() }

    override val cacheDir: File
        get() = File(root, "cache").apply { mkdirs() }

    override val externalCacheDir: File? = null

    override val externalStorageRoot: File? =
        System.getProperty("user.home")?.takeIf { it.isNotBlank() }?.let(::File)
}
