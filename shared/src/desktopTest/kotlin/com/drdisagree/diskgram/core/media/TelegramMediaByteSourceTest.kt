package com.drdisagree.diskgram.core.media

import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.core.telegram.TelegramFileInfo
import com.drdisagree.diskgram.testing.unused
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TelegramMediaByteSourceTest {
    private class Client : TelegramClient by unused() {
        var claims = 0
        var cancellations = 0
        var offset = 0L
        override fun claimFile(fileId: Int) { claims++ }
        override fun releaseFile(fileId: Int) { claims-- }
        override fun isFileClaimed(fileId: Int) = claims > 0
        override suspend fun cancelFileDownload(fileId: Int) { cancellations++ }
        override suspend fun resolveFile(remoteFileId: String) =
            TelegramFileInfo(1, 0, null, false, false, 0, 0)
        override suspend fun getFileInfo(fileId: Int) =
            TelegramFileInfo(1, 12, null, false, true, offset, 3)
        override suspend fun requestFileRange(fileId: Int, offset: Long, limit: Long) {
            this.offset = offset
        }
        override suspend fun readFilePart(fileId: Int, offset: Long, count: Long) =
            ByteArray(count.toInt()) { (offset + it).toByte() }
    }

    @Test fun unknownSizePartialReadsAndSeeks() = runBlocking {
        val source = TelegramMediaByteSource(Client(), "remote")
        assertEquals(12L, source.size())
        assertArrayEquals(byteArrayOf(9, 10, 11), source.read(9, 512))
        assertArrayEquals(byteArrayOf(0, 1, 2, 3, 4), source.readFully(0, 5))
        assertEquals(0, source.read(12, 1).size)
        source.close()
    }

    @Test fun closeAndReopenWithAnotherReader() = runBlocking {
        val client = Client()
        val first = TelegramMediaByteSource(client, "remote")
        val second = TelegramMediaByteSource(client, "remote")
        first.size()
        second.size()
        first.close()
        first.close()
        assertEquals(0, client.cancellations)
        first.size()
        second.close()
        assertEquals(1, client.claims)
        first.close()
        assertEquals(1, client.cancellations)
    }
}
