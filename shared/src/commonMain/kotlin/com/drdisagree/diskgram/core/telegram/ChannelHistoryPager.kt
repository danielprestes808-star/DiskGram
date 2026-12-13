package com.drdisagree.diskgram.core.telegram

/**
 * GetChatHistory includes its anchor and may return fewer messages than requested.
 * Ask strictly before the checkpoint, otherwise an anchor-only response looks like
 * the end of history after filtering and permanently skips older media.
 * Keep the cursor from all messages, including text-only pages.
 */
suspend fun <T> channelMediaHistoryPage(
    cursor: Long,
    fetch: suspend (Long) -> List<T>,
    messageId: (T) -> Long,
    document: (T) -> RemoteDocument?
): RemoteDocumentPage {
    require(cursor >= 0)
    // TDLib stores server message IDs shifted left by 20 bits. Round down
    // to the last server ID strictly below the saved message.
    val from = if (cursor == 0L) 0L else ((cursor - 1) shr 20) shl 20
    if (cursor != 0L && from == 0L) return RemoteDocumentPage(emptyList(), 0)
    val messages = fetch(from).filter { cursor == 0L || messageId(it) < cursor }
    return RemoteDocumentPage(
        documents = messages.mapNotNull(document),
        nextFromMessageId = messages.minOfOrNull(messageId) ?: 0,
        newestScannedId = messages.maxOfOrNull(messageId) ?: 0
    )
}
