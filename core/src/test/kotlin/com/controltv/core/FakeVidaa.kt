package com.controltv.core

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/** El servidor MQTT de un televisor VIDAA. [answer] es su respuesta a la conexión (0 = aceptada); null, corta sin contestar. */
class FakeVidaa(
    port: Int = 0, private val answer: () -> Int? = { 0 }, private val apps: String? = APPS, private val asksPin: Boolean = false,
    private val log: (String, String) -> Unit = { _, _ -> },
) : AutoCloseable {
    private val server = ServerSocket(port, 50, InetAddress.getLoopbackAddress())
    private val sockets = CopyOnWriteArrayList<Socket>()
    val port get() = server.localPort
    val clients = LinkedBlockingQueue<String>()
    /** Tema y contenido de lo que pidió la app, sin las consultas del principio. */
    val seen = LinkedBlockingQueue<Pair<String, String>>()

    init {
        thread(isDaemon = true) { while (true) { val s = try { server.accept() } catch (_: Exception) { break }; sockets += s; thread(isDaemon = true) { runCatching { serve(s) }; s.close() } } }
    }

    private fun serve(socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        var client = ""
        while (true) {
            val kind = input.readUnsignedByte()
            var size = 0
            var shift = 0
            do { val b = input.readUnsignedByte(); size = size or ((b and 127) shl shift); shift += 7 } while (b > 127)
            val body = ByteArray(size).also(input::readFully)
            fun text(at: Int) = (((body[at].toInt() and 255) shl 8) or (body[at + 1].toInt() and 255)).let { String(body, at + 2, it) }
            when (kind shr 4) {
                1 -> {
                    client = text(10)
                    val user = text(12 + client.length)
                    clients += "$client $user ${text(14 + client.length + user.length)}"
                    val code = answer() ?: return
                    socket.write(0x20, byteArrayOf(0, code.toByte()))
                    if (code != 0) return
                }
                3 -> {
                    val topic = text(0)
                    val content = String(body, 2 + topic.length, body.size - 2 - topic.length)
                    log(topic, content)
                    fun reply(name: String, data: String) = socket.publish("/remoteapp/mobile/$client/ui_service/data/$name", data)
                    when (topic.substringAfterLast('/')) {
                        "applist" -> if (asksPin) reply("authentication", "") else if (apps != null) reply("applist", apps)
                        "getvolume" -> socket.publish("/remoteapp/mobile/broadcast/platform_service/actions/volumechange", "{\n\t\"volume_type\":\t0,\n\t\"volume_value\":\t49\n}")
                        else -> seen += topic to content
                    }
                }
                8 -> socket.write(0x90, byteArrayOf(body[0], body[1], 0))
                12 -> socket.write(0xD0, ByteArray(0))
                14 -> return
            }
        }
    }

    private fun Socket.write(kind: Int, body: ByteArray) {
        val out = ByteArrayOutputStream()
        out.write(kind)
        var left = body.size
        do { val b = left and 127; left = left shr 7; out.write(if (left > 0) b or 128 else b) } while (left > 0)
        out.write(body)
        synchronized(this) { getOutputStream().write(out.toByteArray()) }
    }

    private fun Socket.publish(topic: String, data: String) = write(0x30, byteArrayOf((topic.length shr 8).toByte(), topic.length.toByte()) + topic.toByteArray() + data.toByteArray())

    fun broadcast(topic: String, data: String) = sockets.forEach { runCatching { it.publish(topic, data) } }
    fun drop() = sockets.forEach { it.close() }
    override fun close() { server.close(); drop() }

    companion object {
        const val APPS = """[{"name":"YouTube Kids","url":"kids","urlType":37,"storeType":0,"appId":"9"},{"name":"YouTube","url":"youtube","urlType":37,"storeType":0,"appId":"2","extra":1},
            {"name":"Netflix","url":"netflix","urlType":37,"storeType":0,"appId":"16"},{"name":"Disney+","url":"d","urlType":37,"storeType":0,"appId":"5","isunInstalled":true}]"""
    }
}
