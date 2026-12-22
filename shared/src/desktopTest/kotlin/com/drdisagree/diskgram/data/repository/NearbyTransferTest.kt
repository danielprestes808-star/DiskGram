package com.drdisagree.diskgram.data.repository

import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class NearbyTransferTest {
    @Test(timeout = 20000) fun sendsMultipleFramesAndKeepsBothCopies() = runBlocking {
        val dir = Files.createTempDirectory("dg-nearby").toFile()
        try {
            val source = File(dir, "sample.jpg")
            val inbox = File(dir, "inbox")
            val host = InetAddress.getLoopbackAddress()
            val received = mutableListOf<File>()
            for (size in listOf(2100000, 0)) {
                source.writeBytes(ByteArray(size) { it.toByte() })
                NearbyTransfer().use { sender ->
                    val offer = sender.prepareAt(source, "pc", host)
                    assertFalse(offer.validFor("other", System.currentTimeMillis()))
                    assertFalse(offer.validFor("pc", offer.expires))
                    assertTrue(runCatching { offer.address() }.isFailure)
                    val sending = async(Dispatchers.IO) { sender.serve(source, offer) }
                    NearbyTransfer().use { receiver ->
                        val copy = receiver.receiveAt(offer, "pc", inbox, host)
                        assertArrayEquals(source.readBytes(), copy.readBytes())
                        received += copy
                    }
                    assertTrue(sending.await())
                }
            }
            assertEquals(2100000L, received.first().length())
            assertNotEquals(received.first(), received.last())
        } finally { dir.deleteRecursively() }
    }

    @Test fun rejectsInvalidDestinations() {
        fun offer(host: String, name: String) = NearbyOffer("pc", name, 10, host, 50123, 500,
            "a".repeat(44), "b".repeat(44))
        assertFalse(offer("192.168.0.5", "../secret").validFor("pc", 100))
        assertTrue(runCatching { offer("example.org", "file").address() }.isFailure)
        assertTrue(runCatching { offer("1.1.1.1", "file").address() }.isFailure)
        assertEquals("192.168.0.5", offer("192.168.0.5", "file").address().hostAddress)
    }
}
