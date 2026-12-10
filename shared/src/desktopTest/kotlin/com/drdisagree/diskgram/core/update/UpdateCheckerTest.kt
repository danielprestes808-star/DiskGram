package com.drdisagree.diskgram.core.update

import java.io.File
import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking

class UpdateCheckerTest {
    private val url = "${AppLinks.RELEASES}/download/v1.10.0/DiskGram-1.10.0.msi"
    private val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val payload = """{"tag_name":"v1.10.0","html_url":"","assets":[{"name":"DiskGram-1.10.0.msi","browser_download_url":"$url","size":3,"digest":"sha256:$sha"}]}"""

    @Test fun selectsOnlyNewStableReleasesAndTrustedAssets() {
        val checker = UpdateChecker("1.9.9")
        assertEquals(1, checker.parseRelease(payload)!!.assets.size)
        assertNull(UpdateChecker("1.10.0").parseRelease(payload))
        assertNull(checker.parseRelease(payload.replace("v1.10.0","v1.10.0-beta")))
        assertNull(checker.parseRelease(payload.replace("{\"tag_name", "{\"prerelease\":true,\"tag_name")))
        assertTrue(checker.parseRelease(payload.replace(url, "https://example.org/a.msi"))!!.assets.isEmpty())
        assertTrue(checker.parseRelease(payload.replace("sha256:", "md5:"))!!.assets.isEmpty())
    }

    @Test fun verifiesCachedBytesBeforeHandingOffAnUpdate() = runBlocking {
        val dir = java.nio.file.Files.createTempDirectory("diskgram-update-test").toFile()
        val cached = File(dir,"DiskGram-1.10.0.msi")
        val target = object : UpdateInstaller {
            override val directory = dir
            override fun names(version: String) = listOf("DiskGram-$version.msi")
            var calls = 0
            override fun install(file: File, asset: UpdateAsset, manual: Boolean): Boolean {
                assertEquals(cached,file)
                calls++
                return true
            }
        }
        try {
            val checker = UpdateChecker("1.9.9", target)
            val release = checker.parseRelease(payload)!!
            cached.writeText("bad")
            assertFalse(matchesAsset(cached,release.assets.single()))
            cached.writeText("abc")
            assertTrue(checker.install(release,false))
            assertFalse(checker.install(release,false) { false })
            assertEquals(1,target.calls)
        } finally { cached.delete(); dir.delete() }
    }
}
