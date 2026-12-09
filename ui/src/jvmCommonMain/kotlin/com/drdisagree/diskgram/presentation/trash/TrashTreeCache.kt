package com.drdisagree.diskgram.presentation.trash

import com.drdisagree.diskgram.domain.model.TrashItem

internal data class TrashTreeCache(
    val children: Map<String, List<TrashItem>> = emptyMap(),
    val counts: Map<String, Int> = emptyMap()
)
