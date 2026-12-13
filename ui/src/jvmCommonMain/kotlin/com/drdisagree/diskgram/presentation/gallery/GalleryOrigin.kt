package com.drdisagree.diskgram.presentation.gallery

import com.drdisagree.diskgram.domain.model.FileOrigin
import com.drdisagree.diskgram.resources.*
import org.jetbrains.compose.resources.StringResource

enum class GalleryOrigin(val origin: FileOrigin?, val labelRes: StringResource) {
    ALL(null, Res.string.media_origin_all),
    PHONE(FileOrigin.PHONE, Res.string.files_origin_phone),
    COMPUTER(FileOrigin.COMPUTER, Res.string.files_origin_computer),
    CHANNELS(FileOrigin.SYNC_CHANNEL, Res.string.media_origin_channels)
}
