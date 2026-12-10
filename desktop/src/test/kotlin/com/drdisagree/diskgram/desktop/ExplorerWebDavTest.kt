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

    @Test fun protectsLibraryAndServesRanges() = runBlocking {
        val dir = Files.createTempDirectory("diskgram-dav-test").toFile()
        val sample = File(dir,"movie.mp4").apply { writeText("abcdefghijkl") }
        val chat = BackupChannel(31, "Origem", false)
        val account = -System.nanoTime()
        val client = object : TelegramClient by unused() {
            override val authState = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Ready)
            override suspend fun getCurrentUser() = TelegramUser(account,"test","",null,"",false)
            override suspend fun conversationChoices() = listOf(chat)
            override suspend fun fetchDocuments(chatId: Long, fromMessageId: Long, limit: Int) =
                RemoteDocumentPage(listOf(RemoteDocument(31, 9, "remote", "unique", sample.name, "video/mp4",12,"",1)),0)
        }
        val library = ExplorerConversations(client, -System.nanoTime(), -1)
        val rootFile = DriveFile("id", null, sample.name,12,"video/mp4",FileCategory.VIDEO,
            sample.path,null,null,null,null,null,BackupState.NONE,false,false,false,false,false,
            null,null,null,null,null,1,1,1)
        val files = object : FileRepository by unused() {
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
            dav.start()
            val root = request("","PROPFIND","Depth","1")
            assertEquals(207,root.statusCode())
            assertTrue(root.body().contains("Conversas do Telegram"))
            val data = request("movie.mp4","GET","Range","bytes=3-6")
            assertEquals(206,data.statusCode()); assertEquals("defg",data.body())
            val origin = "Conversas%20do%20Telegram/Origem%20(31)/VIDEO/"
            assertTrue(request(origin,"PROPFIND","Depth","1").body().contains("movie.mp4"))
            assertEquals(403,request(origin+"9%20-%20movie.mp4","DELETE").statusCode())
            library.select(chat,false)
            assertEquals(404,request(origin,"PROPFIND").statusCode())
            if (System.getenv("DISKGRAM_TEST_MOUNT") == "1") {
                val settings = object : SettingsRepository by unused() {
                    override val preferences = flowOf(UserPreferences(onboardingComplete = true, storageChatId = -1))
                }
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val drive = WindowsExplorerDrive(client, settings, AppLockManager(settings)) { chats, allowed ->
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
