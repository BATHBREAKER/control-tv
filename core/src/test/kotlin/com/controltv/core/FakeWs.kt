package com.controltv.core

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import kotlin.concurrent.thread

/** Servidor WebSocket simulado, cifrado si recibe [identity]. [answer] permite responder mal al saludo. */
class FakeWs(
    identity: Identity? = null, port: Int = 0, private val answer: ((String) -> String)? = null, private val talk: Connection.() -> Unit,
) : Closeable {
    val connections = AtomicInteger()
    private val open = CopyOnWriteArrayList<Socket>()
    private val server: ServerSocket = if (identity == null) ServerSocket(port, 50, InetAddress.getLoopbackAddress())
        else tls(identity).serverSocketFactory.createServerSocket(port, 50, InetAddress.getLoopbackAddress())
    val port get() = server.localPort

    init {
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val socket = server.accept()
                    open += socket
                    thread(isDaemon = true) { runCatching { socket.use { serve(it) } } }
                }
            }
        }
    }

    private fun serve(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { if (it < 0) return }.toChar())
        connections.incrementAndGet()
        val key = Regex("(?i)Sec-WebSocket-Key: (.*)\r\n").find(head)?.groupValues?.get(1)?.trim()
        val path = head.split(' ')[1]
        if (key == null) {   // una petición web normal
            socket.getOutputStream().write((answer?.invoke(path) ?: "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n").toByteArray())
            return
        }
        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
        val good = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n"
        socket.getOutputStream().write((if (path == "/malo") answer!!(accept) else good).toByteArray())
        Connection(socket, input, path).talk()
    }

    override fun close() { runCatching { server.close() }; open.forEach { runCatching { it.close() } } }

    class Connection(private val socket: Socket, private val input: BufferedInputStream, val path: String) {
        @Volatile var pongs = 0
        @Volatile var masked = true
        val host: String get() = socket.localAddress.hostAddress
        val port get() = socket.localPort

        fun send(text: String) = frame(0x81, text.toByteArray())
        fun end() = socket.close()
        fun ping() = frame(0x89, "hola".toByteArray())
        fun fragment(text: String, first: Boolean, last: Boolean) = frame((if (first) 1 else 0) or (if (last) 0x80 else 0), text.toByteArray())
        fun raw(bytes: ByteArray) = synchronized(socket) { socket.getOutputStream().run { write(bytes); flush() } }

        private fun frame(first: Int, body: ByteArray) {
            val out = ByteArrayOutputStream()
            out.write(first)
            when {
                body.size < 126 -> out.write(body.size)
                body.size < 65536 -> { out.write(126); out.write(body.size shr 8); out.write(body.size) }
                else -> { out.write(127); repeat(4) { out.write(0) }; for (s in intArrayOf(24, 16, 8, 0)) out.write(body.size shr s) }
            }
            out.write(body)
            raw(out.toByteArray())
        }

        /** El siguiente texto; null si el celular cerró. */
        fun receive(): String? {
            while (true) {
                val first = input.read()
                if (first < 0) return null
                val second = input.read()
                if (second and 0x80 == 0) masked = false
                var size = second and 0x7f
                if (size == 126) size = (input.read() shl 8) or input.read()
                else if (size == 127) { size = 0; repeat(8) { size = (size shl 8) or input.read() } }
                val mask = if (second and 0x80 != 0) input.readExactly(4) else ByteArray(4)
                val body = input.readExactly(size)
                for (i in body.indices) body[i] = (body[i].toInt() xor mask[i % 4].toInt()).toByte()
                when (first and 0xf) {
                    1 -> return String(body)
                    8 -> return null
                    9 -> frame(0x8a, body)
                    10 -> if (String(body) == "hola") pongs++
                }
            }
        }
    }

    companion object {
        fun tls(identity: Identity): SSLContext {
            val store = KeyStore.getInstance("PKCS12").apply { load(null, null); setKeyEntry("tv", identity.privateKey, CharArray(0), arrayOf(identity.certificate)) }
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, CharArray(0)) }
            return SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
        }
    }
}
