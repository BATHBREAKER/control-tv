package com.controltv.core

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/** Lo mínimo de MQTT 3.1.1 que usan los televisores VIDAA: sin cifrado y sin confirmación de entrega. */
internal class Mqtt private constructor(private val socket: Socket) : Closeable {
    class Message(val topic: String, val text: String)
    /** El televisor entendió el saludo y dijo que no; [code] es su motivo. */
    class Refused(val code: Int) : IOException("El televisor rechazó la conexión ($code)")

    private val input = DataInputStream(socket.getInputStream().buffered())
    private var lastId = 0

    /** Cuánto puede callar el televisor antes de darlo por perdido. 0 espera siempre. */
    var timeoutMs: Int by socket::soTimeout

    fun subscribe(topics: String) = send(0x82, byteArrayOf(0, (++lastId).toByte()) + text(topics) + 0)
    fun publish(topic: String, content: String = "") = send(0x30, text(topic) + content.toByteArray())
    fun ping() = send(0xC0)

    /** Espera el próximo mensaje. Las respuestas a [ping] se descartan, pero cuentan como señal de vida. */
    fun receive(): Message {
        while (true) {
            val (kind, body) = read()
            if (kind shr 4 != 3) continue
            val size = if (body.size < 2) 0 else body.short(0)
            val from = 2 + size + if (kind and 6 != 0) 2 else 0
            if (from > body.size) throw IOException("mensaje cortado")
            return Message(String(body, 2, size), String(body, from, body.size - from))
        }
    }

    private fun ByteArray.short(at: Int) = ((this[at].toInt() and 255) shl 8) or (this[at + 1].toInt() and 255)
    private fun text(value: String) = value.toByteArray().let { byteArrayOf((it.size shr 8).toByte(), it.size.toByte()) + it }

    private fun send(kind: Int, body: ByteArray = ByteArray(0)) {
        val out = ByteArrayOutputStream(body.size + 5)
        out.write(kind)
        var left = body.size
        do {
            val part = left and 127
            left = left shr 7
            out.write(if (left > 0) part or 128 else part)
        } while (left > 0)
        out.write(body)
        synchronized(this) { socket.getOutputStream().write(out.toByteArray()) }
    }

    private fun read(): Pair<Int, ByteArray> {
        val kind = input.readUnsignedByte()
        var size = 0
        var shift = 0
        while (true) {
            val part = input.readUnsignedByte()
            size = size or ((part and 127) shl shift)
            if (part < 128) break
            shift += 7
            if (shift > 21) throw IOException("longitud inválida")
        }
        if (size > MAX) throw IOException("mensaje demasiado grande")
        return kind to ByteArray(size).also(input::readFully)
    }

    override fun close() = socket.close()

    companion object {
        private const val MAX = 4 shl 20

        fun connect(host: String, port: Int, client: String, user: String, password: String, limitMs: Int): Mqtt {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(host, port), limitMs)
                socket.soTimeout = limitMs
                socket.tcpNoDelay = true
                val mqtt = Mqtt(socket)
                with(mqtt) {
                    // Versión 4, con usuario, clave y sesión nueva; avisa que puede callar hasta 60 segundos.
                    send(0x10, text("MQTT") + byteArrayOf(4, 0xC2.toByte(), 0, 60) + text(client) + text(user) + text(password))
                    val (kind, body) = read()
                    if (kind != 0x20 || body.size != 2) throw IOException("no habla MQTT")
                    if (body[1].toInt() != 0) throw Refused(body[1].toInt())
                }
                return mqtt
            } catch (e: Exception) {
                socket.close()
                throw e
            }
        }
    }
}
