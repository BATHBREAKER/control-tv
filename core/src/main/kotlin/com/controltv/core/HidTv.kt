package com.controltv.core

import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Un televisor que ve al celular como un control Bluetooth: teclado, teclas multimedia y mouse a la vez.
 * [send] entrega un reporte y dice si salió. [pause] espera los milisegundos pedidos: si se envía todo de golpe, el Bluetooth descarta teclas.
 */
class HidTv(address: String, private val send: (id: Int, data: ByteArray) -> Boolean, private val onClose: () -> Unit, private val pause: (Long) -> Unit = Thread::sleep) : SmartTv {
    override val credentials = Credentials(null, null, false, listOf(address))
    private val closed = AtomicBoolean()
    @Volatile private var held = 0

    override fun press(key: Key) {
        media[key]?.let { return tap(MEDIA, byteArrayOf(it.toByte(), (it shr 8).toByte())) }
        keys[key]?.let { stroke(it) }
    }

    override fun digit(number: Int) = stroke(symbols.getValue('0' + number))

    /** El televisor no avisa si había dónde escribir. false: no quedó ninguna letra que un teclado sepa escribir. */
    override fun type(text: String): Boolean {
        val simple = Typing.plain(text)
        simple.forEach { stroke(symbols.getValue(it)) }
        return simple.isNotEmpty()
    }

    override fun open(app: StreamApp) = false

    /** Un reporte admite ±127: un movimiento largo se reparte. */
    override fun move(dx: Int, dy: Int) {
        val steps = (maxOf(abs(dx), abs(dy)) + 126) / 127
        for (i in 1..steps) mouse(dx * i / steps - dx * (i - 1) / steps, dy * i / steps - dy * (i - 1) / steps)
    }

    override fun click() { mouse(buttons = 1); mouse(buttons = held) }
    override fun hold(down: Boolean) { held = if (down) 1 else 0; mouse() }
    override fun scroll(steps: Int) = mouse(wheel = steps.coerceIn(-127, 127))

    override fun close() { if (closed.compareAndSet(false, true)) onClose() }

    private fun mouse(x: Int = 0, y: Int = 0, wheel: Int = 0, buttons: Int = held) { send(MOUSE, byteArrayOf(buttons.toByte(), x.toByte(), y.toByte(), wheel.toByte())) }

    /** [key]: el código de la tecla, más [SHIFT] si va con mayúsculas. */
    private fun stroke(key: Int) = tap(KEYBOARD, ByteArray(8).also { it[0] = if (key and SHIFT != 0) 2 else 0; it[2] = key.toByte() })

    private fun tap(id: Int, data: ByteArray) {
        val pressed = send(id, data)
        pause(GAP_MS)
        // Se suelta siempre: si no, el televisor la repetiría sin parar.
        val released = send(id, ByteArray(data.size))
        pause(GAP_MS)
        if (!pressed || !released) throw IOException("el televisor no recibió la tecla")
    }

    companion object {
        const val KEYBOARD = 1
        const val MEDIA = 2
        const val MOUSE = 3
        private const val GAP_MS = 12L
        private const val SHIFT = 0x100

        /** Teclas multimedia (página 0x0C), las mismas que mandan los controles de Android TV. */
        private val media = mapOf(
            Key.OK to 0x41, Key.MENU to 0x40, Key.HOME to 0x223, Key.BACK to 0x224, Key.SEARCH to 0x221, Key.POWER to 0x30,
            Key.VOLUME_UP to 0xe9, Key.VOLUME_DOWN to 0xea, Key.MUTE to 0xe2, Key.PLAY_PAUSE to 0xcd, Key.REWIND to 0xb4, Key.FORWARD to 0xb3,
            Key.CHANNEL_UP to 0x9c, Key.CHANNEL_DOWN to 0x9d, Key.GUIDE to 0x8d,
        )
        private val keys = mapOf(Key.RIGHT to 0x4f, Key.LEFT to 0x50, Key.DOWN to 0x51, Key.UP to 0x52, Key.ENTER to 0x28, Key.DELETE to 0x2a)

        /** Los botones que se pueden mandar. No hay tecla para cambiar de entrada ni para abrir una app. */
        val available: Set<String> = (media.keys + keys.keys).map { it.name }.toSet() + ('0'..'9').map(Char::toString)

        /** Teclado inglés: el que Android supone cuando no se le dice otra cosa. */
        private val symbols: Map<Char, Int> = buildMap {
            ('a'..'z').forEachIndexed { i, c -> put(c, 0x04 + i); put(c.uppercaseChar(), 0x04 + i or SHIFT) }
            "1234567890".forEachIndexed { i, c -> put(c, 0x1e + i) }
            "!@#$%^&*()".forEachIndexed { i, c -> put(c, 0x1e + i or SHIFT) }
            put(' ', 0x2c)
            val codes = listOf(0x2d, 0x2e, 0x2f, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38)
            "-=[]\\;'`,./".forEachIndexed { i, c -> put(c, codes[i]) }
            "_+{}|:\"~<>?".forEachIndexed { i, c -> put(c, codes[i] or SHIFT) }
        }

        /** Lo que el celular dice ser al emparejarse: tres aparatos en uno, cada uno con su número de reporte. */
        val descriptor: ByteArray = hex(
            // Teclado: modificadores, un byte vacío y seis teclas.
            "05010906a1018501" + "050719e029e71500250175019508" + "8102" + "750895018101" + "05071900296515002565" + "750895068100" + "c0" +
                // Multimedia: un código de 16 bits.
                "050c0901a1018502" + "150026ff03" + "19002aff03" + "751095018100" + "c0" +
                // Mouse: tres botones, X, Y y rueda.
                "05010902a1018503" + "0901a100" + "050919012903150025019503750181029501750581010501093009310938" + "1581257f750895038106" + "c0c0",
        )
    }
}
