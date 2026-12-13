package com.drdisagree.diskgram.core.telegram

/** [remoteFileId] can change between sessions; [uniqueFileId] is the stable remote identity. */
data class RemoteDocument(
    val chatId: Long,
    val messageId: Long,
    val remoteFileId: String,
    val uniqueFileId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val caption: String,
    val dateSeconds: Int,
    val miniThumbnail: ByteArray? = null,
    val forumTopicId: Long? = null,
    val videoNote: Boolean = false,
    val animation: Boolean = false,
    val duration: Int = 0, val height: Int = 0
) {
    override fun equals(other: Any?): Boolean =
        other is RemoteDocument && other.chatId == chatId && other.messageId == messageId

    override fun hashCode(): Int = 31 * chatId.hashCode() + messageId.hashCode()
}
