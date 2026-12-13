package com.drdisagree.diskgram.desktop

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal fun digest(value: String): String =
    java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))

internal fun safeSegment(name: String): Boolean =
    name.isNotBlank() && name.length <= 240 && !name.endsWith('.') && !name.endsWith(' ') &&
        !name.any { it.code < 32 || it in "\\/:*?\"<>|" } &&
        !Regex("(?i)^(CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9])$").matches(name.substringBefore('.').trim())

internal data class CloudItem(val key: String, val path: String, val size: Long, val modified: Long, val media: Boolean)

internal class CloudFolder(val directory: File, executable: File, server: ExplorerWebDav, scope: String) : AutoCloseable {
    private val process: Process
    private val input: java.io.BufferedWriter
    private val output: java.io.BufferedReader
    val alive get() = process.isAlive

    init {
        check(executable.isFile) { "DiskGramCloud.exe ausente. Reinstale o aplicativo." }
        Files.createDirectories(directory.toPath())
        check(Files.getFileStore(directory.toPath()).type().equals("NTFS", true)) { "Escolha uma pasta em uma unidade NTFS." }
        process = ProcessBuilder(executable.path, directory.absolutePath).start()
        input = process.outputStream.bufferedWriter()
        output = process.inputStream.bufferedReader()
        try {
            input.write(digest(scope + directory.canonicalPath.lowercase()) + " " + server.port + " " + server.projectionUrl + "\n")
            input.flush()
            val result = output.readLine()
            check(result == "READY") { "Windows recusou a pasta ($result). Use uma pasta vazia fora de outras nuvens." }
        } catch (e: Exception) {
            process.destroyForcibly()
            throw e
        }
    }

    private val lock = java.util.concurrent.locks.ReentrantLock()

    fun publish(items: List<CloudItem>, action: String = "LIST"): Int {
        lock.lock()
        try { return send(items, action) } finally { lock.unlock() }
    }

    private fun send(items: List<CloudItem>, action: String = "LIST"): Int {
        require(action in setOf("LIST", "PIN", "FREE"))
        input.write("$action\n")
        for (entry in items) {
            require(entry.path.split('/').all(::safeSegment))
            input.write("${entry.key} ${entry.size} ${entry.modified} ${entry.path}\n")
        }
        input.write("END\n")
        input.flush()
        val reply = output.readLine() ?: error("O provedor do Windows foi interrompido.")
        check(reply.startsWith("DONE "))
        return reply.substringAfter(' ').toInt()
    }

    fun detachEmpty() {
        check(directory.list()?.isEmpty() == true)
        input.write("DETACH\n")
        input.flush()
        check(process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0)
    }

    override fun close() {
        if (process.isAlive) {
            if (lock.tryLock()) {
                try { runCatching { input.write("QUIT\n"); input.flush() } } finally { lock.unlock() }
            } else process.destroyForcibly()
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly()
        }
        runCatching { input.close() }
        output.close()
    }
}
