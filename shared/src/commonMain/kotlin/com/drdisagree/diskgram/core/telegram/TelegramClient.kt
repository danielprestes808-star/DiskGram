package com.drdisagree.diskgram.core.telegram

import com.drdisagree.diskgram.domain.model.Country
import com.drdisagree.diskgram.domain.model.LinkMetadata
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class LinkedSession(val id: Long, val current: Boolean, val model: String,
    val app: String, val lastActive: Long)

/** No TDLib types cross this boundary. */
interface TelegramClient {

    val authState: StateFlow<TelegramAuthState>

    val sessionRevoked: Flow<Unit>
    val connectionState: StateFlow<TelegramConnectionState>

    /** Safe to call repeatedly. */
    suspend fun start(credentials: TelegramCredentials)

    /** Scanning every chat is skipped once a name search finds all of [knownChatIds]. */
    suspend fun listStorageChannels(knownChatIds: List<Long> = emptyList()): List<StorageChannel>

    /** Validate a previously used drive against the current signed-in account. */
    suspend fun recoverDrive(chatId: Long): StorageChannel? =
        listStorageChannels(listOf(chatId)).singleOrNull { it.chatId == chatId }

    suspend fun permitsExplorer(chatId: Long): Boolean =
        conversationChoices().any { it.id == chatId && !it.protectedContent }
    suspend fun conversationChoices(): List<BackupChannel>
    suspend fun backupChannels(): List<BackupChannel> = conversationChoices().filter { it.supergroup }
    suspend fun renameTopic(chatId: Long, topicId: Long, title: String)
    suspend fun channelMediaPage(source: Long, cursor: Long): RemoteDocumentPage
    suspend fun linkedSessions(): List<LinkedSession>
    suspend fun unlinkSession(id: Long)
    suspend fun continuityDocuments(drive: Long): List<RemoteDocument>
    suspend fun backupMarkerExists(destination: Long, topic: Long, source: RemoteDocument, marker: String): Boolean
    suspend fun copyChannelMedia(source: RemoteDocument, destination: Long, topic: Long, marker: String)

    suspend fun createStorageChannel(label: String): StorageChannel

    /** Replaces a message's document in place, keeping its id and manifest. */
    suspend fun editDocument(
        chatId: Long,
        messageId: Long,
        localPath: String,
        caption: String
    ): RemoteDocument

    /** Link metadata fetched by Telegram, so the device never calls the site. */
    suspend fun linkPreview(url: String, withImage: Boolean): LinkMetadata?

    suspend fun renameStorageChannel(chatId: Long, label: String): String

    /** Deletes the channel and everything in it, for every member. */
    suspend fun deleteStorageChannel(chatId: Long)

    /** True when the chat is reachable, false when gone, null when unclear. */
    suspend fun chatExists(chatId: Long): Boolean?

    /**
     * Null when the channel has no picture; failures throw so callers can tell that apart from
     * unreachable.
     */
    suspend fun fetchChannelPhoto(chatId: Long): String?

    suspend fun setChannelPhoto(chatId: Long, path: String?): String?

    suspend fun countries(): List<Country>

    suspend fun detectedCountryCode(): String?

    suspend fun submitPhoneNumber(phoneNumber: String)

    suspend fun requestQrCodeAuthentication()

    /** TDLib offers no way back from QR login, so the client is closed and started again. */
    suspend fun restartAuthentication()

    suspend fun submitEmailAddress(email: String)

    suspend fun submitEmailCode(code: String)

    suspend fun submitCode(code: String)

    suspend fun submitPassword(password: String)

    suspend fun resendCode()

    suspend fun logout()

    suspend fun getCurrentUser(): TelegramUser

    suspend fun getLimits(): TelegramLimits

    suspend fun applyProxy(proxy: TelegramProxy?)

    suspend fun testProxy(proxy: TelegramProxy)

    suspend fun reconnect()

    /**
     * Requires the drive previously selected by the user.
     */
    suspend fun ensureStorageChat(knownChatId: Long?): Long

    /** Cancelling the collection aborts the upload and deletes the pending message. */
    fun uploadDocument(
        chatId: Long,
        topicId: Long? = null,
        localPath: String,
        fileName: String,
        mimeType: String,
        caption: String,
        thumbnailPath: String? = null
    ): Flow<TelegramUploadEvent>

    suspend fun createTopic(chatId: Long, name: String): Long?

    /**
     * Lista todos os tópicos (forum topics) de um supergrupo.
     * Retorna lista de [TopicInfo] com id e nome de cada tópico.
     */
    suspend fun listTopics(chatId: Long, enableForum: Boolean = false): List<TopicInfo>

    /**
     * Lista supergrupos existentes que o usuário criou e que podem ser usados como discos.
     * Somente supergrupos privados do proprietário são elegíveis.
     */
    suspend fun listPossibleDiscos(): List<StorageChannel>

    /** Telegram stores one copy server side, so this costs no upload bandwidth. */
    suspend fun copyDocument(
        chatId: Long,
        topicId: Long? = null,
        remoteFileId: String,
        fileName: String,
        mimeType: String,
        caption: String
    ): RemoteDocument

    /** Cancelling the collection cancels the download. */
    fun downloadDocument(remoteFileId: String): Flow<TelegramDownloadEvent>

    /** Telegram's own generated preview, for files with no local copy; null when there is none. */
    suspend fun fetchThumbnail(chatId: Long, messageId: Long): ByteArray?

    suspend fun resolveFile(remoteFileId: String): TelegramFileInfo

    suspend fun getFileInfo(fileId: Int): TelegramFileInfo

    /** Non-blocking; re-targets a download already in progress. */
    suspend fun requestFileRange(fileId: Int, offset: Long, limit: Long)

    suspend fun readFilePart(fileId: Int, offset: Long, count: Long): ByteArray

    suspend fun cancelFileDownload(fileId: Int)

    fun claimFile(fileId: Int) = Unit

    fun releaseFile(fileId: Int) = Unit

    fun isFileClaimed(fileId: Int): Boolean = false

    fun fileClaimCount(fileId: Int): Long = 0

    suspend fun clearDownloadedFiles()

    suspend fun deleteLocalCopy(remoteFileId: String)

    fun fileUpdates(fileId: Int): Flow<TelegramFileInfo>

    suspend fun fetchDocuments(chatId: Long, fromMessageId: Long, limit: Int): RemoteDocumentPage

    suspend fun getDocument(chatId: Long, messageId: Long): RemoteDocument?

    suspend fun editCaption(chatId: Long, messageId: Long, caption: String)

    suspend fun deleteMessages(chatId: Long, messageIds: List<Long>)

    /**
     * Leaves out this session's own sends, edits and deletions, unsent messages and cache-only
     * deletions.
     */
    fun messageChanges(chatId: Long): Flow<MessageChange>

    /** Telegram only pushes a channel's changes reliably while it is open. */
    suspend fun openChat(chatId: Long)

    suspend fun closeChat(chatId: Long)
}
