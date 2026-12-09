package com.drdisagree.diskgram.presentation.files

import com.drdisagree.diskgram.core.files.ImportedFile

data class PendingImport(
    val file: ImportedFile,
    val destination: String?,
    val clashingIds: List<String>
)
