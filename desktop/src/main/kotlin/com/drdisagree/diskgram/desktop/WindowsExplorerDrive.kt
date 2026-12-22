package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.security.AppLockManager
import com.drdisagree.diskgram.core.telegram.TelegramAuthState
import com.drdisagree.diskgram.core.telegram.TelegramClient
import com.drdisagree.diskgram.data.repository.ChannelBackups
import com.drdisagree.diskgram.domain.repository.SettingsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

internal data class MountState(
    val letter: String = "T", val mounted: Boolean = false, val automatic: Boolean = false,
    val message: String = "", val busy: Boolean = false, val options: ExplorerSettings = ExplorerSettings(),
    val native: Boolean = false, val secondary: Boolean = false, val paused: Boolean = false,
    val backend: String = "", val stats: String = "", val activity: String = ""
)

internal class WindowsExplorerDrive(
    private val client: TelegramClient, private val settings: SettingsRepository, private val lock: AppLockManager,
    val backups: ChannelBackups,
    private val serverFactory: (ExplorerConversations, suspend () -> Boolean) -> ExplorerWebDav
) {
    private val profileSuffix = System.getProperty("diskgram.profile")?.let { "/profiles/account-$it" } ?: ""
    private val prefs = Preferences.userRoot().node("DiskGram/explorer$profileSuffix")
    private var menu: ExplorerMenu? = null
    private val mutex = Mutex()
    private val refreshMutex = Mutex()
    val state = MutableStateFlow(MountState())
    private var mountProcess: Process? = null
    private var mediaProcess: Process? = null
    @Volatile private var server: ExplorerWebDav? = null
    @Volatile private var cloud: CloudFolder? = null
    @Volatile private var identity: Pair<Long, Long>? = null
    private var requested = false
    @Volatile private var pauseRequested = false
    private var failures = 0
    private var retryAfter = 0L
    private var lastRefresh = 0L
    private val resources get() = File(System.getProperty("compose.application.resources.dir", ""))
    private val data get() = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "DiskGram/Explorer")
    private fun profile(binding: Pair<Long, Long>) = digest("${binding.first}/${binding.second}$profileSuffix").take(14)
    data class Review(val engine: FolderReplicator, val mode: LinkMode, val local: java.nio.file.Path)
    val reviews = MutableStateFlow<List<Review>>(emptyList())
    val duplicates = MutableStateFlow<List<String>>(emptyList())
    suspend fun review(item: Review, issue: LinkIssue? = null, useLocal: Boolean = false, version: LinkArchive? = null) = withContext(Dispatchers.IO) {
        if (!refreshMutex.tryLock()) return@withContext
        try {
            val srv = server ?: return@withContext
            if (item !in reviews.value || current() != identity || srv.paused) return@withContext
            state.update { it.copy(activity = "Verificando arquivos…") }
            val message = when {
                issue != null -> {
                    require(issue in item.engine.conflictsFound)
                    require(if (useLocal) item.mode != LinkMode.MIRROR else item.mode != LinkMode.BACKUP)
                    item.engine.resolve(issue,useLocal)
                    "Conflito resolvido. Atualize para verificar."
                }
                version != null -> {
                    require(version in item.engine.history)
                    val target = item.local.resolve("Restaurado-" + java.util.UUID.randomUUID().toString().take(8) + "-" + version.original.fileName)
                    java.nio.file.Files.copy(version.path,target)
                    "Cópia restaurada em $target"
                }
                else -> {
                    val groups = item.engine.duplicates(item.local)
                    if (server === srv) duplicates.value = groups.map { it.joinToString("\n") }
                    "${groups.size} grupos de duplicados"
                }
            }
            if (server === srv) state.update { it.copy(activity = message) }
        } catch (e: Exception) { state.update { it.copy(activity = "Atualize e tente novamente. " + e.message) } }
        finally { refreshMutex.unlock() }
    }
    val connectSession = MutableStateFlow<ExplorerConnect?>(null)
    suspend fun share(directory: File, lan: Boolean, receive: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            connectSession.value?.close()
            connectSession.value = null
            val binding = identity ?: return@withLock
            val srv = server ?: return@withLock
            try {
                check(current() == binding && !srv.paused)
                connectSession.value = ExplorerConnect(directory, lan, receive) {
                    server === srv && !srv.paused && current() == binding
                }
            } catch (e: Exception) { state.update { it.copy(message = e.message ?: "Falha no Connect") } }
        }
    }
    fun stopSharing() { connectSession.getAndUpdate { null }?.close() }

    val library = MutableStateFlow<ExplorerConversations?>(null)
    private suspend fun current(): Pair<Long, Long>? {
        if (lock.locked.value || client.authState.value != TelegramAuthState.Ready) return null
        val drive = settings.preferences.first().takeIf { it.onboardingComplete }?.storageChatId ?: return null
        return client.getCurrentUser().id to drive
    }
    private fun pref() = prefs.node(identity!!.let { "${it.first}/${it.second}" })

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(client.authState, settings.preferences.map { it.storageChatId to it.onboardingComplete }.distinctUntilChanged(),
                lock.locked) { _, _, _ -> Unit }.collect { reconcile() }
        }
        scope.launch {
            while (isActive) {
                delay(30_000)
                if (connectSession.value?.expired == true) stopSharing()
                reconcile()
                if (state.value.mounted && !state.value.paused && System.nanoTime() - lastRefresh > 120_000_000_000L)
                    refresh("LIST")
            }
        }
        scope.launch {
            state.map { it.mounted }.distinctUntilChanged().collect { if (it) refresh("LIST") }
        }
        Runtime.getRuntime().addShutdownHook(Thread { runBlocking { mutex.withLock { disconnect() } } })
    }

    private suspend fun reconcile() = mutex.withLock {
        val next = runCatching { current() }.getOrNull()
        if (identity != next) {
            disconnect()
            identity = next
            library.value = next?.let { (account, drive) -> ExplorerConversations(client, account, drive, backups) }
            state.value = if (next == null) MountState() else MountState(
                letter = pref().get("letter","T"), automatic = pref().getBoolean("auto",false),
                options = ExplorerSettings.load(pref(), profile(next)))
            requested = state.value.automatic
            pauseRequested = false
            retryAfter = 0L
            failures = 0
        }
        if (state.value.mounted && (mountProcess?.isAlive == false ||
            mountProcess == null && !File(state.value.letter + ":/").exists())) disconnect()
        if (next != null && requested && server == null && (retryAfter == 0L || System.nanoTime() >= retryAfter)) connect()
    }

    suspend fun configure(letter: String, auto: Boolean, options: ExplorerSettings = state.value.options) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (identity == null || state.value.mounted || !Regex("[D-Z]").matches(letter)) return@withLock
            try {
                require(options.mediaLetter != letter) { "Selecione duas letras diferentes." }
                require(options.links.none { it.mode != LinkMode.MIRROR } || !options.readOnly) { "Envios exigem permissão de escrita." }
                options.save(pref())
                pref().put("letter", letter)
                pref().putBoolean("auto", auto)
                state.value = state.value.copy(letter = letter, automatic = auto, options = options, message = "Configuração salva.")
            } catch (e: Exception) { state.update { it.copy(message = e.message ?: "Configuração inválida.") } }
        }
    }

    suspend fun toggle() = withContext(Dispatchers.IO) {
        mutex.withLock {
            requested = server == null
            if (requested) connect() else disconnect()
            if (server == null) requested = requested && state.value.automatic
        }
    }

    fun pause() {
        val srv = server ?: return
        srv.paused = !srv.paused
        pauseRequested = srv.paused
        if (pauseRequested) stopSharing()
        state.update { it.copy(paused = srv.paused) }
    }

    private fun net(vararg args: String): Pair<Int,String> {
        val process = ProcessBuilder(listOf("net.exe", "use") + args).redirectErrorStream(true).start()
        process.outputStream.close()
        if (!process.waitFor(25,TimeUnit.SECONDS)) {
            process.destroyForcibly()
            error("O Windows demorou para responder. Verifique o serviço WebClient.")
        }
        return process.exitValue() to process.inputStream.bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
    }

    private suspend fun mount(srv: ExplorerWebDav, binding: Pair<Long,Long>, letter: String, media: Boolean): Process? {
        val cfg = state.value.options
        val exe = File(resources, "rclone/rclone.exe")
        val driver = System.getenv("ProgramFiles(x86)")?.let { File(it, "WinFsp/bin/winfsp-x64.dll") }
        if (!exe.isFile || driver?.isFile != true) return null
        val target = if (media) "diskgram:" + (srv.libraryName() ?: return null) else "diskgram:"
        val args = mutableListOf(exe.path, "mount", target, "$letter:", "--volname",
            if (media) "DiskGram Mídias" else cfg.label, "--config", "NUL", "--dir-cache-time", "15s",
            "--poll-interval", "0", "--no-modtime", "--file-perms", "0600", "--dir-perms", "0700", "--no-console")
        if (cfg.bandwidth > 0) args += listOf("--bwlimit", "${cfg.bandwidth}M")
        if (media || cfg.readOnly) args += "--read-only"
        if ((media || cfg.readOnly) && cfg.cacheGB > 0) {
            val cache = File(data, "cache/${profile(binding)}/$letter")
            args += listOf("--cache-dir", cache.path, "--vfs-cache-mode", "full", "--vfs-cache-max-size",
                "${cfg.cacheGB}G", "--vfs-cache-max-age", "${cfg.cacheDays * 24}h", "--vfs-read-ahead", "4M")
        } else args += listOf("--vfs-cache-mode","off")
        val child = ProcessBuilder(args).apply {
            environment().apply {
                put("RCLONE_CONFIG_DISKGRAM_TYPE", "webdav")
                put("RCLONE_CONFIG_DISKGRAM_URL", srv.url)
                put("RCLONE_CONFIG_DISKGRAM_VENDOR", "other")
            }
        }.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            repeat(100) {
                if (!child.isAlive) return null
                if (File("$letter:/").exists()) return child
                delay(100)
            }
        } catch (e: Exception) { child.destroyForcibly(); throw e }
        child.destroyForcibly().waitFor(5, TimeUnit.SECONDS)
        return null
    }

    private suspend fun connect() {
        val binding = identity ?: return
        val s = state.value
        val cfg = s.options
        state.value = s.copy(busy = true, message = "")
        try {
            val letter = s.letter
            check(!File("$letter:/").exists() && net("$letter:").first != 0) { "A unidade $letter: já está em uso." }
            val lib = requireNotNull(library.value)
            lib.filter = cfg.filter
            val srv = serverFactory(lib) { current() == binding }
            server = srv
            srv.bandwidth = ExplorerBandwidth(cfg.bandwidth)
            srv.readOnly = cfg.readOnly
            srv.paused = pauseRequested
            srv.start()
            mountProcess = mount(srv, binding, letter, false)
            if (mountProcess == null) {
                val code = net("$letter:", srv.unc, "/persistent:no").first
                check(code == 0) { "Falha de montagem ($code). Confira WinFsp ou o serviço WebClient." }
            }
            val warnings = mutableListOf<String>()
            val second = cfg.mediaLetter
            if (second.isNotEmpty()) {
                if (!File("$second:/").exists() && net("$second:").first != 0) {
                    mediaProcess = runCatching { mount(srv, binding, second, true) }.getOrNull()
                }
                if (mediaProcess == null) warnings += "Mídias sem letra. Verifique WinFsp, a letra e as fontes."
            }
            if (cfg.nativeFolder) {
                try { cloud = CloudFolder(File(cfg.root), File(resources, "cloud/DiskGramCloud.exe"), srv, profile(binding)) }
                catch (e: Exception) { warnings += e.message.orEmpty() }
            }
            if (cloud != null && cfg.shellMenu) runCatching {
                menu = ExplorerMenu(File(cfg.root), File(resources,"cloud/DiskGramCloud.exe"), profile(binding))
                menu!!.install(cfg.continuous)
            }.onFailure { warnings += "Falha ao ativar menu do Explorador." }
            if (cloud != null && cfg.shortcut) runCatching {
                val cmd = "(New-Object -ComObject Shell.Application).Namespace(\$env:DG_ROOT).Self.InvokeVerb('pintohome')"
                ProcessBuilder("powershell.exe","-NoProfile","-NonInteractive","-WindowStyle","Hidden","-Command",cmd)
                    .apply { environment()["DG_ROOT"] = cfg.root }.start()
            }.onFailure { warnings += "Não foi possível fixar a pasta." }
            failures = 0
            retryAfter = 0L
            state.update { it.copy(mounted = true, paused = pauseRequested, native = cloud != null, secondary = mediaProcess != null,
                backend = if (mountProcess != null) "WinFsp" else "WebClient", message = warnings.joinToString("\n")) }
        } catch (e: Exception) {
            disconnect()
            val seconds = (30L shl failures.coerceAtMost(4)).coerceAtMost(300)
            failures++
            retryAfter = System.nanoTime() + seconds * 1_000_000_000L
            val retry = if (requested && s.automatic) " Nova tentativa em cerca de $seconds s." else ""
            state.update { it.copy(message = (e.message ?: "Falha ao montar a unidade.") + retry) }
        } finally { state.update { it.copy(busy = false) } }
    }

    suspend fun refresh(action: String = "LIST") = withContext(Dispatchers.IO) {
        if (!refreshMutex.tryLock()) return@withContext
        try {
            val srv = server ?: return@withContext
            val binding = identity ?: return@withContext
            val currentState = state.value
            if (!currentState.mounted || currentState.paused) return@withContext
            val cfg = currentState.options
            lastRefresh = System.nanoTime()
            state.update { it.copy(activity = "Atualizando biblioteca…") }
            val view = library.value?.index() ?: return@withContext
            val summary = "${view.titles.size} conversas · ${view.items.size} mídias · ${view.bytes / 1048576} MB"
            if (server !== srv) return@withContext
            state.update { it.copy(stats = summary) }
            val notices = mutableListOf<String>()
            val folder = cloud
            if (folder != null) {
                val entries = srv.snapshot(true)
                check(server === srv && current() == binding)
                val mode = if (action == "LIST" && cfg.continuous) "PIN" else action
                var skipped = 0
                var processed = 0
                for (batch in entries.chunked(if (mode == "PIN") 1 else 256)) {
                    if (server !== srv || srv.paused || lock.locked.value) return@withContext
                    if (mode == "PIN") state.update { it.copy(activity = "Offline · $processed/${entries.size} · ${batch.first().path}") }
                    skipped += folder.publish(batch, mode)
                    processed += batch.size
                }
                notices += "${entries.size - skipped} arquivos · $skipped conflitos ou erros"
            }
            if (action == "LIST" && cfg.inWindow(java.time.LocalTime.now().hour)) {
                val reports = mutableListOf<Review>()
                for (link in cfg.links) {
                    if (server !== srv || srv.paused || current() != binding) return@withContext
                    val local = File(link.local).canonicalFile
                    check(local.isDirectory && local.parentFile != null && safeSegment(link.remote))
                    val volume = File(currentState.letter + ":/").canonicalFile
                    check(!local.toPath().startsWith(volume.toPath()))
                    check(cfg.mediaLetter.isEmpty() || !local.path.startsWith(cfg.mediaLetter + ":", true))
                    if (cfg.nativeFolder) {
                        val native = File(cfg.root).canonicalFile.toPath()
                        check(!local.toPath().startsWith(native) && !native.startsWith(local.toPath())) {
                            "Escolha um vínculo fora da pasta nativa e de suas pastas superiores."
                        }
                    }
                    val root = File(volume, link.remote)
                    if (!root.exists() && link.mode != LinkMode.MIRROR) check(root.mkdir())
                    check(root.isDirectory) { "Pasta remota indisponível: ${link.remote}" }
                    val name = digest("${profile(binding)}/${link.local}/${link.remote}")
                    val sync = FolderReplicator(File(data, "links/$name.properties"))
                    val result = sync.sync(local.toPath(), root.toPath(), link.mode) {
                        server === srv && !srv.paused && current() == binding
                    }
                    reports += Review(sync,link.mode,local.toPath())
                    notices += "${link.remote} · ↑ ${result.sent} ↓ ${result.received} · ${result.conflicts} conflitos"
                }
                if (server === srv) reviews.value = reports
            }
            if (server === srv) state.update { it.copy(activity = notices.joinToString("\n")) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { state.update { it.copy(activity = e.message ?: "Falha ao atualizar a unidade.") } }
        finally { refreshMutex.unlock() }
    }

    private fun disconnect() {
        val srv = server ?: return
        server = null
        reviews.value = emptyList()
        duplicates.value = emptyList()
        stopSharing()
        try {
            runCatching { menu?.close() }
            menu = null
            runCatching { cloud?.close() }
            cloud = null
            val drive = state.value.letter + ":"
            if (mountProcess == null) runCatching {
                if (net(drive).second.contains(srv.unc, true)) net(drive, "/delete", "/y")
            }
            listOfNotNull(mediaProcess, mountProcess).forEach { child ->
                child.destroy()
                if (!child.waitFor(5, TimeUnit.SECONDS)) child.destroyForcibly()
            }
            mediaProcess = null
            mountProcess = null
        } finally {
            srv.close()
            state.update { it.copy(mounted = false, native = false, secondary = false, busy = false, paused = false,
                message = "", activity = "", stats = "", backend = "") }
        }
    }
    fun open(native: Boolean = false) {
        val s = state.value
        if (s.mounted) ProcessBuilder("explorer.exe", if (native && s.native) s.options.root else s.letter + ":/").start()
    }
}
