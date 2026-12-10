package com.drdisagree.diskgram.core.telegram

data class BackupChannel(val id: Long, val title: String, val protectedContent: Boolean, val broadcast: Boolean = true)

class ChannelMediaRestricted : Exception()
