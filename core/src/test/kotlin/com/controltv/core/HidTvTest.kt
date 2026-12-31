package com.controltv.core

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class HidTvTest {
    private val sent = mutableListOf<Pair<Int, List<Int>>>()
    private var works = true
    private var closed = 0
    private val tv = HidTv("AA:BB", { id, data -> sent += id to data.map(Byte::toInt); works }, { closed++ }, {})

    private fun reports(id: Int) = sent.filter { it.first == id }.map { it.second }
    /** Lo que vería el televisor: la tecla, con mayúscula o no, de cada pulsación. */
    private fun typed() = reports(HidTv.KEYBOARD).filter { it[2] != 0 }.map { it[0] to it[2] }

    /** Recorre el descriptor y suma los bits que declara cada reporte. */
    @Test fun theDescriptorMatchesTheReports() {
        val bits = mutableMapOf<Int, Int>()
        var size = 0; var count = 0; var id = 0; var open = 0; var i = 0
        val d = HidTv.descriptor
        while (i < d.size) {
            val head = d[i].toInt() and 0xff
            val length = listOf(0, 1, 2, 4)[head and 3]
            val value = (0 until length).sumOf { (d[i + 1 + it].toInt() and 0xff) shl (8 * it) }
            when (head and 0xfc) {
                0x74 -> size = value
                0x94 -> count = value
                0x84 -> id = value
                0x80 -> bits.merge(id, size * count, Int::plus)
                0xa0 -> open++
                0xc0 -> open--
            }
            i += 1 + length
        }
        assertEquals(0, open)
        assertEquals(mapOf(HidTv.KEYBOARD to 64, HidTv.MEDIA to 16, HidTv.MOUSE to 32), bits)
        tv.press(Key.UP); tv.press(Key.OK); tv.click()
        sent.forEach { (report, data) -> assertEquals(bits[report], data.size * 8) }
    }

    @Test fun everyKeyIsPressedAndReleased() {
        Key.entries.filter { it != Key.INPUT }.forEach { key ->
            sent.clear()
            tv.press(key)
            assertEquals("$key", 2, sent.size)
            assertTrue("$key", sent[0].second.any { it != 0 })
            assertTrue("$key", sent[1].second.all { it == 0 })
        }
        sent.clear()
        tv.press(Key.INPUT)   // no existe como tecla: no se manda otra cosa
        assertEquals(0, sent.size)
        assertFalse("INPUT" in HidTv.available)
        assertFalse(StreamApp.entries.any { it.name in HidTv.available })
    }

    @Test fun mediaKeysUseTheirStandardCodes() {
        listOf(Key.VOLUME_UP, Key.BACK, Key.HOME, Key.OK).forEach(tv::press)
        assertEquals(listOf(0xe9, 0x224, 0x223, 0x41), reports(HidTv.MEDIA).filter { it != listOf(0, 0) }.map { (it[0] and 0xff) or (it[1] shl 8) })
    }

    @Test fun typesLettersCapitalsAndSymbols() {
        assertTrue(tv.type("aZ 1@"))
        assertEquals(listOf(0 to 0x04, 2 to 0x1d, 0 to 0x2c, 0 to 0x1e, 2 to 0x1f), typed())
        // Entre dos letras iguales se suelta la tecla; si no, el TV vería una sola.
        sent.clear()
        tv.type("ll")
        assertEquals(listOf(0x0f, 0, 0x0f, 0), sent.map { it.second[2] })
    }

    @Test fun everySimpleCharacterHasItsOwnKey() {
        val all = (' '..'~').joinToString("")
        tv.type(all)
        assertEquals(all.length, typed().toSet().size)
    }

    @Test fun accentsAreSimplified() {
        tv.type("ñá")
        assertEquals(listOf(0 to 0x11, 0 to 0x04), typed())
        assertFalse(tv.type("😀"))
    }

    @Test fun digitsAreKeys() {
        tv.digit(1); tv.digit(0)
        assertEquals(listOf(0 to 0x1e, 0 to 0x27), typed())
    }

    @Test fun longMovesAreSplitAndKeepTheButton() {
        tv.move(300, -10)
        assertEquals(300, reports(HidTv.MOUSE).sumOf { it[1] })
        assertEquals(-10, reports(HidTv.MOUSE).sumOf { it[2] })
        sent.clear()
        tv.hold(true); tv.move(5, 5); tv.hold(false); tv.scroll(-2)
        assertEquals(listOf(listOf(1, 0, 0, 0), listOf(1, 5, 5, 0), listOf(0, 0, 0, 0), listOf(0, 0, 0, -2)), reports(HidTv.MOUSE))
    }

    @Test fun aFailedKeyIsReported() {
        works = false
        assertThrows(IOException::class.java) { tv.press(Key.OK) }
        assertThrows(IOException::class.java) { tv.type("a") }
        tv.move(1, 1)   // el mouse no interrumpe: la caída se avisa por otro lado
        tv.close(); tv.close()
        assertEquals(1, closed)
    }
}
