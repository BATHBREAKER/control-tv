package com.controltv.core

import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Lo que no todas las marcas admiten. */
enum class Feature { VOICE, DELETE, MOUSE }

/** En Android TV el mouse no figura porque hay que activarlo aparte. */
enum class Brand(val label: String, val features: Set<Feature>) {
    ANDROID("Android TV", setOf(Feature.VOICE, Feature.DELETE)),
    LG("LG", setOf(Feature.MOUSE, Feature.DELETE)),
    SAMSUNG("Samsung", emptySet()),
    VIDAA("VIDAA", emptySet()),
    INFRARED("Infrarrojo", emptySet()),
    /** El celular se hace pasar por un control Bluetooth: sirve con cualquier televisor que acepte uno. */
    BLUETOOTH("Bluetooth", setOf(Feature.MOUSE, Feature.DELETE)),
}

enum class StreamApp { YOUTUBE, NETFLIX, PRIME, DISNEY }

/** Lo que hay que recordar de un televisor vinculado. [secret] es la clave que dio el TV; [pin], la huella de su certificado; [macs], las de sus conexiones por cable y Wi-Fi. */
data class Credentials(val secret: String?, val pin: String?, val secure: Boolean, val macs: List<String> = emptyList())

/** Nadie aceptó el aviso en el televisor, o el televisor olvidó a este celular. */
class NotAllowed : Exception("No se aceptó el permiso en el televisor")

/** Un televisor LG, Samsung o VIDAA ya vinculado y conectado. */
interface SmartTv : Closeable {
    val credentials: Credentials
    fun press(key: Key)
    fun digit(number: Int)
    /** Envía el texto; true si el TV avisó que tiene un campo donde escribirlo. */
    fun type(text: String): Boolean
    /** false si el TV dice que no la tiene. */
    fun open(app: StreamApp): Boolean
    // El mouse no espera a la red: se puede llamar desde la pantalla.
    fun move(dx: Int, dy: Int) {}
    fun click() {}
    fun hold(down: Boolean) {}
    fun scroll(steps: Int) {}

    interface Listener {
        fun onVolume(level: Int, muted: Boolean) {}
        fun onClosed(error: Exception) {}
    }
}

/** Mantiene vivas las conexiones de un TV y avisa una sola vez si se pierden. */
internal abstract class SmartLink(private val listener: SmartTv.Listener) : SmartTv {
    private val closed = AtomicBoolean()

    /** Escucha [socket] en su propio hilo. Si el TV calla demasiado, se da por apagado. */
    protected fun listen(socket: WebSocket, beat: Boolean = true, onMessage: (String) -> Unit) =
        listen({ socket.timeoutMs = it }, if (beat) socket::ping else null) { onMessage(socket.receive()) }

    /** [next] espera un mensaje y lo atiende. Sin [ping] no se vigila el silencio. */
    protected fun listen(limit: (Int) -> Unit, ping: (() -> Unit)?, next: () -> Unit) {
        limit(if (ping != null) SILENCE_MS else 0)
        thread(name = "tv-escucha", isDaemon = true) {
            try { while (true) next() } catch (e: Exception) { lost(e) }
        }
        if (ping != null) thread(name = "tv-latido", isDaemon = true) {
            try { while (!closed.get()) { ping(); Thread.sleep(BEAT_MS) } } catch (e: Exception) { lost(e) }
        }
    }

    private fun lost(error: Exception) {
        if (!closed.compareAndSet(false, true)) return
        release()
        listener.onClosed(error)
    }

    override fun close() { if (closed.compareAndSet(false, true)) release() }

    protected abstract fun release()

    private companion object {
        const val BEAT_MS = 5000L
        const val SILENCE_MS = 16_000
    }
}

private val macShape = Regex("[0-9a-fA-F]{2}([:-][0-9a-fA-F]{2}){5}")
internal fun isMac(text: String) = text.matches(macShape)

/** El mensaje que despierta por la red a un equipo apagado. */
fun magicPacket(mac: String): ByteArray {
    require(isMac(mac)) { "MAC inválida" }
    val address = hex(mac.filter { it != ':' && it != '-' })
    return ByteArray(102) { if (it < 6) -1 else address[it % 6] }
}

/** Nadie contesta: que vuelva no significa que el TV haya encendido. */
fun wakeOnLan(mac: String) {
    val data = magicPacket(mac)
    DatagramSocket().use { socket ->
        socket.broadcast = true
        repeat(3) { socket.send(DatagramPacket(data, data.size, InetAddress.getByName("255.255.255.255"), 9)) }
    }
}
