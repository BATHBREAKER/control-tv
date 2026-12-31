package com.controltv.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory

class AdbTest {
    /** Un televisor que contesta y cierra el canal de una sola vez, como pasa con los comandos cortos. */
    @Test fun aCommandThatEndsAtOnceStillAnswers() {
        fun word(text: String) = ByteBuffer.wrap(text.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).int
        fun packet(command: String, a: Int, b: Int, data: ByteArray = ByteArray(0)) = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(word(command)).putInt(a).putInt(b).putInt(data.size).putInt(data.sumOf { it.toInt() and 0xff }).putInt(word(command).inv()).put(data).array()
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            val socket = server.accept()
            val input = DataInputStream(socket.getInputStream())
            runCatching {
                while (true) {
                    val head = ByteBuffer.wrap(ByteArray(24).also(input::readFully)).order(ByteOrder.LITTLE_ENDIAN)
                    ByteArray(head.getInt(12)).also(input::readFully)
                    val id = head.getInt(4)
                    when (head.getInt(0)) {
                        word("CNXN") -> socket.getOutputStream().write(packet("CNXN", 0x01000000, 4096))
                        word("OPEN") -> socket.getOutputStream().write(packet("OKAY", 7, id) + packet("WRTE", 7, id, "hola".toByteArray()) + packet("CLSE", 7, id))
                    }
                }
            }
        }
        val identity = Identity.loadOrCreate(createTempDirectory("adb").toFile())
        Adb.connect("127.0.0.1", identity, "prueba", port = server.localPort).use { adb -> repeat(300) { assertEquals("hola", adb.shell("x")) } }
        server.close()
    }
}
