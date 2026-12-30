package com.controltv.core

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.sign

/** Junta movimientos entre envíos sin alterar el orden de los clics. */
internal class MouseQueue {
    private val ready = ByteArrayOutputStream()
    private var dx = 0
    private var dy = 0
    private var wheel = 0
    private var buttons = 0

    fun add(dx: Int, dy: Int, wheel: Int, buttons: Int) {
        if (buttons != this.buttons) {
            flushMoves()
            this.buttons = buttons
            report(0, 0, 0)
        }
        this.dx += dx
        this.dy += dy
        this.wheel += wheel
    }

    fun take(): ByteArray? {
        flushMoves()
        if (ready.size() == 0) return null
        return ready.toByteArray().also { ready.reset() }
    }

    private fun flushMoves() {
        while (dx != 0 || dy != 0 || wheel != 0) {
            // Un reporte admite ±127: un movimiento largo se reparte en línea recta.
            val steps = (maxOf(abs(dx), abs(dy), abs(wheel)) + 126) / 127
            val x = dx / steps
            val y = dy / steps
            val w = if (abs(wheel) >= steps) wheel / steps else wheel.sign
            report(x, y, w)
            dx -= x
            dy -= y
            wheel -= w
        }
    }

    private fun report(x: Int, y: Int, w: Int) =
        ready.write(byteArrayOf(13, 0, Pointer.MOUSE_ID.toByte(), 0, 4, buttons.toByte(), x.toByte(), y.toByte(), w.toByte()))
}

/** Un mouse virtual en el televisor, creado con scrcpy-server a través de ADB. Android dibuja el puntero. */
class Pointer private constructor(private val adb: Adb, private val server: Adb.Stream, private val control: Adb.Stream) : Closeable {
    private val queue = MouseQueue()
    private val signal = Object()
    @Volatile private var closed = false
    val isOpen get() = !closed && adb.isOpen && !control.ended

    fun move(dx: Int, dy: Int) = add(dx, dy, 0, held)
    fun scroll(steps: Int) = add(0, 0, steps, held)
    fun click(button: Int = LEFT) { add(0, 0, 0, held or button); add(0, 0, 0, held) }

    /** Mantiene o suelta el botón, para arrastrar. */
    fun hold(down: Boolean) { held = if (down) LEFT else 0; add(0, 0, 0, held) }
    @Volatile private var held = 0

    private fun add(dx: Int, dy: Int, wheel: Int, buttons: Int) = synchronized(signal) {
        queue.add(dx, dy, wheel, buttons)
        signal.notifyAll()
    }

    /** Escribe con teclas: funciona también en apps con teclado propio, pero solo con caracteres simples. */
    fun typeKeys(text: String) {
        for (part in text.chunked(100)) {
            val bytes = part.toByteArray()
            control.write(ByteBuffer.allocate(5 + bytes.size).put(1).putInt(bytes.size).put(bytes).array())
        }
    }

    /** Abre una app por su nombre interno, sin preguntas intermedias. Devuelve false si el TV no la tiene. */
    fun openApp(id: String): Boolean {
        val main = adb.shell("cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $id").trim().lines().last().trim()
        if (!main.startsWith("$id/")) return false
        adb.shell("am start -n '$main'")
        return true
    }

    private fun pump(onClosed: () -> Unit) {
        try {
            while (!closed) {
                val batch = synchronized(signal) {
                    var next = queue.take()
                    while (next == null && !closed) { signal.wait(); next = queue.take() }
                    next
                } ?: break
                control.write(batch)
                Thread.sleep(TICK_MS)
            }
        } catch (_: Exception) {
            // Se cortó la conexión: se avisa abajo.
        }
        val unexpected = !closed
        close()
        if (unexpected) onClosed()
    }

    private fun createMouse() {
        val name = "Control TV Mouse".toByteArray()
        control.write(
            ByteBuffer.allocate(10 + name.size + MOUSE.size).put(12).putShort(MOUSE_ID.toShort())
                .putShort(0x18d1).putShort(0x4e42).put(name.size.toByte()).put(name)
                .putShort(MOUSE.size.toShort()).put(MOUSE).array(),
        )
    }

    override fun close() {
        closed = true
        synchronized(signal) { signal.notifyAll() }
        control.close()
        server.close()
        adb.close()
    }

    companion object {
        const val LEFT = 1
        const val RIGHT = 2
        internal const val MOUSE_ID = 2
        private const val TICK_MS = 8L
        private const val SERVER_VERSION = "5.2"
        private const val SERVER_PATH = "/data/local/tmp/controltv-scrcpy-$SERVER_VERSION.jar"

        /** Descriptor HID estándar: 3 botones, X, Y y rueda. */
        private val MOUSE = hex(
            "05010902a1010901a1000509190129031500250195037501810295017505810105010930093109381581257f750895038106c0c0",
        )

        /** Se queda con [adb]: lo cierra al cerrarse o si no se puede crear el mouse. */
        fun start(adb: Adb, serverJar: ByteArray, onClosed: () -> Unit = {}): Pointer {
            try {
                val installed = adb.shell("wc -c < $SERVER_PATH 2>/dev/null").trim()
                if (installed != serverJar.size.toString()) adb.push(serverJar, SERVER_PATH)
                val scid = "%08x".format((System.nanoTime() and 0x7fffffff).toInt())
                val server = adb.open(
                    "shell:CLASSPATH=$SERVER_PATH app_process / com.genymobile.scrcpy.Server $SERVER_VERSION scid=$scid " +
                        "tunnel_forward=true video=false audio=false control=true cleanup=false " +
                        "send_dummy_byte=true send_device_meta=false clipboard_autosync=false",
                )
                val control = openControl(adb, scid)
                return Pointer(adb, server, control).apply {
                    createMouse()
                    thread(name = "tv-pointer", isDaemon = true) { pump(onClosed) }
                }
            } catch (e: Exception) {
                adb.close()
                throw e
            }
        }

        private fun openControl(adb: Adb, scid: String): Adb.Stream {
            repeat(40) {
                try {
                    val stream = adb.open("localabstract:scrcpy_$scid")
                    if (stream.read(3000) != null) return stream
                } catch (e: IOException) {
                    if (!adb.isOpen) throw e   // el servidor aún no arrancó: se reintenta
                }
                Thread.sleep(200)
            }
            throw IOException("el televisor no inició el mouse")
        }
    }
}
