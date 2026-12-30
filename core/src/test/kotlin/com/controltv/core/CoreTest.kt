package com.controltv.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.Signature
import java.util.Base64

class CoreTest {
    @Test fun `un mensaje va y vuelve igual`() {
        val sent = Wire.message(Wire.int(1, 300), Wire.bytes(2, Wire.string(3, "ñandú")))
        val got = Wire.parse(Wire.readFrame(ByteArrayInputStream(Wire.frame(sent))))
        assertEquals(300, got.int(1))
        assertEquals("ñandú", got.nested(2).text(3))
    }

    @Test fun `un mensaje cortado o enorme se rechaza`() {
        assertThrows(IOException::class.java) { Wire.parse(byteArrayOf(0x12, 0x7f, 1)) }
        assertThrows(IOException::class.java) {
            Wire.readFrame(ByteArrayInputStream(byteArrayOf(-1, -1, -1, -1, 0x7f)))
        }
    }

    @Test fun `la identidad se conserva y firma bien`() {
        val folder = Files.createTempDirectory("id").toFile()
        val one = Identity.loadOrCreate(folder)
        assertEquals(one.certificate, Identity.loadOrCreate(folder).certificate)
        one.certificate.verify(one.publicKey)
        one.certificate.checkValidity()
        val token = ByteArray(20) { it.toByte() }
        assertTrue(Signature.getInstance("NONEwithRSA").run {
            initVerify(one.publicKey); update(hex("3021300906052b0e03021a05000414") + token); verify(one.signAdbToken(token))
        })
        folder.deleteRecursively()
    }

    @Test fun `la llave ADB tiene el formato de Android`() {
        val folder = Files.createTempDirectory("id").toFile()
        val id = Identity.loadOrCreate(folder)
        folder.deleteRecursively()
        val raw = Base64.getDecoder().decode(id.adbPublicKey("x").substringBefore(' '))
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(524, raw.size)
        assertEquals(64, b.getInt(0))
        assertEquals(-1, b.getInt(4) * b.getInt(8))            // n0inv * n = -1 (mod 2^32)
        assertEquals(id.publicKey.modulus, BigInteger(1, raw.copyOfRange(8, 264).reversedArray()))
        assertEquals(65537, b.getInt(520))
    }

    private fun reports(bytes: ByteArray) = bytes.toList().chunked(9).map { it.drop(5).map(Byte::toInt) }

    @Test fun `los movimientos se suman y no se pierde nada`() {
        val q = MouseQueue()
        repeat(100) { q.add(5, -3, 0, 0) }
        val all = reports(q.take()!!)
        assertEquals(500, all.sumOf { it[1] })
        assertEquals(-300, all.sumOf { it[2] })
        assertTrue(all.size <= 5)
        assertNull(q.take())
    }

    @Test fun `el clic queda despues del movimiento previo`() {
        val q = MouseQueue()
        q.add(10, 0, 0, 0); q.add(0, 0, 0, 1); q.add(0, 0, 0, 0); q.add(4, 0, 0, 0)
        assertEquals(listOf(listOf(0, 10, 0, 0), listOf(1, 0, 0, 0), listOf(0, 0, 0, 0), listOf(0, 4, 0, 0)), reports(q.take()!!))
    }

    @Test fun `el texto simple pierde solo los acentos`() {
        assertEquals("nandu Que tal?", Typing.plain("ñandú ¿Qué tal?😀"))
    }

    @Test fun `los contadores genericos del 21 no pisan los del campo`() {
        val focus = TextFocus()
        val field = Wire.bytes(2, Wire.message(Wire.int(1, 47), Wire.string(2, "")))
        focus.update(Wire.parse(Wire.bytes(20, Wire.message(Wire.bytes(1, Wire.int(1, 12)), field))))
        focus.update(Wire.parse(Wire.bytes(21, Wire.message(Wire.int(1, 1), Wire.int(2, 1)))))
        assertTrue(focus.active)
        val sent = Wire.parse(focus.insertion("hola")).nested(21)
        assertEquals(12 to 47, sent.int(1) to sent.int(2))
        focus.update(Wire.parse(Wire.bytes(20, Wire.bytes(1, Wire.int(1, 13)))))
        assertFalse(focus.active)
    }

    @Test fun `dos celulares nunca comparten nombre`() {
        val folders = List(2) { Files.createTempDirectory("id").toFile() }
        val names = folders.map { Identity.loadOrCreate(it).certificate.subjectX500Principal.name }
        folders.forEach { it.deleteRecursively() }
        assertNotEquals(names[0], names[1])
    }

    @Test fun `se reconoce que el TV olvido el celular`() {
        fun check(text: String) = asNotPaired(javax.net.ssl.SSLHandshakeException(text)) is NotPaired
        assertTrue(check("Received fatal alert: certificate_unknown"))
        assertTrue(check("error:10000416:SSL routines:OPENSSL_internal:SSLV3_ALERT_CERTIFICATE_UNKNOWN"))
        assertFalse(check("Connection reset by peer"))
    }

    @Test fun `la voz sale completa y sin ningun byte de mas`() {
        val sent = ArrayList<List<Wire.Field>>()
        val voice = Voice(7) { sent += Wire.parse(it) }
        val audio = ByteArray(5_000) { it.toByte() }
        for (from in audio.indices step 1600) audio.copyOfRange(from, minOf(from + 1600, audio.size)).let { voice.write(it, it.size) }
        voice.end()
        assertEquals(audio.toList(), sent.dropLast(1).flatMap { it.single().bytes!!.toList() })
        assertTrue(sent.dropLast(1).all { it.single().number == 31 })
        assertEquals(7, sent.last().nested(32).int(1))
        assertTrue(voice.ended)
    }

    @Test fun `un corte sin explicacion cuenta como rechazo y un TV apagado no`() {
        assertTrue(refused(javax.net.ssl.SSLHandshakeException("connection closed").apply { initCause(java.io.EOFException()) }) is ClosedAtOnce)
        assertTrue(refused(java.net.SocketException("Connection reset")) is ClosedAtOnce)
        assertFalse(refused(java.net.ConnectException("refused")) is ClosedAtOnce)
        assertFalse(refused(java.net.SocketTimeoutException()) is ClosedAtOnce)
        assertTrue(refused(javax.net.ssl.SSLHandshakeException("alert: certificate_unknown")) is NotPaired)
    }

    @Test fun `lee el nombre amigable del TV`() {
        assertEquals("TV \"Niños\"", TvTls.nameIn("""{"locale":"es","name":"TV \"Ni\u00f1os\"","x":1}"""))
        assertNull(TvTls.nameIn("""{"name":""}"""))
    }
}
