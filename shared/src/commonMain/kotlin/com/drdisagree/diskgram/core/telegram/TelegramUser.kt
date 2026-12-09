package com.drdisagree.diskgram.core.telegram

data class TelegramUser(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val username: String?,
    val phoneNumber: String,
    val isPremium: Boolean
)
