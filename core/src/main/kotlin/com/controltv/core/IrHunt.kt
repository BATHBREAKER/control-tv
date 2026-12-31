package com.controltv.core

import java.io.Closeable
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs

/** Una tecla que el televisor dice haber recibido. [button] null: la reconoció, pero no es una de las que usa la app. */
data class Heard(val button: String?, val code: Int, val label: String?)

/** Una tecla que el televisor atendió por dentro, y cuándo ([at], en el reloj [uptime] del celular). */
data class Past(val button: String, val at: Long)

fun uptime(): Long = System.nanoTime() / 1_000_000

/** Escucha qué teclas recibe un Android TV mientras le llegan señales. */
interface IrEar : Closeable {
    /** La siguiente tecla, o null si no llega ninguna a tiempo. Lanza si se perdió la conexión. */
    fun next(timeoutMs: Long): Heard?
    /** true una sola vez si hay algo nuevo en [past]. El aviso puede llegar cuando ya salieron varias señales más. */
    fun changed(): Boolean = false
    /** Las teclas de volumen y silencio que atendió, de la más antigua a la más reciente. */
    fun past(): List<Past> = emptyList()
}

/** Lee por ADB lo que reciben los controles del televisor. No cambia nada en él. Se queda con [adb]: lo cierra al cerrarse. */
class AdbEar(private val adb: Adb) : IrEar {
    private val labels: Map<Int, String>
    private val events: Adb.Stream
    private val heard = LinkedBlockingQueue<Heard>()
    private val moved = AtomicBoolean()
    /** Lo que hay que restar a la hora del televisor para tener la del celular. */
    private val ahead: Long

    init {
        try {
            val name = Regex("name: +\"(IR_[A-Za-z0-9_]+|[A-Za-z0-9_]*[iI][rR]_input)\"").find(adb.shell("getevent -i 2>/dev/null | grep name"))?.groupValues?.get(1)
            val layout = listOfNotNull(name, "Generic").firstNotNullOfOrNull { file ->
                adb.shell("cat /vendor/usr/keylayout/$file.kl 2>/dev/null || cat /system/usr/keylayout/$file.kl 2>/dev/null").let(::layout).takeIf { it.isNotEmpty() }
            }.orEmpty()
            // Algunos fabricantes ponen aparte las teclas de Netflix, YouTube o el menú.
            val extra = name?.let { extras(adb.shell("cat /vendor/etc/$it.xml 2>/dev/null")) }.orEmpty()
            labels = layout + extra
            events = adb.open("shell:getevent")
            // De varias consultas, la más rápida es la que menos se equivoca.
            ahead = List(4) {
                val asked = uptime()
                val hour = time(adb.shell("date '+%m-%d %H:%M:%S:%N'"))
                val took = uptime() - asked
                took to (hour ?: 0) - asked - took / 2
            }.minBy { it.first }.second
            follow(adb.open("shell:$VOLUME_WATCH")) { if (volume(it) != null) moved.set(true) }
        } catch (e: Exception) {
            adb.close()
            throw e
        }
        follow(events, { close() }) { line -> key(line)?.let { heard += Heard(buttonFor(it), it, labels[it]) } }
    }

    /** Entrega cada línea que va saliendo por [stream]. */
    private fun follow(stream: Adb.Stream, ended: () -> Unit = {}, read: (String) -> Unit) = thread(name = "tv-oido", isDaemon = true) {
        var rest = ""
        try {
            while (true) {
                val block = stream.read(Long.MAX_VALUE) ?: break
                val lines = (rest + block.toString(Charsets.UTF_8)).split('\n')
                rest = lines.last()
                lines.dropLast(1).forEach(read)
            }
        } catch (_: Exception) {
            // Se cortó: lo avisa next().
        }
        ended()
    }

    private fun buttonFor(code: Int) = buttons[labels[code]] ?: usual[code]

    override fun next(timeoutMs: Long): Heard? = heard.poll(timeoutMs, TimeUnit.MILLISECONDS)
        ?: if (adb.isOpen && !events.ended) null else throw IOException("se perdió la conexión con el televisor")

    override fun changed() = moved.getAndSet(false)

    override fun past(): List<Past> = adb.shell(VOLUME_PAST).lines().mapNotNull { line -> Past(volume(line) ?: return@mapNotNull null, (time(line) ?: return@mapNotNull null) - ahead) }

    override fun close() = adb.close()

    internal companion object {
        /** El código de la tecla si la línea dice que se pulsó una; las sueltas y los movimientos no cuentan. */
        fun key(line: String): Int? {
            val parts = line.trim().substringAfter(": ", "").trim().split(Regex(" +"))
            if (parts.size != 3 || parts[0] != "0001") return null
            return parts[1].toIntOrNull(16)?.takeIf { parts[2].trimStart('0').isNotEmpty() }
        }

        /**
         * Hay televisores (los KTC) que atienden el volumen y el silencio por dentro, sin anunciar la tecla. Pero Android lleva un historial de
         * quién mueve el volumen: se mira varias veces por segundo y se avisa cuando aparece algo nuevo.
         */
        const val VOLUME_PAST = "dumpsys audio 2>/dev/null | grep -E 'dir:ADJUST_(RAISE|LOWER|TOGGLE_MUTE)'"
        const val VOLUME_WATCH = "last() { $VOLUME_PAST | tail -n 1; }; " +
            "p=\$(last); while :; do n=\$(last); [ \"\$n\" != \"\$p\" ] && echo \"\$n\"; p=\$n; sleep 0.2; done"

        /** «12-31 00:47:36:810 …», en milisegundos. No dice el año; 2000 es bisiesto y acepta cualquier fecha. */
        fun time(line: String): Long? = Regex("(\\d\\d)-(\\d\\d) (\\d\\d):(\\d\\d):(\\d\\d)[:.](\\d{3})").find(line)?.let { found ->
            val n = found.groupValues.drop(1).map(String::toInt)
            LocalDateTime.of(2000, n[0], n[1], n[2], n[3], n[4]).toEpochSecond(ZoneOffset.UTC) * 1000 + n[5]
        }

        /** La tecla que movió el volumen. */
        fun volume(line: String): String? = when (Regex("dir:ADJUST_(\\w+)").find(line)?.groupValues?.get(1)) {
            "RAISE" -> "VOLUME_UP"
            "LOWER" -> "VOLUME_DOWN"
            "TOGGLE_MUTE" -> "MUTE"
            else -> null
        }

        /** «key 115 VOLUME_UP», una por línea. */
        fun layout(text: String): Map<Int, String> = text.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size >= 3 && parts[0] == "key") parts[1].toIntOrNull()?.to(parts[2]) else null
        }.toMap()

        fun extras(text: String): Map<Int, String> = Regex("scancode=\"(\\d+)\"\\s+label=\"(?:KEYCODE_|KEY_)?(\\w+)\"").findAll(text).associate { it.groupValues[1].toInt() to it.groupValues[2] }

        /** Los nombres que da Android a cada tecla. */
        val buttons: Map<String?, String> = mapOf(
            "DPAD_UP" to "UP", "DPAD_DOWN" to "DOWN", "DPAD_LEFT" to "LEFT", "DPAD_RIGHT" to "RIGHT", "DPAD_CENTER" to "OK", "ENTER" to "OK",
            "HOME" to "HOME", "MOVE_HOME" to "HOME", "BACK" to "BACK", "MENU" to "MENU", "TV_SETTING" to "MENU", "SETTINGS" to "MENU",
            "NOTIFICATION" to "MENU",   // el engranaje de los controles de Google TV: abre el panel con los ajustes
            "VOLUME_UP" to "VOLUME_UP", "VOLUME_DOWN" to "VOLUME_DOWN", "VOLUME_MUTE" to "MUTE", "MUTE" to "MUTE", "POWER" to "POWER", "TV_POWER" to "POWER",
            "CHANNEL_UP" to "CHANNEL_UP", "CHANNEL_DOWN" to "CHANNEL_DOWN", "GUIDE" to "GUIDE", "TV_INPUT" to "INPUT",
            "MEDIA_PLAY_PAUSE" to "PLAY_PAUSE", "MEDIA_PLAY" to "PLAY", "MEDIA_PAUSE" to "PAUSE", "MEDIA_REWIND" to "REWIND", "MEDIA_FAST_FORWARD" to "FORWARD",
            "NETFLIX" to "NETFLIX", "YOUTUBE" to "YOUTUBE", "PRIME_VIDEO" to "PRIME", "DISNEY" to "DISNEY", "DISNEY_PLUS" to "DISNEY",
        ) + ('0'..'9').associate { "$it" to "$it" }

        /** Los números que usa Linux, por si el televisor no deja leer sus nombres. */
        val usual = mapOf(
            103 to "UP", 108 to "DOWN", 105 to "LEFT", 106 to "RIGHT", 28 to "OK", 352 to "OK", 353 to "OK", 102 to "HOME", 172 to "HOME", 158 to "BACK", 139 to "MENU", 204 to "MENU",
            115 to "VOLUME_UP", 114 to "VOLUME_DOWN", 113 to "MUTE", 116 to "POWER", 402 to "CHANNEL_UP", 403 to "CHANNEL_DOWN", 362 to "GUIDE", 365 to "GUIDE",
            164 to "PLAY_PAUSE", 207 to "PLAY", 119 to "PAUSE", 168 to "REWIND", 208 to "FORWARD", 11 to "0",
        ) + (1..9).associate { it + 1 to "$it" }
    }
}

/**
 * Busca el código de un televisor sin que nadie mire la pantalla: envía señales y él mismo dice cuál entendió. [send] vuelve cuando la señal
 * terminó de salir. [active] false detiene la búsqueda.
 */
class IrHunt(private val book: IrBook, private val ear: IrEar, private val send: (IrSignal) -> Unit, private val pause: (Long) -> Unit = Thread::sleep, private val clock: () -> Long = ::uptime, private val active: () -> Boolean = { true }) {
    class Hit(val signal: IrSignal, val heard: Heard)
    /** Llegó una tecla de servicio del fabricante: no se sigue probando a ciegas. */
    class ServiceKey : Exception("tecla de servicio")

    /** Las últimas señales y cuándo salió cada una. */
    private val sent = ArrayDeque<Pair<IrSignal, Long>>()
    /** Hasta dónde se revisó el historial del televisor. */
    private var reviewed = clock()

    private fun emit(signal: IrSignal) {
        sent.addLast(signal to clock())
        if (sent.size > SENT) sent.removeFirst()
        send(signal)
    }

    /** Las de los controles conocidos primero, después todas las direcciones NEC de 8 bits y al final, si se pide, las de 16. */
    val short: List<IrSignal> by lazy { (SEEN.mapNotNull(IrSignal::parse) + known() + grid(0..0xFF) { a, c -> IrSignal.of("NEC", a, c) }).distinct() }
    /** Dos teclas por cada dirección de 16 bits: son horas. */
    val long: Int get() = LONG_COMMANDS.size * 0x10000

    private fun known(): List<IrSignal> = book.candidates(null).flatMap { c -> SAFE.mapNotNull { c.remote.buttons[it] } }.filter { !it.text.startsWith("RAW") }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        // Primero una señal de cada aparato distinto: el que acierta suele aparecer en los primeros segundos.
        .let { all -> val first = all.distinctBy { it.device }; first + (all - first.toSet()) }

    private fun grid(addresses: IntRange, make: (Long, Long) -> IrSignal?) = COMMANDS.flatMap { c -> addresses.mapNotNull { make(it.toLong(), c) } }

    private fun longAt(i: Int): IrSignal? {
        val address = i / LONG_COMMANDS.size
        if (address shr 8 xor (address and 0xFF) == 0xFF) return null   // esas ya se probaron
        val command = LONG_COMMANDS[i % LONG_COMMANDS.size]
        return IrSignal.of("NECext", address.toLong(), command or (command.inv() and 0xFF shl 8))
    }

    /** null si ninguna sirvió o se detuvo. [step] recibe por cuál va. */
    fun find(from: Int = 0, long: Boolean = false, step: (Int) -> Unit = {}): Hit? {
        quiet()
        val recent = ArrayDeque<IrSignal>()
        val total = if (long) this.long else short.size
        for (i in from until total) {
            if (!active()) return null
            step(i)
            val signal = (if (long) longAt(i) else short[i]) ?: continue
            emit(signal)
            recent.addFirst(signal)
            if (recent.size > RECENT) recent.removeLast()
            // Las últimas pueden contestar cuando ya no quedan más por enviar.
            if (ear.next(if (i == total - 1) ANSWER_MS else 0) != null) confirm(recent)?.let { return it }
            if (ear.changed() || i == total - 1) review(emptySet()).entries.firstOrNull()?.let { (button, one) -> return Hit(one, Heard(button, 0, null)) }
        }
        return null
    }

    /** El aviso llega un instante después por el Wi-Fi: se repiten las últimas, una por una, para saber cuál fue. */
    private fun confirm(recent: List<IrSignal>): Hit? {
        quiet()
        for (signal in recent) {
            if (!active()) return null
            emit(signal)
            ear.next(ANSWER_MS)?.let { quiet(); return Hit(signal, it) }
        }
        return null   // alguien apretó otro control
    }

    /** Espera a que el televisor deje de avisar de lo anterior. */
    private fun quiet() { while (ear.next(QUIET_MS) != null) { if (!active()) return } }

    /** Los demás botones del aparato que contestó, según controles conocidos. El televisor confirma cada uno. */
    fun known(hit: Hit, found: MutableMap<String, IrSignal>, tried: MutableSet<String> = HashSet(), step: () -> Unit = {}) {
        listen(book.candidates(null).flatMap { it.remote.buttons.entries }.filter { it.key != "POWER" && it.value.device == hit.signal.device }.map { it.value }.distinct(), found, tried, step)
    }

    /**
     * Prueba a ciegas las órdenes que faltan, de las más comunes a las menos, hasta tener los botones principales. Lanza [ServiceKey] si llega una
     * del fabricante. Lo encontrado queda en [found] y lo ya enviado en [tried]: si se corta, se sigue desde ahí. true si no quedó nada por probar.
     */
    fun complete(like: IrSignal, found: MutableMap<String, IrSignal>, tried: MutableSet<String>, step: () -> Unit = {}): Boolean {
        val common = book.candidates(null).flatMap { it.remote.buttons.values }.filter { it.text.startsWith("NEC") }.groupingBy { command(it) }.eachCount()
        return listen((0..0xFF).sortedByDescending { common[it] ?: 0 }.mapNotNull { with(like, it) }, found, tried, step)
    }

    /**
     * Las teclas que el televisor atendió sin anunciarlas: por la hora de cada una se sabe qué señal fue, por tarde que llegue el aviso. Se repite
     * para confirmarla. No mira las de [known].
     */
    private fun review(known: Set<String>): Map<String, IrSignal> {
        val news = ear.past().filter { it.at > reviewed }
        val got = LinkedHashMap<String, IrSignal>()
        for (one in news) {
            if (one.button in known || one.button in got) continue
            val near = sent.sortedBy { (_, at) -> abs(at + FRAME_MS - one.at) }.map { it.first }.distinct().take(NEAR)
            near.firstOrNull { active() && repeats(it, one.button) }?.let { got[one.button] = it }
        }
        reviewed = (ear.past().maxOfOrNull { it.at } ?: 0).coerceAtLeast(reviewed)
        ear.changed()   // los avisos de estas repeticiones ya se miraron
        return got
    }

    private fun repeats(signal: IrSignal, button: String): Boolean {
        val last = ear.past().maxOfOrNull { it.at } ?: 0
        emit(signal)
        repeat(8) {
            pause(QUIET_MS)
            if (ear.past().any { it.at > last && it.button == button }) return true
        }
        return false
    }

    fun start(hit: Hit): MutableMap<String, IrSignal> = LinkedHashMap<String, IrSignal>().also { map -> hit.heard.button?.let { map[it] = hit.signal } }

    private fun listen(signals: List<IrSignal>, found: MutableMap<String, IrSignal>, tried: MutableSet<String>, step: () -> Unit): Boolean {
        var before: IrSignal? = null
        val mine = found.values.toSet()
        for (signal in signals) {
            if (signal in mine || signal.text in tried) continue
            if (!active() || found.keys.containsAll(ENOUGH)) return false
            step()
            emit(signal)
            tried += signal.text   // antes de escuchar: si corta la conexión, no se repite
            val heard = ear.next(ANSWER_MS)
            if (heard != null) learn(signal, before, heard, found)
            if (ear.changed()) review(found.keys).forEach(found::putIfAbsent)
            before = signal
        }
        // El último aviso pudo quedarse en camino.
        review(found.keys).forEach(found::putIfAbsent)
        return true
    }

    private fun learn(signal: IrSignal, before: IrSignal?, heard: Heard, found: MutableMap<String, IrSignal>) {
        if (heard.code in SERVICE || heard.label.orEmpty().startsWith("FACTORY")) throw ServiceKey()
        val button = heard.button ?: return quiet()
        if (button == "POWER") {
            // Al apagarse la tele puede cortar el Wi-Fi: se anota ya y se vuelve a encender aunque no conteste.
            found.putIfAbsent(button, signal)
            pause(POWER_MS)
            emit(signal)
            pause(POWER_MS)
            return quiet()
        }
        // Una respuesta atrasada puede ser de la señal anterior: se repite para saber de cuál fue.
        for (one in listOfNotNull(signal, before)) {
            quiet()
            emit(one)
            if (ear.next(ANSWER_MS)?.code == heard.code) { found.putIfAbsent(button, one); break }
        }
        quiet()
    }

    companion object {
        /** Las que ya contestó un televisor real y no están en el banco. La primera: Blaupunkt 32TBKGHD, hecho por KTC. */
        private val SEEN = listOf("NECext 404 ea15")
        /** Teclas que no apagan, no borran ni cambian ajustes. */
        private val SAFE = listOf("VOLUME_UP", "VOLUME_DOWN", "MUTE", "UP", "DOWN", "LEFT", "RIGHT")
        /** Con estos ocho números, en esas mismas teclas, se acierta en 434 de 450 controles NEC conocidos. */
        private val COMMANDS = listOf(0x03L, 0x15L, 0x0bL, 0x8eL, 0x44L, 0x1aL, 0x0cL, 0x11L)
        private val LONG_COMMANDS = listOf(0x15L, 0x1aL)
        /** Con estos botones ya se puede usar el televisor. */
        val ENOUGH = setOf("POWER", "VOLUME_UP", "VOLUME_DOWN", "MUTE", "UP", "DOWN", "LEFT", "RIGHT", "OK", "BACK", "HOME", "MENU")
        /** KEY_MACRO1 en adelante: los KTC las usan para las pruebas de fábrica. */
        private val SERVICE = 0x290..0x2af
        private const val RECENT = 12
        private const val SENT = 60
        /** Entre que empieza a salir una señal y el televisor la cumple. */
        private const val FRAME_MS = 120L
        private const val NEAR = 4
        private const val ANSWER_MS = 600L
        private const val POWER_MS = 2500L
        private const val QUIET_MS = 250L

        private fun command(signal: IrSignal) = (signal.text.substringAfterLast(' ').toLong(16) and 0xFF).toInt()

        /** La misma señal con otra orden; null si su protocolo no la admite. */
        private fun with(signal: IrSignal, command: Int): IrSignal? {
            val parts = signal.text.split(' ')
            val old = parts[2].toLong(16)
            // En los NEC extendidos el segundo byte suele ser el contrario del primero; si no lo es, se deja como estaba.
            val value = if (!parts[0].endsWith("ext")) command.toLong() else {
                val high = old shr 8 and 0xFF
                command.toLong() or ((if (high == (old.inv() and 0xFF)) (command.inv() and 0xFF).toLong() else high) shl 8)
            }
            val limit = when (parts[0]) { "SIRC", "SIRC15", "SIRC20" -> 0x7F; "RC5", "RC5X" -> 0x3F; else -> 0xFF }
            return if (command > limit) null else IrSignal.of(parts[0], parts[1].toLong(16), value)
        }
    }
}
