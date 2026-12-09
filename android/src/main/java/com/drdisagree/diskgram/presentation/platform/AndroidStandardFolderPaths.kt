package com.drdisagree.diskgram.presentation.platform

import com.drdisagree.diskgram.core.files.StandardBackupFolder

class AndroidStandardFolderPaths : StandardFolderPaths {

    override val camera: String
        get() = StandardBackupFolder.CAMERA.path

    override val pictures: String
        get() = StandardBackupFolder.PICTURES.path

    override val movies: String
        get() = StandardBackupFolder.MOVIES.path

    override val desktop: String? = null

    override val documents: String?
        get() = StandardBackupFolder.DOCUMENTS.path

    override val downloads: String?
        get() = StandardBackupFolder.DOWNLOADS.path

    override val music: String? = null
}
