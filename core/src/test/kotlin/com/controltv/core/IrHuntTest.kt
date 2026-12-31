package com.controltv.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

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
        assertNull(IrHunt(book, tv, tv::emit, { on }).find(from = 10) { steps += it; if (steps.size == 3) on = false })
        assertEquals(listOf(10, 11, 12), steps)
    }

    @Test fun losingTheTvIsAnError() {
        val tv = tv(0).also { it.broken = true }
        assertThrows(IOException::class.java) { IrHunt(book, tv, tv::emit).find() }
    }

    @Test fun completesTheButtonsByListening() {
        val names = IrHunt.ENOUGH.toList()
        val tv = Tv(names.withIndex().associate { (i, n) -> "NEC 4 ${(0x20 + i).toString(16)}" to heard(n) })
        val hunt = IrHunt(book, tv, tv::emit)
        val hit = IrHunt.Hit(IrSignal.parse("NEC 4 20")!!, heard(names[0]))
        val found = hunt.start(hit)
        hunt.complete(hit, found)
        assertEquals(IrHunt.ENOUGH, found.keys)
        assertEquals("NEC 4 25", found[names[5]]!!.text)
        // Al encontrar el de encendido se envía dos veces: apaga y vuelve a encender.
        assertEquals(2, tv.sent.count { it == found["POWER"]!!.text }.coerceAtLeast(if (names[0] == "POWER") 2 else 0))
    }

    @Test fun extendedCommandsKeepTheirCheck() {
        val tv = Tv(mapOf("NECext 7f00 e41b" to heard("MUTE")))
        val hunt = IrHunt(book, tv, tv::emit)
        val hit = IrHunt.Hit(IrSignal.parse("NECext 7f00 ea15")!!, heard("VOLUME_UP"))
        val found = hunt.start(hit).also { hunt.complete(hit, it) }
        assertEquals("NECext 7f00 e41b", found["MUTE"]?.text)
    }

    @Test fun aServiceKeyStopsTheBlindSearch() {
        val tv = Tv((0..255).associate { "NEC 4 ${it.toString(16)}" to Heard(null, 656, "FACTORY_REST1") })
        val hunt = IrHunt(book, tv, tv::emit)
        val hit = IrHunt.Hit(IrSignal.parse("NEC 4 2")!!, heard("VOLUME_UP"))
        val found = hunt.start(hit)
        assertThrows(IrHunt.ServiceKey::class.java) { hunt.complete(hit, found) }
        assertEquals(1, tv.sent.size)
        assertEquals(setOf("VOLUME_UP"), found.keys)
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
