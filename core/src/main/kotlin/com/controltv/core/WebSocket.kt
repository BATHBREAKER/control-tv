package com.controltv.core

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.FilterInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLSocket

/** Lo mínimo de WebSocket (RFC 6455) que usan LG y Samsung: mensajes de texto, con o sin cifrado. */
class WebSocket private constructor(private val socket: Socket, limitMs: Int?) : Closeable {
    private val input = BufferedInputStream(if (limitMs == null) socket.getInputStream() else Limited(socket, limitMs))
    private val writeLock = Any()

    /** El certificado del TV; null si la conexión no va cifrada. */
    val peer: X509Certificate? get() = (socket as? SSLSocket)?.session?.peerCertificates?.get(0) as? X509Certificate

    /** Cuánto silencio se tolera en [receive]; 0 es sin límite. */
    var timeoutMs: Int by socket::soTimeout

    fun send(text: String) = write(TEXT, text.toByteArray())

    /** El TV contesta por su cuenta: sirve para notar que se apagó. */
    fun ping() = write(PING, ByteArray(0))

    /** Espera el siguiente mensaje de texto. */
    fun receive(): String {
        val whole = ByteArrayOutputStream()
        while (true) {
            val head = input.readExactly(2)
            val size = when (val short = head[1].toInt() and 0x7f) {
                126 -> number(2)
                127 -> number(8)
                else -> short.toLong()
            }
            if (size < 0 || size + whole.size() > MAX_MESSAGE) throw IOException("mensaje demasiado grande")
            val mask = if (head[1] < 0) input.readExactly(4) else null
            val body = input.readExactly(size.toInt())
            if (mask != null) scramble(body, mask)
            when (head[0].toInt() and 0xf) {
                CONTINUATION, TEXT, BINARY -> {
                    whole.write(body)
                    if (head[0] < 0) return whole.toByteArray().toString(Charsets.UTF_8)
                }
                CLOSE -> throw EOFException("conexión cerrada")
                PING -> write(PONG, body)
            }
        }
    }

    private fun number(bytes: Int) = input.readExactly(bytes).fold(0L) { sum, b -> (sum shl 8) or (b.toLong() and 0xff) }

    private fun write(kind: Int, body: ByteArray) {
        val out = ByteArrayOutputStream(body.size + 14)
        out.write(0x80 or kind)
        when {
            body.size < 126 -> out.write(0x80 or body.size)
            body.size < 65536 -> { out.write(0x80 or 126); out.write(body.size shr 8); out.write(body.size) }
            else -> { out.write(0x80 or 127); for (shift in 56 downTo 0 step 8) out.write((body.size.toLong() shr shift).toInt()) }
        }
        val mask = ByteArray(4).also(random::nextBytes)
        out.write(mask)
        out.write(body.copyOf().also { scramble(it, mask) })
        synchronized(writeLock) { socket.getOutputStream().run { write(out.toByteArray()); flush() } }
    }

    private fun scramble(body: ByteArray, mask: ByteArray) {
        for (i in body.indices) body[i] = (body[i].toInt() xor mask[i and 3].toInt()).toByte()
    }

    private fun greet(host: String, port: Int, path: String) {
        val key = Base64.getEncoder().encodeToString(ByteArray(16).also(random::nextBytes))
        socket.getOutputStream().run {
            write("GET $path HTTP/1.1\r\nHost: $host:$port\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray())
            flush()
        }
        val answer = StringBuilder()
        while (!answer.endsWith("\r\n\r\n")) {
            val b = input.read()
            if (b < 0) throw EOFException("conexión cerrada")
            if (answer.length > MAX_GREETING) throw IOException("respuesta demasiado larga")
            answer.append(b.toChar())
        }
        val lines = answer.split("\r\n")
        val accept = lines.firstOrNull { it.startsWith("Sec-WebSocket-Accept:", ignoreCase = true) }?.substringAfter(':')?.trim()
        val expected = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + MAGIC).toByteArray()))
        if (lines[0].split(' ').getOrNull(1) != "101" || accept != expected) throw IOException("El televisor no aceptó la conexión: ${lines[0].take(80)}")
    }

    override fun close() = socket.close()

    /** Corta en total a los [limitMs], aunque el otro equipo siga mandando algo. */
    private class Limited(private val socket: Socket, limitMs: Int) : FilterInputStream(socket.getInputStream()) {
        private val end = System.nanoTime() + limitMs * 1_000_000L
        private fun check() {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) throw SocketTimeoutException("tardó demasiado")
            socket.soTimeout = left.toInt().coerceAtLeast(1)
        }
        override fun read(): Int { check(); return super.read() }
        override fun read(b: ByteArray, off: Int, len: Int): Int { check(); return super.read(b, off, len) }
    }

    companion object {
        private const val CONTINUATION = 0
        private const val TEXT = 1
        private const val BINARY = 2
        private const val CLOSE = 8
        private const val PING = 9
        private const val PONG = 10
        private const val MAX_MESSAGE = 8 shl 20
        private const val MAX_GREETING = 16 * 1024
        private const val MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private val random = SecureRandom()

        /** Con [pin] solo se acepta ese certificado. [timeoutMs] vale para conectar y queda como [WebSocket.timeoutMs]; [limitMs] limita la conversación entera. */
        fun connect(host: String, port: Int, path: String, tls: Boolean, identity: Identity, pin: String?, timeoutMs: Int = 5000, limitMs: Int? = null): WebSocket {
            val socket = if (tls) TvTls.connect(host, port, identity, pin, timeoutMs) else Socket().apply {
                try {
                    connect(InetSocketAddress(host, port), timeoutMs)
                    soTimeout = timeoutMs
                    tcpNoDelay = true
                } catch (e: Exception) { close(); throw e }
            }
            try {
                return WebSocket(socket, limitMs).apply { greet(host, port, path) }
            } catch (e: Exception) {
                socket.close()
                throw e
            }
        }
    }
}
