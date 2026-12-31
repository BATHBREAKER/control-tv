package com.controltv.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory

class IrHuntTest {
    private val book = File("../app/src/main/assets/ir-codes.bin").inputStream().use(IrBook::read)

    /** Un televisor que entiende [keys] y avisa con [late] señales de retraso, como por el Wi-Fi. */
    private inner class Tv(val keys: Map<String, Heard>, val late: Int = 0) : IrEar {
        val sent = mutableListOf<String>()
        private val coming = ArrayDeque<Pair<Int, Heard>>()
        var broken = false
        fun emit(signal: IrSignal) { sent += signal.text; keys[signal.text]?.let { coming += sent.size + late to it } }
        override fun next(timeoutMs: Long): Heard? {
            if (broken) throw IOException()
            if (coming.isEmpty() || (timeoutMs == 0L && coming.first().first > sent.size)) return null
            return coming.removeFirst().second
        }
        override fun close() {}
    }
    private fun heard(name: String, code: Int = 1) = Heard(name, code, null)
    private fun tv(late: Int, vararg keys: Pair<String, Heard>) = Tv(mapOf(*keys), late)

    @Test fun findsAnAddressThatNoKnownRemoteUses() {
        val used = book.candidates(null).flatMap { it.remote.buttons.values }.mapNotNull { it.device }.toSet()
        val free = (0..255).map { "NEC ${it.toString(16)}" }.first { it !in used }
        for (late in 0..5) {
            val tv = tv(late, "$free 15" to heard("VOLUME_UP"))
            val hit = IrHunt(book, tv, tv::emit).find()!!
            assertEquals("$free 15", hit.signal.text)
            assertEquals("VOLUME_UP", hit.heard.button)
        }
    }

    @Test fun theShortSearchTakesMinutesAndNeverRepeats() {
        val all = IrHunt(book, tv(0), {}).short
        assertEquals(all.size, all.toSet().size)
        val minutes = all.sumOf { it.wave().lasts.toLong() } / 60_000_000.0
        assertTrue("$minutes min", minutes < 12)
        println("búsqueda corta: ${all.size} señales, %.1f min".format(minutes))
    }

    @Test fun theBlaupunktMadeByKtcComesFirst() {
        val tv = tv(0, "NECext 404 ea15" to heard("VOLUME_UP"))
        assertEquals("NECext 404 ea15", IrHunt(book, tv, tv::emit).find()!!.signal.text)
        assertTrue(tv.sent.size < 5)
    }

    @Test fun anotherRemoteIsNotAHit() {
        var once = true
        val quiet = tv(0)
        val ear = object : IrEar by quiet { override fun next(timeoutMs: Long) = if (once && quiet.sent.size == 5) { once = false; heard("OK") } else null }
        assertNull(IrHunt(book, ear, quiet::emit).find())
    }

    @Test fun resumesAndStops() {
        val tv = tv(0)
        var on = true
        val steps = mutableListOf<Int>()
        assertNull(IrHunt(book, tv, tv::emit, {}, { on }).find(from = 10) { steps += it; if (steps.size == 3) on = false })
        assertEquals(listOf(10, 11, 12), steps)
    }

    @Test fun losingTheTvIsAnError() {
        val tv = tv(0).also { it.broken = true }
        assertThrows(IOException::class.java) { IrHunt(book, tv, tv::emit).find() }
    }

    private fun hunt(tv: Tv) = IrHunt(book, tv, tv::emit, {})
    private val volume = IrSignal.parse("NEC 4 20")!!

    @Test fun completesTheButtonsByListening() {
        val names = listOf("VOLUME_UP") + (IrHunt.ENOUGH - "VOLUME_UP")
        val tv = Tv(names.withIndex().associate { (i, n) -> "NEC 4 ${(0x20 + i).toString(16)}" to heard(n, i) })
        val found = mutableMapOf("VOLUME_UP" to volume)
        hunt(tv).complete(volume, found, HashSet())
        assertEquals(IrHunt.ENOUGH, found.keys)
        names.forEachIndexed { i, n -> assertEquals(n, "NEC 4 ${(0x20 + i).toString(16)}", found[n]!!.text) }
        assertEquals(2, tv.sent.count { it == found["POWER"]!!.text })   // apaga y vuelve a encender
    }

    /** La tele abre una pantalla y contesta cuando ya salió la señal siguiente. */
    @Test fun aLateAnswerIsGivenToTheRightSignal() {
        val order = Tv(emptyMap()).also { hunt(it).complete(volume, mutableMapOf(), HashSet()) }.sent
        val home = order[3]
        var asked = 0
        val sent = mutableListOf<String>()
        val ear = object : IrEar {
            var waiting = false
            override fun next(timeoutMs: Long): Heard? {
                if (sent.lastOrNull() == home && !waiting) { waiting = true; if (asked++ == 0) return null else { waiting = false; val h = heard("HOME", 9); sent += "-"; return h } }
                if (waiting && sent.last() == order[4]) { waiting = false; sent += "-"; return heard("HOME", 9) }
                return null
            }
            override fun close() {}
        }
        val found = mutableMapOf<String, IrSignal>()
        IrHunt(book, ear, { sent += it.text }, {}).complete(volume, found, HashSet())
        assertEquals(home, found["HOME"]?.text)
    }

    @Test fun turningOffTheTvKeepsThatButtonAndResumes() {
        val tv = Tv(mapOf("NEC 4 2" to heard("POWER", 116), "NEC 4 c3" to heard("OK", 353)))
        val found = mutableMapOf<String, IrSignal>()
        val tried = HashSet<String>()
        val dying = object : IrEar by tv { override fun next(timeoutMs: Long): Heard? = if ("POWER" in found) throw IOException() else tv.next(timeoutMs) }
        assertThrows(IOException::class.java) { IrHunt(book, dying, tv::emit, {}).complete(volume, found, tried) }
        assertEquals("NEC 4 2", found["POWER"]?.text)
        assertTrue(hunt(tv).complete(volume, found, tried))
        assertEquals("NEC 4 c3", found["OK"]?.text)
        assertEquals(2, tv.sent.count { it == "NEC 4 2" })
    }

    @Test fun extendedCommandsKeepTheirCheck() {
        val tv = Tv(mapOf("NECext 404 e41b" to heard("MUTE")))
        val found = mutableMapOf<String, IrSignal>()
        hunt(tv).complete(IrSignal.parse("NECext 404 ea15")!!, found, HashSet())
        assertEquals("NECext 404 e41b", found["MUTE"]?.text)
    }

    @Test fun aServiceKeyStopsAndIsNotRepeated() {
        val tv = Tv((0..255).associate { "NEC 4 ${it.toString(16)}" to Heard(null, 656, "FACTORY_REST1") })
        val tried = HashSet<String>()
        repeat(2) { assertThrows(IrHunt.ServiceKey::class.java) { hunt(tv).complete(volume, mutableMapOf(), tried) } }
        assertEquals(2, tv.sent.toSet().size)
    }

    /** Líneas de un Blaupunkt 32TBKGHD: no anuncia estas teclas, pero sí las cumple. */
    @Test fun hearsTheVolumeKeysThatTheTvKeepsToItself() {
        fun line(dir: String) = "12-31 00:24:56:571 adjustSuggestedStreamVolume(sugg:USE_DEFAULT_STREAM_TYPE dir:$dir flags:0x1005) from android/WindowManager uid:1000\r"
        assertEquals(listOf(115, 114, 113, null), listOf("ADJUST_RAISE", "ADJUST_LOWER", "ADJUST_TOGGLE_MUTE", "ADJUST_SAME").map { AdbEar.volume(line(it)) })
        assertNull(AdbEar.volume(""))
    }

    @Test fun joinsBothWaysOfListening() {
        val folder = createTempDirectory("tele").toFile()
        File(folder, "conocido").writeText("")
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) { runCatching { FakeTv.adb(server.accept(), folder) } }
            val adb = Adb.connect("127.0.0.1", Identity.loadOrCreate(createTempDirectory("adb").toFile()), "prueba", port = server.localPort)
            AdbEar(adb).use { ear ->
                val keys = File(folder, "teclas")
                val volume = File(folder, "volumen")
                assertNull(ear.next(300))
                volume.appendText("12-31 00:24:49:165 adjustSuggestedStreamVolume(sugg:X dir:ADJUST_TOGGLE_MUTE flags:0x1005) from a\r\n")
                assertEquals("MUTE", ear.next(3000)?.button)
                keys.appendText("/dev/input/event0: 0001 00cc 00000001\r\n")
                assertEquals("MENU", ear.next(3000)?.button)
            }
        }
    }

    @Test fun readsWhatTheTvSays() {
        assertEquals(115, AdbEar.key("/dev/input/event0: 0001 0073 00000001\r"))
        assertNull(AdbEar.key("/dev/input/event0: 0001 0073 00000000"))
        assertNull(AdbEar.key("/dev/input/event0: 0004 0004 00000015"))
        assertNull(AdbEar.key("add device 1: /dev/input/event0"))
        assertEquals("VOLUME_UP", AdbEar.layout("# algo\nkey 115   VOLUME_UP\nkey 466   F1   FUNCTION\r\n")[115])
        assertEquals("NETFLIX", AdbEar.extras("""<key scancode="758" label="KEYCODE_NETFLIX" keycode="3001"/>""")[758])
    }
}
