package com.drdisagree.diskgram.desktop

import com.drdisagree.diskgram.core.update.UpdateInstaller
import com.drdisagree.diskgram.core.update.UpdateAsset
import com.drdisagree.diskgram.core.files.AppStoragePaths
import java.io.File

class WindowsUpdateInstaller(paths: AppStoragePaths) : UpdateInstaller {
    override val acceptedState = com.drdisagree.diskgram.core.update.UpdateProgress.INSTALL_ON_EXIT
    override val directory = File(paths.cacheDir, "updates")
    private val launcher get() = System.getProperty("jpackage.app-path")?.let(::File)
        ?.takeIf { it.isFile && it.name.equals("DiskGram.exe", true) }
    private data class Pending(val file: File, val asset: UpdateAsset, val manual: Boolean)
    @Volatile private var pending: Pending? = null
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
            pending?.let {
                command("Apply", it.file.path, it.asset.sha256, ProcessHandle.current().pid().toString())
                    .redirectErrorStream(true).redirectOutput(File(directory,"install.log")).start()
            }
        })
    }
    override fun install(file: File, asset: UpdateAsset, manual: Boolean): Boolean {
        pending = Pending(file, asset, manual)
        return true
    }
    override fun cancelAutomatic() { if (pending?.manual == false) pending = null }
}
