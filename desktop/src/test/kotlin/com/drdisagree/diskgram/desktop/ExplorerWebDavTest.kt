package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.files.AppStoragePaths
import com.drdisagree.diskgram.core.crypto.StreamCrypto
import com.drdisagree.diskgram.core.media.MediaSourceFactory
import com.drdisagree.diskgram.core.telegram.*
import com.drdisagree.diskgram.domain.repository.FileRepository
import com.drdisagree.diskgram.domain.model.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import com.drdisagree.diskgram.core.security.AppLockManager
import java.io.File
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.drdisagree.diskgram.data.repository.ChannelBackups
import com.drdisagree.diskgram.data.repository.ChannelCatalog
import java.lang.reflect.Proxy
import java.net.URI
import java.net.http.*
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ExplorerWebDavTest {
    private inline fun <reified T> unused(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) {
        _, method, _ -> error("Unexpected call: ${method.name}")
    } as T

    @Test fun sharedLimitAccountsForConcurrentReadsAndWrites() {
        val limit = ExplorerBandwidth(2)
        assertEquals(0L, limit.reserve(1048576, 100))
        assertEquals(500000000L, limit.reserve(1048576, 100))
        assertEquals(0L, limit.reserve(32, 2000000000))
        assertEquals(0L, ExplorerBandwidth(0).reserve(1048576, 100))
    }

    @Test fun protectsLibraryAndServesRanges() = runBlocking {
        val dir = Files.createTempDirectory("diskgram-dav-test").toFile()
        val sample = File(dir,"movie.mp4").apply { writeText("abcdefghijkl") }
        val chat = BackupChannel(31, "Origem", false)
        val account = -System.nanoTime()
        var checks = 0
        val client = object : TelegramClient by unused() {
            override val authState = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Ready)
            override suspend fun getCurrentUser() = TelegramUser(account,"test","",null,"",false)
            override suspend fun conversationChoices() = listOf(chat)
            override suspend fun backupChannels() = listOf(chat)
            override suspend fun permitsExplorer(chatId: Long): Boolean { checks++; return true }
            override suspend fun channelMediaPage(source: Long, cursor: Long) =
                RemoteDocumentPage(listOf(RemoteDocument(31, 9, "remote", "unique", sample.name, "video/mp4",12,"",1)),0)
        }
        val settings = object : SettingsRepository by unused() {
            override val preferences = flowOf(UserPreferences(onboardingComplete = true, storageChatId = -1))
        }
        val prefs = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }
        val backups = ChannelBackups(client, ChannelCatalog(File(dir, "catalog.db")), settings, prefs)
        val library = ExplorerConversations(client, account, -1, backups)
        val rootFile = DriveFile("id", null, sample.name,12,"video/mp4",FileCategory.VIDEO,
            sample.path,null,null,null,null,null,BackupState.NONE,false,false,false,false,false,
            null,null,null,null,null,1,1,1)
        val files = object : FileRepository by unused() {
            override suspend fun getFile(id: String) = rootFile.takeIf { id == it.id }
            override fun observeFiles(spec: FileQuerySpec) = flowOf(listOf(rootFile))
            override fun observeFolders(parentId: String?, showHidden: Boolean, showArchived: Boolean,
                sortField: FileSortField, sortDirection: SortDirection,
                origin: com.drdisagree.diskgram.domain.model.FileOrigin?
            ) = flowOf(emptyList<DriveFolder>())
        }
        val storage = object : AppStoragePaths {
            override val filesDir = dir
            override val cacheDir = dir
            override val externalCacheDir: File? = null
            override val externalStorageRoot: File? = null
        }
        var accessible = true
        val media = MediaSourceFactory(client,StreamCrypto(),unused(),unused())
        val dav = ExplorerWebDav(files,unused(),unused(),media,storage,library) { accessible }
        val http = HttpClient.newHttpClient()
        fun request(path: String, method: String, vararg headers: String): HttpResponse<String> {
            val req = HttpRequest.newBuilder(URI(dav.url + path)).method(method,HttpRequest.BodyPublishers.noBody())
            if (headers.isNotEmpty()) req.headers(*headers)
            return http.send(req.build(),HttpResponse.BodyHandlers.ofString())
        }
        try {
            library.select(chat,true)
            assertTrue(backups.run(-1))
            dav.start()
            val before = checks
            val root = request("","PROPFIND","Depth","1")
            assertEquals(207,root.statusCode())
            assertTrue(root.body().contains("Conversas do Telegram"))
            val data = request("movie.mp4","GET","Range","bytes=3-6")
            assertEquals(206,data.statusCode()); assertEquals("defg",data.body())
            val snapshot = dav.snapshot(false)
            assertEquals(before, checks)
            assertEquals(1, snapshot.size)
            val endpoint = dav.projectionUrl.removePrefix(URI(dav.url).path)
            assertEquals("defg", request(endpoint + snapshot.single().key, "GET", "Range", "bytes=3-6").body())
            System.getenv("DISKGRAM_CLOUD_TEST")?.let { path ->
                val root = Files.createTempDirectory("diskgram-native-").toFile()
                CloudFolder(root, File(path), dav, "test").use { assertEquals(0, it.publish(snapshot)) }
                CloudFolder(root, File(path), dav, "test").use { folder ->
                    val movie = File(root, sample.name)
                    try {
                        assertEquals(0, folder.publish(snapshot))
                        assertEquals(sample.readText(), movie.readText())
                        val scope = digest("test" + root.canonicalPath.lowercase())
                        val picture = File(root,"preview.png")
                        try {
                            javax.imageio.ImageIO.write(java.awt.image.BufferedImage(256,256,1),"png",picture)
                            assertEquals(0, ProcessBuilder(path,"THUMB",scope,picture.path).start().waitFor())
                        } finally { picture.delete() }
                        assertEquals(0, ProcessBuilder(path,"PIN",scope,movie.path).start().waitFor())
                        assertEquals(8, ProcessBuilder(path,"FREE","0".repeat(64),movie.path).start().waitFor())
                        assertEquals(0, folder.publish(snapshot, "PIN"))
                        assertEquals(0, folder.publish(snapshot, "FREE"))
                        assertEquals(sample.readText(), movie.readText())
                    } finally {
                        movie.setWritable(true)
                        movie.delete()
                        folder.detachEmpty()
                    }
                }
                root.delete()
            }
            val origin = "Conversas%20do%20Telegram/Por%20conversa/Origem%20(31)/V%C3%ADdeos/"
            assertTrue(request(origin,"PROPFIND","Depth","1").body().contains("movie.mp4"))
            assertTrue(checks > before)
            assertEquals(200, request(origin+"31_9%20-%20movie.mp4","HEAD").statusCode())
            assertEquals(403,request(origin+"31_9%20-%20movie.mp4","DELETE").statusCode())
            assertEquals(403,request("Conversas%20do%20Telegram/Por%20tipo/V%C3%ADdeos/","DELETE").statusCode())
            dav.readOnly = true
            assertEquals(403,request("movie.mp4", "DELETE").statusCode())
            dav.readOnly = false
            library.select(chat,false)
            assertEquals(404,request(origin,"PROPFIND").statusCode())
            if (System.getenv("DISKGRAM_TEST_MOUNT") == "1") {
                val previousResources = System.getProperty("compose.application.resources.dir")
                System.getenv("DISKGRAM_CLOUD_TEST")?.let { System.setProperty("compose.application.resources.dir", File(it).parentFile.parent) }
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val drive = WindowsExplorerDrive(client, settings, AppLockManager(settings), backups) { chats, allowed ->
                    ExplorerWebDav(files,unused(),unused(),media,storage,chats,allowed)
                }
                try {
                    drive.start(scope)
                    withTimeout(5000) { drive.library.first { it != null } }
                    val letter = ('Z' downTo 'T').first { !File("$it:/").exists() }
                    drive.configure(letter.toString(),false)
                    drive.toggle()
                    assertTrue(drive.state.value.message,drive.state.value.mounted)
                    assertEquals(sample.readText(), File("$letter:/movie.mp4").readText())
                } finally {
                    if (drive.state.value.mounted) drive.toggle()
                    scope.cancel()
                    if (previousResources == null) System.clearProperty("compose.application.resources.dir")
                    else System.setProperty("compose.application.resources.dir", previousResources)
                }
            }
            accessible = false
            assertEquals(403,request("movie.mp4","GET").statusCode())
        } finally {
            dav.close(); library.select(chat,false)
            dir.deleteRecursively()
        }
    }
}
