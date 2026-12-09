package com.drdisagree.diskgram.core.telegram

data class TopicInfo(
    val topicId: Long,
    val name: String,
    val hasUnreadComments: Boolean = false,
    val lastPinnedMessageId: Long? = null,
    val messageCount: Int? = null
)