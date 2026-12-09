package com.drdisagree.diskgram.presentation.preview.document

data class DocumentContent(
    val blocks: List<DocBlock>,
    val truncated: Boolean = false
)
