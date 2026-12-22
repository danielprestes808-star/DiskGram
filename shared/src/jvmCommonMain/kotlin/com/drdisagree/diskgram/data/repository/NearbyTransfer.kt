package com.drdisagree.diskgram.data.repository

import com.drdisagree.diskgram.core.crypto.StreamCrypto
import java.io.*
import java.net.*
import java.nio.file.Files
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.Serializable

private const val OFFER_MS = 300_000L
private const val MAX_BYTES = 4L * 1024 * 1024 * 1024
private fun secret() = Base64.getEncoder().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
private fun decode(value: String) = Base64.getDecoder().decode(value).also { require(it.size == 32) }

@Serializable
class NearbyOffer(
    val target: String, val name: String, val size: Long, val host: String, val port: Int,
    val expires: Long, internal val token: String, internal val key: String
) {
    fun validFor(device: String, now: Long) = target == device && expires - now in 1..OFFER_MS &&
        size in 0..MAX_BYTES && port in 1024..65535 && name.length in 1..240 &&
        name != "." && name != ".." && name.none { it.isISOControl() || it in "/\\:*?\"<>|" } &&
        token.length == 44 && key.length == 44

    internal fun address(): InetAddress {
        val octets = host.split('.')
        require(octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 })
        return InetAddress.getByAddress(octets.map { it.toInt().toByte() }.toByteArray()).also {
            require(it.isSiteLocalAddress)
        }
    }
}

/** One listener, one file. Only the encrypted Connect snapshot carries the file key. */
class NearbyTransfer : Closeable {
    @Volatile private var stopped = false
    @Volatile private var listener: ServerSocket? = null
    @Volatile private var socket: Socket? = null

    override fun close() {
        stopped = true
        runCatching { socket?.close() }
        runCatching { listener?.close() }
    }

    fun prepare(source: File, target: String): NearbyOffer {
        val host = NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
            .sortedByDescending { it.name.startsWith("wlan") || it.name.startsWith("eth") }
            .flatMap { it.inetAddresses.toList() }
            .first { it is Inet4Address && it.isSiteLocalAddress }
        return prepareAt(source, target, host)
    }

    internal fun prepareAt(source: File, target: String, host: InetAddress): NearbyOffer {
        require(source.isFile && source.canRead() && listener == null)
        val server = ServerSocket(0, 2, host)
        listener = server
        try {
            check(!stopped)
            val now = System.currentTimeMillis()
            return NearbyOffer(target, source.name, source.length(), host.hostAddress!!,
                server.localPort, now + OFFER_MS, secret(), secret()).also { require(it.validFor(target, now)) }
        } catch (e: Exception) { close(); throw e }
    }

    fun serve(source: File, offer: NearbyOffer): Boolean {
        val server = checkNotNull(listener)
        val expected = decode(offer.token)
        while (!stopped) {
            val remaining = offer.expires - System.currentTimeMillis()
            if (remaining <= 0) return false
            server.soTimeout = remaining.coerceAtMost(OFFER_MS).toInt()
            val client = try { server.accept() } catch (_: SocketTimeoutException) { return false }
            client.use {
                socket = it
                check(!stopped)
                it.soTimeout = 5000
                val received = ByteArray(expected.size)
                try { DataInputStream(it.getInputStream()).readFully(received) }
                catch (_: IOException) { return@use }
                if (!MessageDigest.isEqual(expected, received)) return@use
                check(System.currentTimeMillis() < offer.expires && source.length() == offer.size)
                server.close()
                source.inputStream().use { input ->
                    StreamCrypto().encryptStream(decode(offer.key), input, it.getOutputStream())
                }
                it.shutdownOutput()
                it.soTimeout = 30000
                check(it.getInputStream().read() == 1)
                return true
            }
        }
        return false
    }

    fun receive(offer: NearbyOffer, device: String, root: File): File =
        receiveAt(offer, device, root, offer.address())

    internal fun receiveAt(offer: NearbyOffer, device: String, root: File, host: InetAddress): File {
        require(offer.validFor(device, System.currentTimeMillis()))
        val token = decode(offer.token)
        val key = decode(offer.key)
        check(root.mkdirs() || root.isDirectory)
        check(root.usableSpace >= offer.size)
        val dir = Files.createTempDirectory(root.toPath(), "dg-").toFile()
        val file = File(dir, offer.name)
        val temp = File.createTempFile("dg-", ".partial", dir)
        try {
            Socket().use { client ->
                socket = client
                check(!stopped)
                client.connect(InetSocketAddress(host, offer.port), 10000)
                client.soTimeout = 30000
                client.getOutputStream().write(token)
                temp.outputStream().use { out ->
                    var left = offer.size
                    val bounded = object : OutputStream() {
                        override fun write(b: Int) { check(left > 0); out.write(b); left-- }
                        override fun write(b: ByteArray, off: Int, len: Int) {
                            check(len <= left)
                            out.write(b, off, len)
                            left -= len
                        }
                    }
                    StreamCrypto().decryptStream(key, client.getInputStream(), bounded)
                    check(left == 0L && !stopped)
                }
                Files.move(temp.toPath(), file.toPath())
                runCatching { client.getOutputStream().write(1) }
                return file
            }
        } finally {
            temp.delete()
            if (!file.exists()) dir.delete()
        }
    }
}
