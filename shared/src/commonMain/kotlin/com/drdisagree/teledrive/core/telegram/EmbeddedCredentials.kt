package com.drdisagree.teledrive.core.telegram

/**
 * App-level Telegram API credentials, bundled so first launch goes straight to the QR sign-in.
 * One pair serves every user; per-user isolation comes from each user's own phone / QR sign-in,
 * never from these keys. Fill [API_ID] / [API_HASH] with the pair registered at my.telegram.org
 * before shipping; while they are empty [credentials] is null and onboarding falls back to the
 * manual API screen.
 */
object EmbeddedCredentials {
    const val API_ID: Int = 32007294
    const val API_HASH: String = "d7c3a38d5f87240018a7a5317e45c9f9"

    val credentials: TelegramCredentials? =
        if (API_ID > 0 && API_HASH.length >= 16) TelegramCredentials(API_ID, API_HASH) else null
}
