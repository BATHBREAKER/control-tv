package com.controltv.core

import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class AdbNotApproved : IOException("No se aceptó la depuración en el televisor")

/** Cliente ADB por red, con lo justo para copiar un archivo, ejecutar comandos y abrir canales. */
class Adb private constructor(private val socket: Socket) : Closeable {
    private class Message(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private val input = socket.getInputStream().buffered()
    private val writeLock = Any()
    private val streams = ConcurrentHashMap<Int, Stream>()
    private val nextId = AtomicInteger(1)
    private var maxData = 4096
    @Volatile private var dead = false
    val isOpen get() = !dead

    inner class Stream internal constructor(internal val localId: Int) : Closeable {
        internal val incoming = LinkedBlockingQueue<ByteArray>()
        private val lock = Object()
        internal var remoteId = 0
        private var canWrite = false
        @Volatile internal var ended = false

        internal fun acknowledged(id: Int) = synchronized(lock) { remoteId = id; canWrite = true; lock.notifyAll() }
        internal fun end() {
            ended = true
            synchronized(lock) { lock.notifyAll() }
            incoming.offer(END)
        }

        private inline fun await(timeoutMs: Long, ready: () -> Boolean) {
            val limit = System.nanoTime() + timeoutMs * 1_000_000
            while (!ready() && !ended) {
                val left = (limit - System.nanoTime()) / 1_000_000
                if (left <= 0) throw SocketTimeoutException("el televisor no responde")
                lock.wait(left)
            }
        }

        internal fun awaitWrite(timeoutMs: Long) = synchronized(lock) {
            await(timeoutMs) { canWrite }
            if (ended) throw EOFException("canal cerrado")
        }

        /** Un comando corto puede contestar y cerrar antes de que se llegue a esperar aquí: eso también es haber abierto. */
        internal fun awaitOpen(timeoutMs: Long) = synchronized(lock) {
            await(timeoutMs) { remoteId != 0 }
            if (remoteId == 0) throw EOFException("canal cerrado")
        }

        /** Vuelve cuando el TV recibió todo: así nunca se acumulan envíos atrasados. */
        fun write(data: ByteArray) {
            var at = 0
            while (at < data.size) {
                val size = minOf(maxData, data.size - at)
                synchronized(lock) { awaitWrite(WRITE_MS); canWrite = false }
                send(WRTE, localId, remoteId, data.copyOfRange(at, at + size))
                at += size
            }
            awaitWrite(WRITE_MS)
        }

        /** El siguiente bloque recibido, o null si el canal terminó. */
        fun read(timeoutMs: Long): ByteArray? {
            val block = incoming.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: throw SocketTimeoutException("sin respuesta")
            if (block === END) { incoming.offer(END); return null }
            return block
        }

        override fun close() {
            if (streams.remove(localId) != null && !ended && !dead) runCatching { send(CLSE, localId, remoteId) }
            end()
        }
    }

    fun open(service: String, timeoutMs: Long = 8000): Stream {
        if (dead) throw EOFException("conexión cerrada")
        val stream = Stream(nextId.getAndIncrement())
        streams[stream.localId] = stream
        try {
            send(OPEN, stream.localId, 0, (service + "\u0000").toByteArray())
            stream.awaitOpen(timeoutMs)
        } catch (e: IOException) {
            streams.remove(stream.localId)
            throw e
        }
        return stream
    }

    fun shell(command: String, timeoutMs: Long = 8000): String = open("shell:$command").use { stream ->
        buildString { while (true) append((stream.read(timeoutMs) ?: break).toString(Charsets.UTF_8)) }
    }

    fun push(data: ByteArray, path: String) = open("sync:").use { stream ->
        fun block(id: String, value: Int, body: ByteArray = ByteArray(0)) =
            ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN).put(id.toByteArray()).putInt(value).put(body).array()
        val target = "$path,33188".toByteArray()   // 0644
        stream.write(block("SEND", target.size, target))
        for (at in data.indices step SYNC_BLOCK) {
            val part = data.copyOfRange(at, minOf(at + SYNC_BLOCK, data.size))
            stream.write(block("DATA", part.size, part))
        }
        stream.write(block("DONE", (System.currentTimeMillis() / 1000).toInt()))
        val answer = stream.read(8000)?.toString(Charsets.ISO_8859_1).orEmpty()
        if (!answer.startsWith("OKAY")) throw IOException("no se pudo copiar al televisor")
    }

    private fun send(command: Int, arg0: Int, arg1: Int, data: ByteArray = ByteArray(0)) {
        val packet = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(command).putInt(arg0).putInt(arg1).putInt(data.size)
            .putInt(data.sumOf { it.toInt() and 0xff }).putInt(command.inv()).put(data).array()
        synchronized(writeLock) { socket.getOutputStream().write(packet) }
    }

    private fun receive(): Message {
        val head = ByteBuffer.wrap(input.readExactly(24)).order(ByteOrder.LITTLE_ENDIAN)
        val command = head.getInt(0)
        val size = head.getInt(12)
        if (head.getInt(20) != command.inv() || size !in 0..MAX_DATA) throw IOException("respuesta de ADB inválida")
        return Message(command, head.getInt(4), head.getInt(8), input.readExactly(size))
    }

    private fun handshake(identity: Identity, label: String, approvalMs: Int, onAskUser: () -> Unit) {
        send(CNXN, VERSION, MAX_DATA, "host::\u0000".toByteArray())
        var signed = false
        while (true) {
            val message = try {
                receive()
            } catch (e: SocketTimeoutException) {
                throw if (signed) AdbNotApproved() else e
            }
            when (message.command) {
                CNXN -> { maxData = message.arg1.coerceIn(4096, MAX_DATA); return }
                AUTH -> if (!signed) {
                    signed = true
                    send(AUTH, 2, 0, identity.signAdbToken(message.data))
                } else {
                    // El TV no conoce esta llave: se la enviamos y pregunta en pantalla.
                    onAskUser()
                    socket.soTimeout = approvalMs
                    send(AUTH, 3, 0, (identity.adbPublicKey(label) + "\u0000").toByteArray())
                }
                STLS -> throw IOException("este televisor solo admite depuración inalámbrica con código")
            }
        }
    }

    private fun pump() {
        try {
            while (true) {
                val message = receive()
                val stream = streams[message.arg1]
                when (message.command) {
                    OKAY -> stream?.acknowledged(message.arg0)
                    WRTE -> if (stream != null) { stream.incoming.offer(message.data); send(OKAY, message.arg1, message.arg0) }
                    CLSE -> { stream?.end(); streams.remove(message.arg1) }
                }
            }
        } catch (_: Exception) {
            close()
        }
    }

    override fun close() {
        dead = true
        runCatching { socket.close() }
        streams.values.forEach { it.end() }
        streams.clear()
    }

    companion object {
        const val PORT = 5555
        private const val VERSION = 0x01000000
        private const val MAX_DATA = 256 * 1024
        private const val SYNC_BLOCK = 64 * 1024
        private const val WRITE_MS = 5000L
        private val END = ByteArray(0)
        private val CNXN = command("CNXN")
        private val AUTH = command("AUTH")
        private val OPEN = command("OPEN")
        private val OKAY = command("OKAY")
        private val WRTE = command("WRTE")
        private val CLSE = command("CLSE")
        private val STLS = command("STLS")

        private fun command(name: String) = ByteBuffer.wrap(name.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).int

        /** [onAskUser] avisa de que el TV está preguntando si permite la depuración. */
        fun connect(
            host: String, identity: Identity, label: String, port: Int = PORT,
            approvalMs: Int = 60_000, onAskUser: () -> Unit = {},
        ): Adb {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(host, port), 3000)
                socket.tcpNoDelay = true
                socket.soTimeout = 8000
                val adb = Adb(socket)
                adb.handshake(identity, label, approvalMs, onAskUser)
                socket.soTimeout = 0
                thread(name = "tv-adb", isDaemon = true) { adb.pump() }
                return adb
            } catch (e: Exception) {
                socket.close()
                throw e
            }
        }
    }
}
