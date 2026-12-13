package com.drdisagree.diskgram.core.telegram

data class BackupChannel(
    val id: Long,
    val title: String,
    val protectedContent: Boolean,
    val broadcast: Boolean = true,
    /** True for channels and supergroups, the only chats whose media history can be indexed. */
    val supergroup: Boolean = broadcast
)

class ChannelMediaRestricted : Exception()
