package com.drdisagree.diskgram.desktop

import org.junit.Test
import java.net.URI
import java.net.http.*
import java.nio.file.Files
import okhttp3.tls.HandshakeCertificates
import kotlin.test.*

class ExplorerConnectTest {
    @Test fun localSession() {
        val dir = Files.createTempDirectory("dg-web").toFile()
        try {
            dir.resolve("sample.mp4").writeText("abcdef")
            dir.resolve("other").mkdir()
            dir.resolve("other/secret").writeText("private")
            var active = true
            ExplorerConnect(dir,false,true,dir) { active }.use { s ->
                val tls = HandshakeCertificates.Builder().addTrustedCertificate(s.cert.certificate).build()
                val client = HttpClient.newBuilder().sslContext(tls.sslContext()).build()
                fun get(path:String,body:String?=null):HttpResponse<String> {
                    val req = HttpRequest.newBuilder(URI(s.url).resolve(path))
                    if(body!=null) req.header("X-Name","test.txt").header("X-DiskGram","1").POST(HttpRequest.BodyPublishers.ofString(body))
                    if(path=="file/0") req.header("Range","bytes=1-3")
                    return client.send(req.build(),HttpResponse.BodyHandlers.ofString())
                }
                assertEquals(403,get("/").statusCode())
                val page = get("").body()
                assertFalse(page.contains("secret"))
                assertTrue(page.contains("DiskGram Web"))
                assertTrue(page.contains("data-size='6'"))
                assertTrue(page.contains("id=pick multiple"))
                assertEquals("bcd",get("file/0").body())
                assertEquals("11",get("time/0?11","").body())
                assertEquals("11",get("time/0").body())
                assertEquals(200,get("send","content").statusCode())
                assertEquals("content",s.inbox.listFiles()!!.single().readText())
                active=false
                assertEquals(403,get("file/0").statusCode())
            }
        } finally { dir.deleteRecursively() }
    }
}
