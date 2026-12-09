package com.drdisagree.diskgram.desktop.files

import com.drdisagree.diskgram.presentation.platform.StandardFolderPaths
import java.io.File

class DesktopStandardFolderPaths : StandardFolderPaths {

    private val home = File(System.getProperty("user.home").orEmpty())

    override val camera: String? = null

    override val pictures: String?
        get() = existing(PICTURES)

    override val movies: String?
        get() = existing(VIDEOS) ?: existing(MOVIES)

    override val desktop: String?
        get() = existing(DESKTOP)

    override val documents: String?
        get() = existing(DOCUMENTS)

    override val downloads: String?
        get() = existing(DOWNLOADS)

    override val music: String?
        get() = existing(MUSIC)

    private fun existing(name: String): String? =
        File(home, name).takeIf { it.isDirectory }?.absolutePath

    private companion object {
        const val PICTURES = "Pictures"
        const val VIDEOS = "Videos"
        const val MOVIES = "Movies"
        const val DESKTOP = "Desktop"
        const val DOCUMENTS = "Documents"
        const val DOWNLOADS = "Downloads"
        const val MUSIC = "Music"
    }
}
