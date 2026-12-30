package com.controltv.core

import com.controltv.core.WebSocketTest.Companion.phone
import com.controltv.core.WebSocketTest.Companion.tv
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.ClassRule
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS

class LgTvTest {
    companion object { @ClassRule @JvmField val folder = WebSocketTest.folder }

    /** LG simulado. [seen] junta lo que recibe: órdenes `ssap` y mensajes del mouse. */
    private class Tv(
        secure: Boolean = true, val refuseUnsigned: Boolean = false, val unsignedLacksInput: Boolean = false, val deny: Boolean = false,
        val nested: Boolean = false, val inputHost: String = "127.0.0.1",
        val field: Boolean? = null, val power: String = "Active",
    ) : AutoCloseable {
        val seen = LinkedBlockingQueue<String>()
        val registers = LinkedBlockingQueue<JSONObject>()
        @Volatile var main: FakeWs.Connection? = null
        val server: FakeWs = FakeWs(if (secure) tv else null) { if (path == "/boton") while (true) seen += receive() ?: break else control() }

        private fun FakeWs.Connection.control() {
            var signed = false
            while (true) {
                val got = JSONObject(receive() ?: break)
                fun reply(type: String, payload: JSONObject) = send(JSONObject().put("id", got.getString("id")).put("type", type).put("payload", payload).toString())
                when (got.getString("type")) {
                    "hello" -> reply("hello", JSONObject("""{"deviceOS":"webOS","deviceUUID":"uuid-1"}"""))
                    "register" -> {
                        val payload = got.getJSONObject("payload")
                        registers += payload
                        signed = payload.getJSONObject("manifest").has("signatures")
                        when {
                            refuseUnsigned && !signed -> send("""{"id":"${got.getString("id")}","type":"error","error":"403 firma"}""")
                            payload.optString("client-key") == "clave" -> reply("registered", JSONObject().put("client-key", "clave"))
                            else -> {
                                reply("response", JSONObject("""{"pairingType":"PROMPT","returnValue":true}"""))
                                if (deny) send("""{"id":"${got.getString("id")}","type":"error","error":"403 User rejected pairing"}""")
                                else { main = this; reply("registered", JSONObject().put("client-key", "clave")) }
                            }
                        }
                    }
                    else -> {
                        val uri = got.getString("uri").removePrefix("ssap://")
                        when {
                            uri == "system/getSystemInfo" -> reply("response", JSONObject("""{"modelName":"OLED55","returnValue":true}"""))
                            uri.endsWith("getPointerInputSocket") ->
                                if (unsignedLacksInput && !signed) send("""{"id":"${got.getString("id")}","type":"error","error":"401 insufficient permissions"}""")
                                else reply("response", JSONObject().put("socketPath", "ws://$inputHost:$port/boton"))
                            uri == "audio/getVolume" -> reply("response", JSONObject(if (nested) """{"volumeStatus":{"volume":7,"muteStatus":true}}""" else """{"volume":12,"muted":false}"""))
                            uri.endsWith("registerRemoteKeyboard") -> reply("response", JSONObject(field?.let { """{"currentWidget":{"focus":$it}}""" } ?: "{}"))
                            uri.endsWith("getPowerState") -> reply("response", JSONObject().put("state", power))
                            uri.endsWith("getinfo") -> reply("response", JSONObject("""{"wifiInfo":{"macAddress":"aa:bb:cc:dd:ee:ff"},"wiredInfo":{"macAddress":"aa:bb:cc:dd:ee:00"},"p2pInfo":{"macAddress":null}}"""))
                            uri.endsWith("launch") && got.getJSONObject("payload").getString("id") == "amazon" ->
                                send("""{"id":"${got.getString("id")}","type":"error","error":"500 no such app"}""")
                            else -> { seen += "$uri ${got.optJSONObject("payload") ?: "{}"}"; reply("response", JSONObject("""{"returnValue":true}""")) }
                        }
                    }
                }
            }
        }

        fun next() = seen.poll(5, SECONDS)
        override fun close() = server.close()
    }

    private val nowhere = ServerSocket(0).use { it.localPort }
    private fun open(tv: Tv, saved: Credentials? = null, listener: SmartTv.Listener = Recorder()) = LgTv.connect("127.0.0.1", phone, saved, listener, tv.server.port, nowhere)

    @Test fun identifiesTv() = Tv().use {
        assertEquals(TvInfo("uuid-1", "LG OLED55", "127.0.0.1", Brand.LG), LgTv.identify("127.0.0.1", phone, it.server.port, nowhere))
    }

    @Test fun pairsAndReusesKey() = Tv().use { fake ->
        val first = open(fake).use { it.credentials }
        assertEquals(Credentials("clave", TvTls.fingerprint(tv.certificate), true, listOf("aa:bb:cc:dd:ee:ff", "aa:bb:cc:dd:ee:00")), first)
        assertFalse(fake.registers.poll()!!.getJSONObject("manifest").has("signatures"))
        open(fake, first).close()
        assertEquals("clave", fake.registers.poll()!!.getString("client-key"))
    }

    @Test fun fallsBackToSignedManifest() {
        Tv(refuseUnsigned = true).use { open(it).close(); assertEquals(2, it.registers.size) }
        Tv(unsignedLacksInput = true).use { open(it).close(); assertEquals(2, it.registers.size) }
    }

    @Test fun rejectedPromptThrowsNotAllowed() {
        Tv(deny = true).use { assertThrows(NotAllowed::class.java) { open(it) } }
        // El TV olvidó la clave: hay que explicarlo en pantalla, no esperar en silencio.
        Tv().use { assertThrows(NotAllowed::class.java) { open(it, Credentials("vieja", null, true)) } }
    }

    @Test fun usesPlainOnlyForTvsThatNeverWereSecure() = Tv(secure = false).use { fake ->
        LgTv.connect("127.0.0.1", phone, null, Recorder(), nowhere, fake.server.port).use { assertEquals(false, it.credentials.secure); assertNull(it.credentials.pin) }
        val before = fake.server.connections.get()
        assertThrows(Exception::class.java) { LgTv.connect("127.0.0.1", phone, Credentials("clave", "00", true), Recorder(), nowhere, fake.server.port) }
        assertEquals(before, fake.server.connections.get())
    }

    @Test fun volumeInBothShapes() {
        for ((nested, expected) in listOf(false to (12 to false), true to (7 to true)))
            Tv(nested = nested).use { val heard = Recorder(); open(it, listener = heard).use { assertEquals(expected, heard.volumes.poll(5, SECONDS)) } }
    }

    @Test fun everyKeyIsMappedOrIgnored() = Tv().use { fake ->
        val buttons = mapOf(
            Key.UP to "UP", Key.DOWN to "DOWN", Key.LEFT to "LEFT", Key.RIGHT to "RIGHT", Key.OK to "ENTER", Key.HOME to "HOME", Key.BACK to "BACK", Key.MENU to "MENU",
            Key.VOLUME_UP to "VOLUMEUP", Key.VOLUME_DOWN to "VOLUMEDOWN", Key.MUTE to "MUTE", Key.REWIND to "REWIND", Key.FORWARD to "FASTFORWARD",
            Key.CHANNEL_UP to "CHANNELUP", Key.CHANNEL_DOWN to "CHANNELDOWN", Key.GUIDE to "GUIDE", Key.INPUT to "INPUT_HUB",
        )
        open(fake).use { lg ->
            for (key in Key.entries) {
                lg.press(key)
                when (key) {
                    Key.POWER -> assertEquals("system/turnOff {}", fake.next())
                    Key.ENTER -> assertEquals("com.webos.service.ime/sendEnterKey {}", fake.next())
                    Key.DELETE -> assertEquals("com.webos.service.ime/deleteCharacters {\"count\":1}", fake.next())
                    Key.PLAY_PAUSE -> assertEquals("type:button\nname:PAUSE\n\n", fake.next())
                    Key.SEARCH -> {}
                    else -> assertEquals("type:button\nname:${buttons[key]}\n\n", fake.next())
                }
            }
            lg.press(Key.PLAY_PAUSE); assertEquals("type:button\nname:PLAY\n\n", fake.next())
            lg.digit(7); assertEquals("type:button\nname:7\n\n", fake.next())
        }
    }

    @Test fun typesUnicodeAndOpensApps() = Tv().use { fake ->
        open(fake).use {
            it.type("ñandú 😀 \"x\"")
            val sent = fake.next()!!
            assertEquals("ñandú 😀 \"x\"", JSONObject(sent.substringAfter(' ')).getString("text"))
            assertTrue(it.open(StreamApp.NETFLIX))
            assertEquals("com.webos.applicationManager/launch {\"id\":\"netflix\"}", fake.next())
            assertFalse(it.open(StreamApp.PRIME))
        }
    }

    /** Sin un campo abierto el texto se pierde: hay que poder avisarlo. */
    @Test fun saysWhetherTheTextHadAPlaceToGo() {
        for (field in listOf(true, false, null)) Tv(field = field).use { fake -> open(fake).use { Thread.sleep(300); assertEquals(field == true, it.type("a")) } }
    }

    /** En reposo algunos LG siguen conectados: apagar otra vez no los enciende. */
    @Test fun powerWakesATvInStandby() {
        for ((state, order) in listOf("Active Standby" to "system/turnOn {}", "Screen Off" to "com.webos.service.tvpower/power/turnOnScreen {}", "Active" to "system/turnOff {}"))
            Tv(power = state).use { fake -> open(fake).use { Thread.sleep(300); it.press(Key.POWER); assertEquals(order, fake.next()) } }
    }

    /** La dirección del mouse que da el TV no puede llevar a otro equipo. */
    @Test fun mouseMessagesAlwaysGoToTheTv() = Tv(inputHost = "192.0.2.1").use { fake ->
        open(fake).use {
            it.move(1, 2); assertEquals("type:move\ndx:1\ndy:2\ndown:0\n\n", fake.next())
            it.click(); assertEquals("type:click\n\n", fake.next())
            it.scroll(-1); assertEquals("type:scroll\ndx:0\ndy:-1\n\n", fake.next())
            it.hold(true); it.move(3, 0); assertEquals("type:move\ndx:3\ndy:0\ndown:1\n\n", fake.next())
            it.hold(false); assertEquals("type:move\ndx:0\ndy:0\ndown:0\n\n", fake.next())
        }
    }

    @Test fun closedByTvNotifiesOnce() = Tv().use { fake ->
        val heard = Recorder()
        open(fake, listener = heard).use {
            fake.server.close()
            assertNotNull(heard.closed.poll(5, SECONDS))
            assertNull(heard.closed.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS))
        }
        Unit
    }
}
