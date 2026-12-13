package com.drdisagree.diskgram.presentation.gallery

import com.drdisagree.diskgram.domain.model.FileSortField
import com.drdisagree.diskgram.domain.model.MediaAlbum
import com.drdisagree.diskgram.domain.model.SortDirection
import com.drdisagree.diskgram.domain.model.ViewMode
import com.drdisagree.diskgram.presentation.components.SelectionCapabilities

data class GalleryUiState(
    val origin: GalleryOrigin = GalleryOrigin.ALL,
    val tab: GalleryTab = GalleryTab.ALL,
    val albums: List<MediaAlbum> = emptyList(),
    val albumTitle: String? = null,
    val viewMode: ViewMode = ViewMode.GRID,
    val isAlbumView: Boolean = false,
    val gridSize: Int = 3,
    val albumGridSize: Int = 3,
    val loaded: Boolean = false,
    val capabilities: SelectionCapabilities = SelectionCapabilities(),
    val sortField: FileSortField = FileSortField.DATE_TAKEN,
    val sortDirection: SortDirection = SortDirection.DESCENDING,
    val selection: Set<String> = emptySet()
) {
    val selectionMode: Boolean get() = selection.isNotEmpty()
    val allSelectedFavorite: Boolean get() = selectionMode && !capabilities.anyUnfavorited
    val allSelectedAvailableOffline: Boolean get() = selectionMode && !capabilities.anyNotAvailableOffline
}
