package com.controltv.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class IrTest {
    private fun wave(text: String, toggle: Boolean = false) = IrSignal.parse(text)!!.wave(toggle)
    /** Lee los bits de una señal que distingue por el silencio, el primero a la izquierda. */
    private fun bits(wave: Wave, short: Int) = wave.times.drop(2).dropLast(2).chunked(2).joinToString("") { if (it[1] > short * 3 / 2) "1" else "0" }

    @Test fun aSharedRemoteReadsBackTheSame() {
        val names = Key.entries.map { it.name }.filter { it !in setOf("ENTER", "DELETE", "SEARCH") } + ('0'..'9').map { "$it" } + StreamApp.entries.map { it.name } + listOf("PLAY", "PAUSE")
        val remote = IrRemote(names.withIndex().associate { (i, name) -> name to IrSignal.of("NECext", 0x404, (i or ((i.inv() and 0xFF) shl 8)).toLong())!! } + ("OK" to IrSignal.raw(38000, listOf(9000, 4500, 560, 560, 560, 1690))!!))
        assertEquals(remote.buttons.toSortedMap(), IrRemote.fromFile(remote.toFile())!!.buttons.toSortedMap())
        assertTrue(IrRemote(mapOf("MUTE" to IrSignal.parse("NECext 404 ea15")!!)).toFile().contains("address: 04 04 00 00\ncommand: 15 EA 00 00"))
    }

    @Test fun nec() {
        val w = wave("NEC 4 2")
        assertEquals(38000, w.hz)
        assertEquals(listOf(9000, 4500, 560, 560, 560, 560, 560, 1690), w.times.take(8))
        assertEquals("00100000" + "11011111" + "01000000" + "10111111", bits(w, 560))
        assertEquals("0000000011111110" + "0111100010000111", bits(wave("NECext 7f00 e11e"), 560))
        assertEquals(42, bits(wave("NEC42 11c 10"), 560).length)
    }

    @Test fun samsungRepeatsTheAddress() = assertEquals("11100000" + "11100000" + "11100000" + "00011111", bits(wave("Samsung32 7 7"), 550))

    @Test fun sonySendsThreeTimesEvery45ms() {
        val w = wave("SIRC 1 12")
        assertEquals(40000, w.hz)
        assertEquals(135_000, w.lasts)
        assertEquals("0100100" + "10000", w.times.take(26).drop(2).chunked(2).joinToString("") { if (it[0] == 1200) "1" else "0" })
        assertEquals(w.times.take(26), w.times.slice(26 until 52))
    }

    @Test fun rc5ChangesOnlyItsToggleBit() {
        // Dirección 0, volumen + (16).
        assertEquals(listOf(889, 889, 1778, 889, 889, 889, 889, 889, 889, 889, 889, 889, 889, 889, 889, 1778, 1778, 889, 889, 889, 889, 889, 889), wave("RC5 0 10").times.dropLast(1))
        assertFalse(wave("RC5 0 10", true).times.contentEquals(wave("RC5 0 10").times))
        assertFalse(wave("RC6 0 10", true).times.contentEquals(wave("RC6 0 10").times))
        assertTrue(wave("NEC 4 2", true).times.contentEquals(wave("NEC 4 2").times))
    }

    @Test fun everyWaveEndsInSilenceAndFitsAndroid() {
        for (text in listOf("NEC 4 2", "NECext 7f00 e11e", "NEC42 11c 10", "NEC42ext 11c 10", "Samsung32 7 7", "RCA f 54", "Pioneer aa a", "Kaseikyo 41200200 20", "SIRC 1 12", "SIRC15 97 12", "SIRC20 1a5a 12", "RC5 0 10", "RC5X 13 10", "RC6 0 10", "RAW 38000 9000 4500 560 560 560 1690 560")) {
            val w = wave(text)
            assertEquals(text, 0, w.times.size % 2)
            assertTrue(text, w.times.all { it > 0 } && w.times.last() > 9000 && w.lasts < 2_000_000)
        }
    }

    @Test fun badSignalsAreRejected() {
        for (text in listOf("", "NEC", "NEC x y", "Otro 1 2", "RAW 38000", "RAW 0 1 2 3 4 5 6", "RAW 38000 1 2 3 4 5 -6", "RAW 38000 1 2 3 4 5 1999999", "RAW 38000 " + "9000 ".repeat(300)))
            assertNull(text, IrSignal.parse(text))
    }

    private val file = """
        Filetype: IR signals file
        Version: 1
        # comentario: con dos puntos
        name: Exit
        type: parsed
        protocol: NEC
        address: 04 00 00 00
        command: 5B 00 00 00
        #
        name: Vol_up
        type: parsed
        protocol: NECext
        address: 00 7F 00 00
        command: 1E E1 00 00
        #
        name: Back
        type: parsed
        protocol: NEC
        address: 04 00 00 00
        command: 28 00 00 00
        #
        name: Raro
        type: parsed
        protocol: NEC
        address: 04 00 00 00
        command: 01 00 00 00
        #
        name: Mute
        type: raw
        frequency: 38000
        duty_cycle: 0.330000
        data: 9000 4500 560 560 560 1690 560
        #
        name: Power
        type: parsed
        protocol: Inventado
        address: 04 00 00 00
        command: 08 00 00 00
    """.trimIndent()

    @Test fun readsFlipperFiles() {
        for (text in listOf(file, file.replace("\n", "\r\n"))) {
            val remote = IrRemote.fromFile(text)!!
            // «Back» gana a «Exit» aunque venga después.
            assertEquals(mapOf("BACK" to "NEC 4 28", "MUTE" to "RAW 38000 9000 4500 560 560 560 1690 560", "VOLUME_UP" to "NECext 7f00 e11e"), remote.buttons.mapValues { it.value.text })
            assertEquals(remote.buttons, IrRemote.load(remote.save()).buttons)
        }
        for (junk in listOf("", "hola", "name: Power", "\u0000\u0001", "name: Power\ntype: raw\nfrequency: x\ndata: 1")) assertNull(IrRemote.fromFile(junk))
    }

    private fun remote(vararg buttons: Pair<String, Int>) = IrRemote(buttons.associate { (name, code) -> name to IrSignal.of("NEC", 1, code.toLong())!! })
    private fun candidate(remote: IrRemote, weight: Int = 1, tier: Int = 0, brand: String = "A") = IrBook.Candidate(remote, weight, tier, brand)
    private fun IrFinder.code() = signal!!.text.substringAfterLast(' ').toInt(16)

    @Test fun findsTheRemoteAskingOnlyWhatDiffers() {
        val finder = IrFinder(listOf(
            candidate(remote("VOLUME_UP" to 1, "MUTE" to 2, "POWER" to 3)),
            candidate(remote("VOLUME_UP" to 4, "MUTE" to 5, "POWER" to 6, "OK" to 7), 3),
            candidate(remote("VOLUME_UP" to 4, "MUTE" to 5, "POWER" to 8, "OK" to 7, "UP" to 9)),
        ))
        assertEquals("VOLUME_UP", finder.button); assertEquals(4, finder.code())   // la más repetida primero
        finder.yes()
        assertEquals("POWER", finder.button)   // en silencio coinciden: no se pregunta
        assertTrue(finder.no()); assertEquals(8, finder.code())
        finder.yes()
        assertTrue(finder.found)
        assertEquals(setOf("VOLUME_UP", "MUTE", "POWER", "OK", "UP"), finder.result().buttons.keys)
        assertEquals("NEC 1 8", finder.result().buttons["POWER"]!!.text)
    }

    @Test fun nothingWorks() {
        val finder = IrFinder(listOf(candidate(remote("VOLUME_UP" to 1, "POWER" to 2)), candidate(remote("VOLUME_UP" to 3, "POWER" to 2))))
        assertTrue(finder.no()); finder.previous(); assertEquals(0, finder.index)
        assertTrue(finder.no()); assertFalse(finder.no())
        assertTrue(finder.exhausted); assertFalse(finder.found)
        assertTrue(IrFinder(emptyList()).exhausted)
    }

    /** Al terminar las más probables se puede seguir con el resto, sin repetir. */
    @Test fun goesOnWithTheSignalsLeft() {
        val finder = IrFinder((1..200).map { candidate(remote("VOLUME_UP" to it)) })
        assertEquals(150, finder.options.size); assertEquals(50, finder.untried)
        while (finder.no()) Unit
        assertTrue(finder.exhausted); assertEquals(50, finder.untried)
        val last = finder.code()
        finder.more()
        assertFalse(finder.exhausted); assertEquals(150, finder.index); assertEquals(200, finder.options.size); assertNotEquals(last, finder.code())
        while (finder.no()) Unit
        assertTrue(finder.exhausted); assertEquals(0, finder.untried)
    }

    /** Quien ya probó las primeras puede saltarlas. */
    @Test fun canJumpToTheSignalsLeft() {
        val finder = IrFinder((1..200).map { candidate(remote("VOLUME_UP" to it, "POWER" to it)) })
        finder.more()
        assertEquals(150, finder.index); assertEquals(0, finder.untried); assertFalse(finder.exhausted)
        finder.more(); assertEquals(150, finder.index)
        finder.previous(); assertEquals(149, finder.index)
        finder.yes()
        assertTrue(finder.found); assertEquals(0, finder.untried)
    }

    @Test fun goesBackToWhereItWas() {
        fun finder() = IrFinder((1..200).map { candidate(remote("VOLUME_UP" to it)) })
        assertEquals(40, finder().also { it.goTo(40) }.index)
        val far = finder().also { it.goTo(170) }
        assertEquals(170, far.index); assertEquals(200, far.options.size); assertEquals(171, far.code())
        assertEquals(199, finder().also { it.goTo(9999) }.index)
        IrFinder(emptyList()).goTo(3)
    }

    /** Un control sin «subir volumen» se prueba por otro botón. */
    @Test fun remotesWithoutVolumeAreTriedToo() {
        val finder = IrFinder(listOf(candidate(remote("VOLUME_UP" to 1, "MUTE" to 2)), candidate(remote("MUTE" to 3, "OK" to 4))))
        assertEquals("VOLUME_UP", finder.button)
        assertFalse(finder.no())
        assertEquals("MUTE", finder.button); assertEquals(3, finder.code()); assertEquals(1, finder.options.size)
        finder.yes()
        assertTrue(finder.found); assertEquals(setOf("MUTE", "OK"), finder.result().buttons.keys)
    }

    /** Un botón que falla con todas sus señales no se muestra; uno que no se pudo comprobar, sí. */
    @Test fun failedButtonsAreDroppedAndSkippedOnesKept() {
        fun finder() = IrFinder(listOf(candidate(remote("VOLUME_UP" to 1, "MUTE" to 2)), candidate(remote("VOLUME_UP" to 1, "MUTE" to 3)))).also { it.yes() }
        assertFalse("MUTE" in finder().also { it.no(); it.no() }.also { assertTrue(it.found) }.result().buttons)
        assertTrue("MUTE" in finder().also { it.skip() }.result().buttons)
    }

    @Test fun bookKeepsRemotesAndKnowsEcuador() {
        val text = IrBook.write(mapOf("RCA" to listOf(remote("VOLUME_UP" to 1), remote("VOLUME_UP" to 1)), "Otra" to listOf(remote("VOLUME_UP" to 2)), "Otra más" to listOf(remote("VOLUME_UP" to 2))))
        val book = IrBook.read(ByteArrayInputStream(ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray()))
        assertEquals(2, book.candidates("RCA").single().weight)
        assertTrue(book.names.containsAll(listOf("Indurama", "Riviera", "RCA")))
        assertNull(book.startsWith("RCA")); assertEquals(listOf("RCA"), book.startsWith("Indurama"))
        assertEquals(1, IrFinder(book.candidates("Indurama")).code())   // primero la emparentada
        assertEquals(2, IrFinder(book.candidates(null)).code())         // sin marca, la que usan más marcas
    }

    /** Lo que ya funcionó en un televisor real de la marca va antes que las suposiciones. */
    @Test fun whatWorkedOnARealTvGoesFirst() {
        val real = IrRemote(mapOf("VOLUME_UP" to IrSignal.parse("NEC 40 1a")!!))
        val text = IrBook.write(mapOf("Hisense" to listOf(remote("VOLUME_UP" to 1)), "RCA" to listOf(remote("VOLUME_UP" to 2)), "Otra" to listOf(real)))
        val book = IrBook.read(ByteArrayInputStream(ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray()))
        assertEquals(listOf("NEC 40 1a", "NEC 1 1", "NEC 1 2"), IrFinder(book.candidates("Riviera")).options.map { it.text })
    }

    /** KTC fabrica televisores Blaupunkt: primero los códigos propios y después los del fabricante. */
    @Test fun aBrandAlsoTriesItsManufacturer() {
        val text = IrBook.write(mapOf("Blaupunkt" to listOf(remote("VOLUME_UP" to 1)), "KTC" to listOf(remote("VOLUME_UP" to 2)), "Otra" to listOf(remote("VOLUME_UP" to 3))))
        val book = IrBook.read(ByteArrayInputStream(ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray()))
        assertEquals(listOf("Blaupunkt", "KTC"), book.candidates("Blaupunkt").map { it.brand })
        assertEquals(1, IrFinder(book.candidates("Blaupunkt")).code()); assertEquals(2, IrFinder(book.candidates("KTC")).code())
        assertNull(book.startsWith("Blaupunkt"))
        assertEquals(1, book.names.count { it == "KTC" })
        assertEquals(1, book.candidates("Otra").size)
    }

    /** Arreglar un botón: las señales de los controles más parecidos primero, y nunca la que ya falló ni las de otro aparato. */
    @Test fun findsOtherSignalsForOneButton() {
        fun other(code: Long) = IrSignal.of("NEC", 9, code)!!
        val text = IrBook.write(mapOf(
            "A" to listOf(remote("VOLUME_UP" to 1, "MUTE" to 2, "OK" to 3)),
            "B" to listOf(remote("VOLUME_UP" to 1, "OK" to 5), remote("VOLUME_UP" to 1, "OK" to 5)),
            "C" to listOf(remote("VOLUME_UP" to 1, "MUTE" to 2, "OK" to 6)),
            "D" to listOf(remote("OK" to 2)),
            "E" to listOf(IrRemote(mapOf("VOLUME_UP" to other(1), "OK" to other(7)))),
            "F" to listOf(IrRemote(remote("VOLUME_UP" to 1, "MUTE" to 2).buttons + ("OK" to other(8)))),
        ))
        val book = IrBook.read(ByteArrayInputStream(ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray()))
        val mine = remote("VOLUME_UP" to 1, "MUTE" to 2, "OK" to 3)
        assertEquals(listOf("NEC 1 6", "NEC 9 8", "NEC 1 5", "NEC 1 2"), book.alternatives(mine, "OK").map { it.text })
        assertEquals(emptyList<IrSignal>(), book.alternatives(mine, "HOME"))
        val fixed = IrRemote.load(mine.with("OK", IrSignal.parse("NEC 1 6")!!).save())
        assertEquals("NEC 1 6", fixed.buttons["OK"]!!.text); assertEquals("NEC 1 1", fixed.buttons["VOLUME_UP"]!!.text)
    }

    @Test fun asksForOkWhenRemotesDiffer() {
        val finder = IrFinder(listOf(candidate(remote("VOLUME_UP" to 1, "OK" to 2), 2), candidate(remote("VOLUME_UP" to 1, "OK" to 3))))
        finder.yes()
        assertEquals("OK", finder.button)
        finder.no(); finder.yes()
        assertTrue(finder.found); assertEquals("NEC 1 3", finder.result().buttons["OK"]!!.text)
    }

    @Test fun tvSendsWhatTheRemoteHas() {
        val sent = mutableListOf<Wave>()
        val remote = remote("PLAY" to 1, "PAUSE" to 2, "OK" to 3, "7" to 4, "NETFLIX" to 5)
        assertTrue(Key.PLAY_PAUSE.name in remote.available)
        IrTv(remote) { sent += it }.use { tv ->
            tv.press(Key.PLAY_PAUSE); tv.press(Key.PLAY_PAUSE); tv.press(Key.ENTER); tv.digit(7)
            assertTrue(tv.open(StreamApp.NETFLIX)); assertFalse(tv.open(StreamApp.DISNEY))
            tv.press(Key.UP)
        }
        fun code(n: Int) = wave("NEC 1 $n").times.toList()
        assertEquals(listOf(2, 1, 3, 4, 5).map(::code), sent.map { it.times.toList() })
    }
}
