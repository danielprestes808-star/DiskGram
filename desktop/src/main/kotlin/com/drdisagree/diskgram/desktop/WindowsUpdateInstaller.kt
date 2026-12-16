package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.update.UpdateInstaller
import com.drdisagree.diskgram.core.update.UpdateAsset
import com.drdisagree.diskgram.core.files.AppStoragePaths
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class WindowsUpdateInstaller(paths: AppStoragePaths) : UpdateInstaller {
    override val acceptedState = com.drdisagree.diskgram.core.update.UpdateProgress.INSTALL_ON_EXIT
    override val directory = File(paths.cacheDir, "updates")
    private val launcher get() = System.getProperty("jpackage.app-path")?.let(::File)
        ?.takeIf { it.isFile && it.name.equals("DiskGram.exe", true) }
    private data class Pending(val file: File, val asset: UpdateAsset, val manual: Boolean)
    private val pending = MutableStateFlow<Pending?>(null)
    private val prepared = MutableStateFlow<String?>(null)
    val ready = prepared.asStateFlow()
    private val restarting = MutableStateFlow(false)
    val exitRequested = restarting.asStateFlow()
    private val script get() = File(directory, "apply-windows-update.ps1")
    private fun command(mode: String, vararg args: String): ProcessBuilder {
        val shell = File(requireNotNull(System.getenv("SystemRoot")), "System32/WindowsPowerShell/v1.0/powershell.exe")
        return ProcessBuilder(listOf(shell.path, "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
            "-File", script.path, mode, requireNotNull(launcher).path) + args)
    }
    override fun names(version: String): List<String> {
        if (launcher == null) return emptyList()
        directory.mkdirs()
        requireNotNull(javaClass.getResourceAsStream("/diskgram-update.ps1")).use { input ->
            script.outputStream().use { input.copyTo(it) }
        }
        val detect = command("Detect").start()
        val mode = detect.inputStream.bufferedReader().use { it.readText().trim() }
        check(detect.waitFor() == 0)
        return when (mode) {
            "msi" -> listOf("DiskGram-$version.msi")
            "portable" -> listOf("DiskGram-$version-portable.zip", "DiskGram-portable-windows-x64.zip")
            else -> emptyList()
        }
    }
    init {
        Runtime.getRuntime().addShutdownHook(Thread {
            synchronized(this) { pending.value }?.let {
                command("Apply", it.file.path, it.asset.sha256, ProcessHandle.current().pid().toString())
                    .redirectErrorStream(true).redirectOutput(File(directory,"install.log")).start()
            }
        })
    }
    @Synchronized
    override fun install(file: File, asset: UpdateAsset, manual: Boolean): Boolean {
        if (restarting.value) return false
        pending.value = Pending(file, asset, manual)
        prepared.value = asset.name.removePrefix("DiskGram-").removeSuffix(".msi").removeSuffix("-portable.zip")
        return true
    }

    // Start the helper before closing. An unavailable package or blocked script leaves the app open.
    @Synchronized
    internal fun requestRestart(): Boolean {
        val update = pending.value ?: return false
        if (!update.file.isFile || update.file.length() != update.asset.size) return false
        val profile = System.getProperty("diskgram.profile") ?: "."
        val signal = File(directory, "ready-${java.util.UUID.randomUUID()}")
        val process = command("Restart", update.file.path, update.asset.sha256,
            ProcessHandle.current().pid().toString(), profile, signal.path)
            .redirectErrorStream(true).redirectOutput(File(directory, "install.log")).start()
        try {
            repeat(300) {
                if (!process.isAlive) return false
                if (signal.isFile) {
                    pending.value = null
                    restarting.value = true
                    return true
                }
                Thread.sleep(100)
            }
            return false
        } finally {
            if (!restarting.value && process.isAlive) process.destroy()
            signal.delete()
        }
    }

    @Synchronized
    override fun cancelAutomatic() {
        if (pending.value?.manual == false) {
            pending.value = null
            prepared.value = null
        }
    }
}
