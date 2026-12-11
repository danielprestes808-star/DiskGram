package com.drdisagree.diskgram.domain.model

/**
 * Quick media-source selector for the Files screen toolbar.
 * Lets the user switch between browsing gallery folders, PC files, or channel media.
 */
enum class MediaSource {
    GALLERY,   // shows only Galeria_* folders
    PC,        // filters by FileOrigin.COMPUTER
    CHANNELS   // filters by FileOrigin.SYNC_CHANNEL
}
