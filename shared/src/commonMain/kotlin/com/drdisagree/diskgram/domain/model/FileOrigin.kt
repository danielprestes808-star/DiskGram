package com.drdisagree.diskgram.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class FileOrigin {
    COMPUTER,
    PHONE,
    SYNC_CHANNEL,
    UNKNOWN
}
