package com.drdisagree.diskgram.presentation.gallery

import org.jetbrains.compose.resources.StringResource
import com.drdisagree.diskgram.resources.Res
import com.drdisagree.diskgram.resources.gallery_tab_albums
import com.drdisagree.diskgram.resources.gallery_tab_all
import com.drdisagree.diskgram.resources.gallery_tab_photos
import com.drdisagree.diskgram.resources.gallery_tab_videos

enum class GalleryTab(val labelRes: StringResource) {
    ALL(Res.string.gallery_tab_all),
    PHOTOS(Res.string.gallery_tab_photos),
    VIDEOS(Res.string.gallery_tab_videos),
    ALBUMS(Res.string.gallery_tab_albums)
}
