package com.controltv.core

import com.controltv.core.WebSocketTest.Companion.phone
import com.controltv.core.WebSocketTest.Companion.tv
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.ClassRule
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS

class VidaaTvTest {
    companion object { @ClassRule @JvmField val folder = WebSocketTest.folder }

    private fun open(fake: FakeVidaa, listener: SmartTv.Listener = Recorder()) = VidaaTv.connect("127.0.0.1", phone, listener, fake.port)
    private fun FakeVidaa.next() = seen.poll(5, SECONDS)!!

    @Test fun identifiesTv() = FakeVidaa().use {
        assertEquals(TvInfo("vidaa-127.0.0.1", "Hisense o Riviera", "127.0.0.1", Brand.VIDAA), VidaaTv.identify("127.0.0.1", phone, it.port))
    }

    /** Cada celular con su nombre: el televisor corta al primero si llega otro con el mismo. */
    @Test fun signsInWithItsOwnName() = FakeVidaa().use { fake ->
        open(fake).close()
        val (client, user, password) = fake.clients.poll()!!.split(" ")
        assertTrue(client, client.matches(Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}\\\$normal")))
        assertEquals("hisenseservice multimqttservice", "$user $password")
    }

    @Test fun everyKeyIsMappedOrIgnored() = FakeVidaa().use { fake ->
        val codes = mapOf(
            Key.UP to "UP", Key.DOWN to "DOWN", Key.LEFT to "LEFT", Key.RIGHT to "RIGHT", Key.OK to "OK", Key.ENTER to "OK", Key.HOME to "HOME", Key.BACK to "RETURNS",
            Key.MENU to "MENU", Key.VOLUME_UP to "VOLUMEUP", Key.VOLUME_DOWN to "VOLUMEDOWN", Key.MUTE to "MUTE", Key.POWER to "POWER", Key.PLAY_PAUSE to "PAUSE",
            Key.REWIND to "BACK", Key.FORWARD to "FORWARDS", Key.CHANNEL_UP to "CHANNELUP", Key.CHANNEL_DOWN to "CHANNELDOWN", Key.GUIDE to "GUIDE", Key.INPUT to "SOURCE",
        )
        open(fake).use { vidaa ->
            val client = fake.clients.poll()!!.substringBefore(' ')
            for (key in Key.entries) {
                vidaa.press(key)
                if (key != Key.DELETE && key != Key.SEARCH) assertEquals("/remoteapp/tv/remote_service/$client/actions/sendkey" to "KEY_${codes[key]}", fake.next())
            }
            vidaa.press(Key.PLAY_PAUSE); assertEquals("KEY_PLAY", fake.next().second)
            vidaa.digit(0); assertEquals("KEY_0", fake.next().second)
        }
    }

    @Test fun opensOnlyInstalledApps() = FakeVidaa().use { fake ->
        open(fake).use {
            assertTrue(it.open(StreamApp.YOUTUBE))
            val (topic, data) = fake.next()
            assertTrue(topic.endsWith("/actions/launchapp"))
            assertEquals(mapOf("name" to "YouTube", "url" to "youtube", "urlType" to 37, "storeType" to 0, "appId" to "2"), JSONObject(data).toMap())
            assertFalse(it.open(StreamApp.DISNEY))   // figura, pero desinstalada
            assertFalse(it.open(StreamApp.PRIME))
        }
    }

    /** No saber qué apps hay no es lo mismo que no tenerlas. */
    @Test fun missingAppListIsAFailure() = FakeVidaa(apps = null).use { fake ->
        open(fake).use { assertThrows(IOException::class.java) { it.open(StreamApp.NETFLIX) } }
        Unit
    }

    @Test fun sendsTextWithoutPromisingItArrived() = FakeVidaa().use { fake ->
        open(fake).use {
            assertFalse(it.type("ñandú \"x\""))
            val (topic, data) = fake.next()
            assertTrue(topic.endsWith("/ui_service/" + topic.split('/')[4] + "/actions/sendtext"))
            assertEquals("ñandú \"x\"", JSONObject(data).getString("text"))
        }
    }

    @Test fun reportsVolumeAndSurvivesOddMessages() = FakeVidaa().use { fake ->
        val heard = Recorder()
        open(fake, heard).use {
            assertEquals(49 to false, heard.volumes.poll(5, SECONDS))
            val topic = "/remoteapp/mobile/broadcast/platform_service/actions/volumechange"
            for (odd in listOf("", "x", "[]", """{"volume_type":2,"volume_value":1}""")) fake.broadcast(topic, odd)
            fake.broadcast("/remoteapp/mobile/broadcast/ui_service/state", "{}")
            fake.broadcast(topic, """{"volume_type":0,"volume_value":50}""" + " ".repeat(20_000))
            assertEquals(50 to false, heard.volumes.poll(5, SECONDS))
        }
    }

    /** Los VIDAA nuevos aparecen en la lista para poder explicar por qué no funcionan. */
    @Test fun newerTvsAreFoundButNotSupported() {
        FakeVidaa(answer = { 5 }).use {
            assertEquals(Brand.VIDAA, VidaaTv.identify("127.0.0.1", phone, it.port)?.brand)
            assertThrows(NotSupported::class.java) { open(it) }
        }
        FakeVidaa(asksPin = true).use { assertThrows(NotSupported::class.java) { open(it) } }
        FakeWs(tv) { }.use { secure ->
            assertEquals(Brand.VIDAA, VidaaTv.identify("127.0.0.1", phone, secure.port)?.brand)
            assertThrows(NotSupported::class.java) { VidaaTv.connect("127.0.0.1", phone, Recorder(), secure.port) }
        }
    }

    /** Tras cortar la sesión, el televisor pasa unos segundos sin aceptar otra: no es una versión sin soporte. */
    @Test fun busyTvIsNotUnsupported() {
        for (code in listOf(null, 3)) FakeVidaa(answer = { code }).use {
            val error = assertThrows(IOException::class.java) { open(it) }
            assertFalse(error is NotSupported)
        }
    }

    @Test fun otherDevicesAreNotTvs() {
        val closed = ServerSocket(0).use { it.localPort }
        val mute = ServerSocket(0)
        FakeWs(answer = { "HTTP/1.1 200 OK\r\n\r\nhola" }) { }.use { web ->
            val start = System.nanoTime()
            for (port in listOf(closed, mute.localPort, web.port)) assertNull(VidaaTv.identify("127.0.0.1", phone, port))
            assertTrue((System.nanoTime() - start) / 1e9 < 10)
        }
        mute.close()
    }

    @Test fun closedByTvNotifiesOnce() = FakeVidaa().use { fake ->
        val heard = Recorder()
        open(fake, heard).use {
            fake.drop()
            assertNotNull(heard.closed.poll(5, SECONDS))
            assertNull(heard.closed.poll(300, MILLISECONDS))
        }
        Unit
    }

    @Test fun closingIsSilent() = FakeVidaa().use { fake ->
        val heard = Recorder()
        open(fake, heard).close()
        assertNull(heard.closed.poll(500, MILLISECONDS))
        Unit
    }
}
