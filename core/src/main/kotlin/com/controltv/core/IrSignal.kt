package com.controltv.core

/** Lo que envía el emisor: frecuencia y duraciones en microsegundos, encendido y apagado alternados. */
class Wave(val hz: Int, val times: IntArray) { val lasts get() = times.sum() }

/** Una señal de control remoto. [text] la guarda entera: «NEC 4 2», o «RAW 38000 9000 4500 …» si no se conoce su protocolo. */
class IrSignal private constructor(val text: String) {
    override fun equals(other: Any?) = other is IrSignal && other.text == text
    override fun hashCode() = text.hashCode()
    override fun toString() = text
    /** Protocolo y dirección, iguales en todos los botones de un control; null en las señales crudas. */
    val device get() = if (text.startsWith("RAW")) null else text.substringBeforeLast(' ')

    /** [toggle] se alterna en cada pulsación nueva: sin eso, RC5 y RC6 toman dos toques como uno. */
    fun wave(toggle: Boolean = false): Wave {
        val parts = text.split(' ')
        if (parts[0] == "RAW") return Wave(parts[1].toInt(), closed(parts.drop(2).map(String::toInt)))
        val address = parts[1].toLong(16)
        val command = parts[2].toLong(16)
        val low = address and 0xFF
        fun pair(value: Long, bits: Int) = value or ((value.inv() and ((1L shl bits) - 1)) shl bits)
        return when (parts[0]) {
            "NEC" -> nec(pair(low, 8) or (pair(command and 0xFF, 8) shl 16), 32)
            "NECext" -> nec((address and 0xFFFF) or ((command and 0xFFFF) shl 16), 32)
            "NEC42" -> nec(pair(address and 0x1FFF, 13) or (pair(command and 0xFF, 8) shl 26), 42)
            "NEC42ext" -> nec((address and 0x3FFFFFF) or ((command and 0xFFFF) shl 26), 42)
            "Samsung32" -> Wave(38000, spaced(4500, 4500, 550, 550, 1650, low or (low shl 8) or (pair(command and 0xFF, 8) shl 16), 32))
            "RCA" -> Wave(38000, spaced(4000, 4000, 500, 1000, 2000, ((address and 15) or ((command and 0xFF) shl 4)).let { pair(it, 12) }, 24))
            "Pioneer" -> Wave(40000, twice(spaced(8500, 4225, 500, 500, 1500, pair(low, 8) or (pair(command and 0xFF, 8) shl 16), 32, 26_000)))
            "Kaseikyo" -> Wave(37000, spaced(3456, 1728, 432, 432, 1296, kaseikyo(address, command), 48))
            "SIRC" -> sirc(address, command, 5)
            "SIRC15" -> sirc(address, command, 8)
            "SIRC20" -> sirc(address, command, 13)
            "RC5", "RC5X" -> rc5(address, command, parts[0] == "RC5", toggle)
            "RC6" -> rc6(address, command, toggle)
            else -> error("protocolo desconocido")
        }
    }

    companion object {
        /** Silencio al final, para que el TV distinga una señal de la siguiente. */
        private const val REST = 40_000
        /** Android no envía señales de 2 segundos o más. */
        private const val LIMIT = 2_000_000
        private val protocols = setOf("NEC", "NECext", "NEC42", "NEC42ext", "Samsung32", "RCA", "Pioneer", "Kaseikyo", "SIRC", "SIRC15", "SIRC20", "RC5", "RC5X", "RC6")

        /** null si no se puede enviar. */
        fun of(protocol: String, address: Long, command: Long) =
            if (protocol in protocols && address >= 0 && command >= 0) IrSignal("$protocol ${address.toString(16)} ${command.toString(16)}") else null

        fun raw(hz: Int, times: List<Int>): IrSignal? {
            if (hz !in 15_000..500_000 || times.size < 6 || times.size > 4000 || times.any { it <= 0 || it >= LIMIT }) return null
            if (times.sumOf(Int::toLong) + REST >= LIMIT) return null
            return IrSignal("RAW $hz " + times.joinToString(" "))
        }

        fun parse(text: String): IrSignal? {
            val parts = text.trim().split(' ')
            return runCatching {
                if (parts[0] == "RAW") raw(parts[1].toInt(), parts.drop(2).map(String::toInt)) else of(parts[0], parts[1].toLong(16), parts[2].toLong(16))
            }.getOrNull()
        }

        /** Termina siempre en silencio, que es donde Android corta. */
        private fun closed(times: List<Int>) = (if (times.size % 2 == 0) times.dropLast(1) + maxOf(times.last(), REST) else times + REST).toIntArray()

        /** Cada bit es un pulso igual seguido de un silencio corto (0) o largo (1); el primero es el menos importante. */
        private fun spaced(mark: Int, space: Int, pulse: Int, zero: Int, one: Int, value: Long, bits: Int, rest: Int = REST): IntArray {
            val times = mutableListOf(mark, space)
            repeat(bits) { times += pulse; times += if (value shr it and 1 == 1L) one else zero }
            return (times + pulse + rest).toIntArray()
        }

        private fun nec(value: Long, bits: Int) = Wave(38000, spaced(9000, 4500, 560, 560, 1690, value, bits))
        private fun twice(times: IntArray) = times + times

        private fun kaseikyo(address: Long, command: Long): Long {
            val vendor = address shr 8 and 0xFFFF
            val check = (vendor and 0xFF) xor (vendor shr 8)
            val a = ((check and 15) xor (check shr 4)) or ((address shr 4 and 15) shl 4)
            val b = (address and 15) or ((command and 15) shl 4)
            val c = ((address shr 24 and 3) shl 6) or (command shr 4 and 0x3F)
            return vendor or (a shl 16) or (b shl 24) or (c shl 32) or ((a xor b xor c) shl 40)
        }

        /** Sony alarga el pulso, no el silencio, y repite tres veces cada 45 ms. */
        private fun sirc(address: Long, command: Long, addressBits: Int): Wave {
            val value = (command and 0x7F) or ((address and ((1L shl addressBits) - 1)) shl 7)
            val times = mutableListOf(2400)
            repeat(7 + addressBits) { times += 600; times += if (value shr it and 1 == 1L) 1200 else 600 }
            times += 45_000 - times.sum()
            return Wave(40000, IntArray(times.size * 3) { times[it % times.size] })
        }

        /** Junta los tramos seguidos del mismo nivel. Un silencio inicial no se envía. */
        private fun joined(hz: Int, levels: List<Pair<Boolean, Int>>): Wave {
            val times = mutableListOf<Int>()
            var last = false
            for ((on, time) in levels) {
                if (times.isEmpty() && !on) continue
                if (times.isNotEmpty() && on == last) times[times.size - 1] += time else times += time
                last = on
            }
            return Wave(hz, closed(times))
        }

        private fun bits(value: Long, count: Int) = (count - 1 downTo 0).map { value shr it and 1 == 1L }

        private fun rc5(address: Long, command: Long, second: Boolean, toggle: Boolean): Wave =
            joined(36000, (listOf(true, second, toggle) + bits(address, 5) + bits(command, 6)).flatMap { listOf(!it to 889, it to 889) })

        private fun rc6(address: Long, command: Long, toggle: Boolean): Wave {
            fun bit(one: Boolean, half: Int = 444) = listOf(one to half, !one to half)
            val levels = listOf(true to 2666, false to 889) + bit(true) + List(3) { bit(false) }.flatten() + bit(toggle, 888) + (bits(address, 8) + bits(command, 8)).flatMap { bit(it) }
            return joined(36000, levels)
        }
    }
}
