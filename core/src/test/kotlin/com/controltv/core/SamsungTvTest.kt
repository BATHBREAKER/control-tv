package com.controltv.core

import com.controltv.core.WebSocketTest.Companion.phone
import com.controltv.core.WebSocketTest.Companion.tv
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.ClassRule
import org.junit.Test
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS

class SamsungTvTest {
    companion object { @ClassRule @JvmField val folder = WebSocketTest.folder }

    private class Tv(val tokens: Boolean = true, val event: String = "ms.channel.connect", val token: String? = "123", chunked: Boolean = false, val installed: Set<String>? = null, val ime: String? = null) : AutoCloseable {
        val seen = LinkedBlockingQueue<JSONObject>()
        val paths = LinkedBlockingQueue<String>()
        private val info = """{"device":{"type":"Samsung SmartTV","id":"uuid:9","name":"Sala ñ","wifiMac":"aa:bb:cc:dd:ee:ff","TokenAuthSupport":"$tokens"}}"""
        private val body = info.toByteArray().let { b ->
            if (chunked) "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n14\r\n${info.take(20)}\r\n${(b.size - 20).toString(16)}\r\n${info.drop(20)}\r\n0\r\n\r\n"
            else "HTTP/1.1 200 OK\r\nContent-Length: ${b.size}\r\n\r\n$info"
        }
        private val talk: FakeWs.Connection.() -> Unit = {
            paths += path
            send("""{"event":"ed.edenTV.update"}""")
            send(JSONObject().put("event", event).put("data", JSONObject().put("token", token)).toString())
            if (ime != null) send("""{"event":"$ime"}""")
            while (true) seen += JSONObject(receive() ?: break)
        }
        val rest = FakeWs(answer = { path -> if ("applications" !in path) body else if (installed == null) "HTTP/1.1 500 X\r\n\r\n" else if (path.substringAfterLast('/') in installed) "HTTP/1.1 200 OK\r\n\r\n{}" else "HTTP/1.1 404 Not Found\r\n\r\n" }, talk = talk)
        val secure = FakeWs(tv, talk = talk)
        fun next(): JSONObject = seen.poll(5, SECONDS)!!.getJSONObject("params")
        override fun close() { rest.close(); secure.close() }
    }

    private fun open(tv: Tv, saved: Credentials? = null, listener: SmartTv.Listener = Recorder()) = SamsungTv.connect("127.0.0.1", phone, saved, listener, tv.secure.port, tv.rest.port)

    @Test fun identifiesTv() {
        for (chunked in listOf(false, true)) Tv(chunked = chunked).use {
            assertEquals(TvInfo("uuid:9", "Sala ñ", "127.0.0.1", Brand.SAMSUNG), SamsungTv.identify("127.0.0.1", it.rest.port))
        }
    }

    @Test fun savesSendsAndReplacesToken() = Tv().use { fake ->
        val first = open(fake).use { it.credentials }
        assertEquals(Credentials("123", TvTls.fingerprint(tv.certificate), true, listOf("aa:bb:cc:dd:ee:ff")), first)
        // Cada celular con su nombre: con uno compartido, vincular el segundo puede echar al primero.
        val name = String(Base64.getDecoder().decode(java.net.URLDecoder.decode(fake.paths.poll()!!.substringAfter("name="), "UTF-8")))
        assertTrue(name, name.matches(Regex("Control TV [0-9A-F]{4}")))
        assertEquals("123", open(fake, first.copy(secret = "viejo")).use { it.credentials.secret })
        assertTrue(fake.paths.poll()!!.endsWith("&token=viejo"))
        Unit
    }

    @Test fun keepsTokenWhenTvSendsNone() = Tv(token = null).use { fake ->
        assertEquals("mio", open(fake, Credentials("mio", null, true)).use { it.credentials.secret })
    }

    @Test fun deniedThrowsNotAllowed() {
        for (event in listOf("ms.channel.unauthorized", "ms.channel.timeOut")) Tv(event = event).use { assertThrows(NotAllowed::class.java) { open(it) } }
    }

    /** Un TV ya vinculado que tarda en arrancar no perdió el permiso: hay que reintentar. */
    @Test fun silenceFromPairedTvIsNotARefusal() = Tv(event = "nada").use { fake ->
        SamsungTv.knownMs = 500
        try {
            val error = assertThrows(Exception::class.java) { open(fake, Credentials("123", null, true)) }
            assertFalse(error is NotAllowed)
        } finally { SamsungTv.knownMs = 30_000 }
    }

    @Test fun waitingForApprovalCanBeCancelled() = Tv(event = "nada").use { fake ->
        val start = System.nanoTime()
        assertThrows(java.io.IOException::class.java) {
            SamsungTv.connect("127.0.0.1", phone, null, Recorder(), fake.secure.port, fake.rest.port) { Thread { Thread.sleep(300); it.close() }.start() }
        }
        assertTrue((System.nanoTime() - start) / 1e9 < 5)
    }

    @Test fun usesPlainOnlyWithoutTokenSupport() = Tv(tokens = false).use { fake ->
        assertFalse(open(fake).use { it.credentials.secure })
        assertEquals(0, fake.secure.connections.get())
        // Vinculado con cifrado: aunque el TV diga ahora que no lo admite, no se baja.
        assertTrue(open(fake, Credentials("123", null, true)).use { it.credentials.secure })
        assertEquals(1, fake.secure.connections.get())
    }

    @Test fun everyKeyIsMappedOrIgnored() = Tv().use { fake ->
        val codes = mapOf(
            Key.UP to "UP", Key.DOWN to "DOWN", Key.LEFT to "LEFT", Key.RIGHT to "RIGHT", Key.OK to "ENTER", Key.ENTER to "ENTER", Key.HOME to "HOME", Key.BACK to "RETURN",
            Key.MENU to "MENU", Key.VOLUME_UP to "VOLUP", Key.VOLUME_DOWN to "VOLDOWN", Key.MUTE to "MUTE", Key.POWER to "POWER", Key.PLAY_PAUSE to "PAUSE", Key.REWIND to "REWIND",
            Key.FORWARD to "FF", Key.CHANNEL_UP to "CHUP", Key.CHANNEL_DOWN to "CHDOWN", Key.GUIDE to "GUIDE", Key.INPUT to "SOURCE",
        )
        open(fake).use { samsung ->
            for (key in Key.entries) {
                samsung.press(key)
                if (key != Key.DELETE && key != Key.SEARCH) assertEquals("KEY_${codes[key]}", fake.next().getString("DataOfCmd"))
            }
            samsung.press(Key.PLAY_PAUSE); assertEquals("KEY_PLAY", fake.next().getString("DataOfCmd"))
            samsung.digit(0)
            val zero = fake.next()
            assertEquals("Click KEY_0 false SendRemoteKey", listOf("Cmd", "DataOfCmd", "Option", "TypeOfRemote").joinToString(" ") { zero.getString(it) })
        }
    }

    @Test fun typesUnicodeAndOpensApps() = Tv().use { fake ->
        open(fake).use {
            it.type("ñandú 😀 \"x\"")
            val sent = fake.next()
            assertEquals("SendInputString", sent.getString("TypeOfRemote"))
            assertEquals("ñandú 😀 \"x\"", String(Base64.getDecoder().decode(sent.getString("Cmd"))))
            assertTrue(it.open(StreamApp.YOUTUBE))
            val app = fake.next()
            assertEquals("ed.apps.launch", app.getString("event"))
            assertEquals("111299001912", app.getJSONObject("data").getString("appId"))
        }
    }

    @Test fun findsWhichVersionOfTheAppIsInstalled() {
        Tv(installed = setOf("11101200001")).use { fake ->
            open(fake).use {
                assertTrue(it.open(StreamApp.NETFLIX)); assertEquals("11101200001", fake.next().getJSONObject("data").getString("appId"))
                assertFalse(it.open(StreamApp.YOUTUBE))
            }
        }
    }

    @Test fun knowsWhenTheKeyboardIsOpen() {
        Tv(ime = "ms.remote.imeStart").use { fake ->
            open(fake).use {
                Thread.sleep(300)
                assertTrue(it.type("a")); fake.next()
                // KEY_ENTER escribiría la letra resaltada en el teclado del TV.
                it.press(Key.ENTER); assertEquals("SendInputEnd", fake.next().getString("TypeOfRemote"))
            }
        }
        for (ime in listOf(null, "ms.remote.imeEnd")) Tv(ime = ime).use { fake -> open(fake).use { Thread.sleep(300); assertFalse(it.type("a")) } }
    }

    @Test fun closedByTvNotifiesOnce() = Tv().use { fake ->
        val heard = Recorder()
        open(fake, listener = heard).use {
            fake.secure.close()
            assertNotNull(heard.closed.poll(5, SECONDS))
            assertNull(heard.closed.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS))
        }
        Unit
    }
}
