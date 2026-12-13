package com.drdisagree.diskgram.core.telegram

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ChannelHistoryPagerTest {
    private fun media(id: Long) = RemoteDocument(10, id, "r$id", "u$id", "photo.jpg", "image/jpeg", 20, "", 1)

    @Test fun resumedPageRequestsBeforeInclusiveAnchor() = runBlocking {
        val step = 1L shl 20
        val page = channelMediaHistoryPage(100 * step,
            fetch = { from ->
                assertEquals(99 * step, from)
                listOf(99 * step, 80 * step)
            },
            messageId = { it }, document = ::media)
        assertEquals(listOf(99 * step, 80 * step), page.documents.map { it.messageId })
        assertEquals(80 * step, page.nextFromMessageId)
    }

    @Test fun textOnlyPageStillAdvancesAndPreservesHighWaterMark() = runBlocking {
        val page = channelMediaHistoryPage(0,
            fetch = { listOf(100L, 90L) }, messageId = { it }, document = { null })
        assertTrue(page.documents.isEmpty())
        assertEquals(90L, page.nextFromMessageId)
        assertEquals(100L, page.newestScannedId)
    }

    @Test fun beginningOfHistoryDoesNotRestartFromLatest() = runBlocking {
        val page = channelMediaHistoryPage<Long>(1L shl 20,
            fetch = { error("Must not restart at zero") }, messageId = { it }, document = ::media)
        assertTrue(page.documents.isEmpty())
        assertEquals(0L, page.nextFromMessageId)
    }
}
