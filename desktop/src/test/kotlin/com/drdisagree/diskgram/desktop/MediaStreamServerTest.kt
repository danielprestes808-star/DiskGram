package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.media.MediaByteSource
import com.drdisagree.diskgram.desktop.media.MediaStreamServer
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class MediaStreamServerTest {
    @Test fun metadataSeekAndEndOfFile() {
        val server = MediaStreamServer()
        try {
            val url = URL(server.serve("Vídeo 1.mp4", "video/mp4") {
                object : MediaByteSource {
                    override suspend fun size() = 20L
                    override suspend fun read(position: Long, count: Int) =
                        ByteArray(minOf(count, 3)) { (position + it).toByte() }
                    override fun close() = Unit
                }
            })
            fun request(range: String? = null) = (url.openConnection() as HttpURLConnection).apply {
                readTimeout = 5000
                if (range != null) setRequestProperty("Range", "bytes=$range")
                else requestMethod = "HEAD"
            }
            assertEquals(20L, request().contentLengthLong)
            val tail = request("-5")
            assertEquals(206, tail.responseCode)
            assertArrayEquals(byteArrayOf(15, 16, 17, 18, 19), tail.inputStream.use { it.readBytes() })
            assertArrayEquals(byteArrayOf(2, 3), request("2-3").inputStream.use { it.readBytes() })
            assertEquals(416, request("20-").responseCode)
        } finally {
            server.stop()
        }
    }
}
