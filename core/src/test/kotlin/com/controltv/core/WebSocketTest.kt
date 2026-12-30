package com.controltv.core

import org.junit.Assert.*
import org.junit.ClassRule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException

class WebSocketTest {
    companion object {
        @ClassRule @JvmField val folder = TemporaryFolder()
        val phone by lazy { Identity.loadOrCreate(folder.newFolder("celular")) }
        val tv by lazy { Identity.loadOrCreate(folder.newFolder("tv")) }
    }

    private fun open(server: FakeWs, path: String = "/", tls: Boolean = false, pin: String? = null) =
        WebSocket.connect("127.0.0.1", server.port, path, tls, phone, pin)
    private val echo: FakeWs.Connection.() -> Unit = { while (true) send(receive() ?: break) }

    @Test fun echoesText() {
        for (identity in listOf(null, tv)) FakeWs(identity, talk = echo).use { server ->
            open(server, tls = identity != null).use {
                it.send("ñandú 😀 \"x\"")
                assertEquals("ñandú 😀 \"x\"", it.receive())
                assertEquals(identity?.let { t -> TvTls.fingerprint(t.certificate) }, it.peer?.let(TvTls::fingerprint))
            }
        }
    }

    @Test fun handlesEverySizeOfMessage() = FakeWs(talk = echo).use { server ->
        open(server).use { for (size in listOf(0, 125, 126, 65535, 65536)) { val text = "a".repeat(size); it.send(text); assertEquals(text, it.receive()) } }
    }

    @Test fun joinsFragmentsAroundPing() = FakeWs {
        fragment("ho", first = true, last = false); ping(); fragment("la", first = false, last = true)
        receive()
        send("pongs $pongs, enmascarado $masked")
    }.use { server ->
        open(server).use { assertEquals("hola", it.receive()); it.send("ya"); assertEquals("pongs 1, enmascarado true", it.receive()) }
    }

    @Test fun rejectsBadHandshake() {
        for (bad in listOf("HTTP/1.1 403 Forbidden\r\n\r\n", "HTTP/1.1 101 Ok\r\nSec-WebSocket-Accept: otro\r\n\r\n", "hola"))
            FakeWs(answer = { bad }, talk = {}).use { server -> assertThrows(IOException::class.java) { open(server, "/malo") } }
    }

    @Test fun rejectsHugeMessage() = FakeWs { raw(byteArrayOf(0x81.toByte(), 127, 0, 0, 0, 1, 0, 0, 0, 0)); receive() }.use { server ->
        open(server).use { assertThrows(IOException::class.java) { it.receive() } }; Unit
    }

    @Test fun wrongPinFails() = FakeWs(tv, talk = echo).use { server ->
        val error = assertThrows(Exception::class.java) { open(server, tls = true, pin = "00") }
        assertTrue(generateSequence<Throwable>(error) { it.cause }.any { it is TvIdentityChanged })
    }

    @Test fun reportsClosingAndSilence() {
        FakeWs { }.use { server -> open(server).use { assertThrows(EOFException::class.java) { it.receive() } } }
        FakeWs { receive() }.use { server -> open(server).use { it.timeoutMs = 200; assertThrows(SocketTimeoutException::class.java) { it.receive() } } }
    }

    @Test fun pingKeepsAliveAnIdleConnection() = FakeWs { val last = receive(); send("$last") }.use { server ->
        open(server).use { ws ->
            ws.timeoutMs = 600
            val pinger = Thread { repeat(5) { Thread.sleep(300); ws.ping() }; ws.send("fin") }.apply { start() }
            assertEquals("fin", ws.receive())
            pinger.join()
        }
    }
}
