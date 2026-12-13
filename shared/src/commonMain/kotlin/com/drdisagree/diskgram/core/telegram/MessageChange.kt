package com.drdisagree.diskgram.core.telegram

data class ChannelEvent(val chat: Long, val change: MessageChange)

interface ChannelEvents {
    fun events(): kotlinx.coroutines.flow.Flow<ChannelEvent>
}

sealed interface MessageChange {

    data class Updated(val messageId: Long) : MessageChange

    /** Messages deleted on the server, not merely dropped from a local cache. */
    data class Deleted(val messageIds: List<Long>) : MessageChange
}
