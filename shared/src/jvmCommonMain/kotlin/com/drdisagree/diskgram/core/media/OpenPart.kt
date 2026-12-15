package com.drdisagree.diskgram.core.media

internal class OpenPart(
    val part: MediaPart,
    val index: Int,
    val source: TelegramMediaByteSource,
    val storedSize: Long,
    val salt: ByteArray?
)
