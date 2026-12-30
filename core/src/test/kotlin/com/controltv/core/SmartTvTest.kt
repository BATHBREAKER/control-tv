package com.controltv.core

import org.junit.Assert.*
import org.junit.ClassRule
import org.junit.Test
import java.net.ServerSocket

class SmartTvTest {
    companion object { @ClassRule @JvmField val folder = WebSocketTest.folder }

    @Test fun magicPacketRepeatsTheAddress() {
        val mac = hex("aabbccddeeff")
        for (text in listOf("AA:bb:cc:dd:ee:ff", "aa-bb-cc-dd-ee-ff")) {
            val packet = magicPacket(text)
            assertEquals(102, packet.size)
            assertArrayEquals(ByteArray(6) { -1 }, packet.copyOf(6))
            repeat(16) { assertArrayEquals(mac, packet.copyOfRange(6 + it * 6, 12 + it * 6)) }
        }
        for (bad in listOf("x", "", "aa:bb:cc:dd:ee", "zz:bb:cc:dd:ee:ff")) assertThrows(IllegalArgumentException::class.java) { magicPacket(bad) }
    }

    /** Un equipo cualquiera de la red no debe aparecer como televisor ni frenar la búsqueda. */
    @Test fun otherDevicesAreNotTvs() {
        val closed = ServerSocket(0).use { it.localPort }
        val mute = ServerSocket(0)
        val web = FakeWs(answer = { "HTTP/1.1 200 OK\r\n\r\n<html>{hola}</html>" }, talk = { send("{\"type\":\"x\"}") })
        val start = System.nanoTime()
        for (port in listOf(closed, mute.localPort, web.port)) {
            assertNull(LgTv.identify("127.0.0.1", WebSocketTest.phone, closed, port))
            assertNull(SamsungTv.identify("127.0.0.1", port))
        }
        assertTrue((System.nanoTime() - start) / 1e9 < 10)
        mute.close(); web.close()
    }

    /** Un equipo que manda señales sin parar no puede dejar la búsqueda corriendo para siempre. */
    @Test(timeout = 15_000) fun chattyDeviceDoesNotStallTheSearch() = FakeWs { while (true) { ping(); Thread.sleep(100) } }.use { server ->
        assertNull(LgTv.identify("127.0.0.1", WebSocketTest.phone, server.port, server.port))
    }
}

internal class Recorder : SmartTv.Listener {
    val volumes = java.util.concurrent.LinkedBlockingQueue<Pair<Int, Boolean>>()
    val closed = java.util.concurrent.LinkedBlockingQueue<Exception>()
    override fun onVolume(level: Int, muted: Boolean) { volumes += level to muted }
    override fun onClosed(error: Exception) { closed += error }
}
