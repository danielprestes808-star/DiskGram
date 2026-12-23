package com.drdisagree.diskgram.presentation.gallery

import com.drdisagree.diskgram.domain.model.FileOrigin
import com.drdisagree.diskgram.resources.*
import org.jetbrains.compose.resources.StringResource

enum class GalleryOrigin(val origin: FileOrigin?, val labelRes: StringResource) {
    ALL(null, Res.string.media_origin_all),
    PHONE(FileOrigin.PHONE, Res.string.files_origin_phone),
    COMPUTER(FileOrigin.COMPUTER, Res.string.files_origin_computer),
    SAVED_CHANNELS(FileOrigin.SYNC_CHANNEL, Res.string.media_origin_channels),
    CHANNELS(FileOrigin.SYNC_CHANNEL, Res.string.media_origin_channels);

    val title: String get() = when (this) {
        ALL -> "Mídias pessoais"
        PHONE -> "Celular"
        COMPUTER -> "Computador"
        SAVED_CHANNELS -> "Canais salvos"
        CHANNELS -> "Catálogo de canais"
    }
}
