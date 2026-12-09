package com.drdisagree.diskgram.presentation.files

import com.drdisagree.diskgram.core.files.ImportSource

data class FolderConflict(
    val names: List<String>,
    val renamed: Map<String, String>,
    val sources: List<ImportSource>,
    val target: String?
)
