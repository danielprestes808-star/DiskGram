package com.drdisagree.diskgram.domain.repository

import com.drdisagree.diskgram.core.common.AppResult
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.core.telegram.TelegramConnectionState
import com.drdisagree.diskgram.core.telegram.TelegramCredentials
import com.drdisagree.diskgram.core.telegram.TelegramUser
import com.drdisagree.diskgram.domain.model.CountryList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface TelegramAuthRepository {

    val authState: StateFlow<TelegramAuthState>

    val sessionRevoked: Flow<Unit>

    val connectionState: StateFlow<TelegramConnectionState>

    fun hasCredentials(): Flow<Boolean>

    suspend fun configure(credentials: TelegramCredentials): AppResult<Unit>

    /**
     * Brings the client to a usable login state without user input: starts with the bundled
     * credentials when present, otherwise resumes stored credentials. [AppResult.Success] with
     * `true` means sign-in options are reachable now; `false` means no credentials at all and
     * the caller must collect some.
     */
    suspend fun start(): AppResult<Boolean>

    suspend fun startFromStoredCredentials(): AppResult<Boolean>

    suspend fun countries(): AppResult<CountryList>

    suspend fun submitPhoneNumber(phoneNumber: String): AppResult<Unit>

    suspend fun requestQrCodeAuthentication(): AppResult<Unit>

    suspend fun restartAuthentication(): AppResult<Unit>

    suspend fun submitEmailAddress(email: String): AppResult<Unit>

    suspend fun submitEmailCode(code: String): AppResult<Unit>

    suspend fun submitCode(code: String): AppResult<Unit>

    suspend fun submitPassword(password: String): AppResult<Unit>

    suspend fun resendCode(): AppResult<Unit>

    suspend fun logout(): AppResult<Unit>

    suspend fun getCurrentUser(): AppResult<TelegramUser>
}
