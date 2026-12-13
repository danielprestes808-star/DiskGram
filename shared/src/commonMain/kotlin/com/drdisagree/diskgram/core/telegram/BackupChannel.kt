package com.drdisagree.diskgram.core.telegram

data class BackupChannel(
    val id: Long,
    val title: String,
    val protectedContent: Boolean,
    val broadcast: Boolean = true,
    val supergroup: Boolean = broadcast,
    val privateChat: Boolean = false,
    val saved: Boolean = false
)

enum class ChatSource { CHANNELS, GROUPS, SAVED, PRIVATE }

val BackupChannel.source: ChatSource get() = when {
    saved -> ChatSource.SAVED
    privateChat -> ChatSource.PRIVATE
    broadcast -> ChatSource.CHANNELS
    else -> ChatSource.GROUPS
}

class ChannelMediaRestricted : Exception()
