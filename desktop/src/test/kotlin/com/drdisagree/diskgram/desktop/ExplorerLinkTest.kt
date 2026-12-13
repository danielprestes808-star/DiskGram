package com.drdisagree.diskgram.desktop

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.Test

class ExplorerLinkTest {
    @Test fun overnight() {
        val settings = ExplorerSettings(startHour = 22, endHour = 6)
        assertEquals((0..5).toList() + listOf(22,23), (0..23).filter(settings::inWindow))
    }

    @Test fun protectBothCopies() = runBlocking {
        val dir = Files.createTempDirectory("dg-link").toFile()
        try {
            val a = dir.resolve("a").apply { mkdir() }
            val b = dir.resolve("b").apply { mkdir() }
            val sync = FolderReplicator(dir.resolve("journal"))
            suspend fun runLink(mode: LinkMode) = sync.sync(a.toPath(), b.toPath(), mode) { true }
            a.resolve("file").writeText("first")
            b.resolve("other").writeText("remote")
            assertEquals(LinkResult(1,0,0), runLink(LinkMode.BACKUP))
            assertFalse(a.resolve("other").exists())
            assertEquals(LinkResult(0,1,0), runLink(LinkMode.MIRROR))
            a.resolve("file").writeText("updated")
            assertEquals(LinkResult(1,0,0), runLink(LinkMode.BOTH))
            assertEquals("first", b.listFiles()!!.single { it.name.startsWith(".dg-previous-") }.readText())
            a.resolve("file").writeText("local")
            b.resolve("file").writeText("different")
            a.resolve("other").delete()
            assertEquals(LinkResult(0,1,1), runLink(LinkMode.BOTH))
            assertEquals("local", a.resolve("file").readText())
            assertEquals("different", b.resolve("file").readText())
            assertEquals("remote", a.resolve("other").readText())
        } finally { dir.deleteRecursively() }
    }
}
