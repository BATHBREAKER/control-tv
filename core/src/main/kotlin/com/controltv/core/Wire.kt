package com.controltv.core

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** Lo mínimo de protobuf que usa Android TV Remote v2. */
object Wire {
    class Field(val number: Int, val value: Long, val bytes: ByteArray?)

    private const val MAX_FRAME = 1 shl 20

    private fun varint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (v and 0x7fL.inv() != 0L) {
            out.write((v.toInt() and 0x7f) or 0x80)
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    fun int(number: Int, value: Int): ByteArray = ByteArrayOutputStream().also {
        varint(it, (number shl 3).toLong())
        varint(it, value.toLong())
    }.toByteArray()

    fun bytes(number: Int, value: ByteArray): ByteArray = ByteArrayOutputStream().also {
        varint(it, ((number shl 3) or 2).toLong())
        varint(it, value.size.toLong())
        it.write(value)
    }.toByteArray()

    fun string(number: Int, value: String) = bytes(number, value.toByteArray())

    fun message(vararg parts: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> parts.forEach(out::write) }.toByteArray()

    /** Un mensaje con su longitud delante, listo para enviar en una sola escritura. */
    fun frame(message: ByteArray): ByteArray = ByteArrayOutputStream().also {
        varint(it, message.size.toLong())
        it.write(message)
    }.toByteArray()

    fun readFrame(input: InputStream): ByteArray {
        var size = 0L
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw EOFException("conexión cerrada")
            size = size or ((b and 0x7f).toLong() shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 28) throw IOException("longitud inválida")
        }
        if (size > MAX_FRAME) throw IOException("mensaje demasiado grande")
        return input.readExactly(size.toInt())
    }

    fun parse(data: ByteArray): List<Field> {
        val fields = ArrayList<Field>()
        var at = 0
        fun need(count: Int) { if (count < 0 || count > data.size - at) throw IOException("mensaje cortado") }
        fun read(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                need(1)
                val b = data[at++].toInt()
                value = value or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return value
                shift += 7
                if (shift > 63) throw IOException("número inválido")
            }
        }
        while (at < data.size) {
            val tag = read()
            val number = (tag ushr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> fields += Field(number, read(), null)
                1 -> { need(8); at += 8 }
                2 -> {
                    val size = read().toInt()
                    need(size)
                    fields += Field(number, 0, data.copyOfRange(at, at + size))
                    at += size
                }
                5 -> { need(4); at += 4 }
                else -> throw IOException("campo desconocido")
            }
        }
        return fields
    }
}

fun List<Wire.Field>.has(number: Int) = any { it.number == number }
fun List<Wire.Field>.int(number: Int): Int = lastOrNull { it.number == number }?.value?.toInt() ?: 0
fun List<Wire.Field>.text(number: Int): String? = lastOrNull { it.number == number }?.bytes?.toString(Charsets.UTF_8)
fun List<Wire.Field>.nested(number: Int): List<Wire.Field> =
    lastOrNull { it.number == number }?.bytes?.let(Wire::parse) ?: emptyList()

internal fun InputStream.readExactly(count: Int): ByteArray {
    val out = ByteArray(count)
    var at = 0
    while (at < count) {
        val n = read(out, at, count - at)
        if (n < 0) throw EOFException("conexión cerrada")
        at += n
    }
    return out
}
