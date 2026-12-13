package com.drdisagree.diskgram.core.telegram

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ChannelHistoryPagerTest {
    private fun media(id: Long) = RemoteDocument(10, id, "r$id", "u$id", "photo.jpg", "image/jpeg", 20, "", 1)

    @Test fun resumedPageRequestsBeforeInclusiveAnchor() = runBlocking {
        val page = channelMediaHistoryPage(100,
            fetch = { from -> if (from == 100L) listOf(100L) else listOf(90L, 80L) },
            messageId = { it }, document = ::media)
        assertEquals(listOf(90L, 80L), page.documents.map { it.messageId })
        assertEquals(80L, page.nextFromMessageId)
    }

    @Test fun textOnlyPageStillAdvancesAndPreservesHighWaterMark() = runBlocking {
        val page = channelMediaHistoryPage(0,
            fetch = { listOf(100L, 90L) }, messageId = { it }, document = { null })
        assertTrue(page.documents.isEmpty())
        assertEquals(90L, page.nextFromMessageId)
        assertEquals(100L, page.newestScannedId)
    }

    @Test fun beginningOfHistoryDoesNotRestartFromLatest() = runBlocking {
        val page = channelMediaHistoryPage<Long>(1,
            fetch = { error("Must not restart at zero") }, messageId = { it }, document = ::media)
        assertTrue(page.documents.isEmpty())
        assertEquals(0L, page.nextFromMessageId)
    }
}
