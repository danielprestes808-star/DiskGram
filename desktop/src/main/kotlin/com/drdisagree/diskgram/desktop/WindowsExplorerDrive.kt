package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.security.AppLockManager
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

internal data class MountState(val letter: String = "T", val mounted: Boolean = false,
    val automatic: Boolean = false, val message: String = "", val busy: Boolean = false)

internal class WindowsExplorerDrive(
    private val client: TelegramClient, private val settings: SettingsRepository, private val lock: AppLockManager,
    private val serverFactory: (ExplorerConversations, suspend () -> Boolean) -> ExplorerWebDav
) {
    private val prefs = Preferences.userRoot().node("DiskGram/explorer")
    private val mutex = Mutex()
    val state = MutableStateFlow(MountState())
    private var mountProcess: Process? = null
    private var server: ExplorerWebDav? = null
    private var identity: Pair<Long, Long>? = null
    val library = MutableStateFlow<ExplorerConversations?>(null)
    private suspend fun current(): Pair<Long, Long>? {
        if (client.authState.value != TelegramAuthState.Ready) return null
        val drive = settings.preferences.first().takeIf { it.onboardingComplete }?.storageChatId ?: return null
        return client.getCurrentUser().id to drive
    }
    private fun pref() = prefs.node(identity!!.let { "${it.first}/${it.second}" })
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(client.authState, settings.preferences.map { it.storageChatId to it.onboardingComplete }.distinctUntilChanged(),
                lock.locked) { auth, drive, locked -> !locked && auth == TelegramAuthState.Ready && drive.first != null && drive.second }
                .collect { available ->
                    val next = if (available) runCatching { current() }.getOrNull() else null
                    mutex.withLock {
                        if (identity == next) return@withLock
                        disconnect()
                        identity = next
                        library.value = next?.let { (account, drive) -> ExplorerConversations(client, account, drive) }
                        state.value = if (next == null) MountState() else MountState(pref().get("letter","T"), automatic = pref().getBoolean("auto",false))
                        if (next != null && state.value.automatic) connect()
                    }
                }
        }
        Runtime.getRuntime().addShutdownHook(Thread { runBlocking { mutex.withLock { disconnect() } } })
    }
    suspend fun configure(letter: String, auto: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (identity == null || !Regex("[D-Z]").matches(letter) ||
                (state.value.mounted && letter != state.value.letter)) return@withLock
            pref().put("letter", letter)
            pref().putBoolean("auto", auto)
            state.value = state.value.copy(letter = letter, automatic = auto)
        }
    }
    suspend fun toggle() = withContext(Dispatchers.IO) { mutex.withLock {
        if (server != null) disconnect() else connect()
    } }
    private fun net(vararg args: String): Pair<Int,String> {
        val process = ProcessBuilder(listOf("net.exe", "use") + args).redirectErrorStream(true).start()
        process.outputStream.close()
        if (!process.waitFor(25,TimeUnit.SECONDS)) {
            process.destroyForcibly()
            error("O Windows demorou para responder. Verifique o serviço WebClient.")
        }
        return process.exitValue() to process.inputStream.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
    }
    private suspend fun connect() {
        val binding = identity ?: return
        val letter = state.value.letter
        state.value = state.value.copy(busy = true, message = "")
        var web: ExplorerWebDav? = null
        try {
            check(!File("$letter:/").exists() && net("$letter:").first != 0) { "A unidade $letter: já está em uso." }
            val srv = serverFactory(requireNotNull(library.value)) { !lock.locked.value && current() == binding }
            web = srv
            srv.start()
            val bundled = System.getProperty("compose.application.resources.dir")?.let { File(it, "rclone/rclone.exe") }
            val winfsp = System.getenv("ProgramFiles(x86)")?.let { File(it, "WinFsp/bin/winfsp-x64.dll") }
            if (bundled?.isFile == true && winfsp?.isFile == true) {
                val builder = ProcessBuilder(bundled.path, "mount", "diskgram:", "$letter:", "--volname", "DiskGram",
                    "--config", "NUL", "--dir-cache-time", "10s", "--poll-interval", "0", "--no-modtime",
                    "--vfs-cache-mode", "off", "--file-perms", "0600", "--dir-perms", "0700", "--no-console")
                builder.environment().apply {
                    put("RCLONE_CONFIG_DISKGRAM_TYPE", "webdav")
                    put("RCLONE_CONFIG_DISKGRAM_URL", srv.url)
                    put("RCLONE_CONFIG_DISKGRAM_VENDOR", "other")
                }
                mountProcess = builder.redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start()
                val child = requireNotNull(mountProcess)
                var attempts = 0
                while (child.isAlive && !File("$letter:/").exists() && attempts++ < 50) delay(100)
                if (child.isAlive && File("$letter:/").exists()) {
                    server = srv
                    state.value = state.value.copy(mounted = true)
                    return
                }
                child.destroyForcibly().waitFor(5, TimeUnit.SECONDS)
                mountProcess = null
            }
            val (code, output) = net("$letter:", srv.unc, "/persistent:no")
            check(code == 0) { "O Windows recusou a montagem (código $code). Verifique o serviço WebClient. " + output.replace(srv.unc, "").take(180) }
            server = srv
            state.value = state.value.copy(mounted = true)
        } catch (e: Exception) {
            web?.close()
            state.value = state.value.copy(message = e.message.orEmpty())
        } finally { state.value = state.value.copy(busy = false) }
    }
    private fun disconnect() {
        val srv = server ?: return
        try {
            val drive = state.value.letter + ":"
            val child = mountProcess
            if (child != null) {
                child.destroy()
                if (!child.waitFor(5, TimeUnit.SECONDS)) child.destroyForcibly()
                mountProcess = null
            } else if (net(drive).second.contains(srv.unc, true)) net(drive, "/delete", "/y")
        } finally {
            srv.close()
            server = null
            state.value = state.value.copy(mounted = false, busy = false)
        }
    }
    fun open() { if (state.value.mounted) ProcessBuilder("explorer.exe", state.value.letter + ":/").start() }
}
