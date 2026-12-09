package com.drdisagree.diskgram.presentation.search

import com.drdisagree.diskgram.domain.model.FileCategory
import com.drdisagree.diskgram.domain.model.FileSortField
import com.drdisagree.diskgram.domain.model.SortDirection

data class SearchFilters(
    val category: FileCategory? = null,
    val backedUpOnly: Boolean = false,
    val notBackedUpOnly: Boolean = false,
    val minSizeMb: Int? = null,
    val sortField: FileSortField = FileSortField.DATE_MODIFIED,
    val sortDirection: SortDirection = SortDirection.DESCENDING
)
