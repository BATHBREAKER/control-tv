package com.controltv.core

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/** Botones del control, con el número de tecla de Android. */
enum class Key(val code: Int) {
    UP(19), DOWN(20), LEFT(21), RIGHT(22), OK(23), HOME(3), BACK(4), MENU(82),
    VOLUME_UP(24), VOLUME_DOWN(25), MUTE(164), POWER(26),
    PLAY_PAUSE(85), REWIND(89), FORWARD(90), ENTER(66), DELETE(67),
    CHANNEL_UP(166), CHANNEL_DOWN(167), GUIDE(172), INPUT(178), SEARCH(84),
}

class WrongCode : Exception("El código no coincide")

/** El televisor no reconoce a este celular: hay que vincularlo otra vez. */
class NotPaired(cause: Throwable) : Exception("El televisor olvidó este celular", cause)

/** Cortó antes de decir nada. Si se repite, es que olvidó a este celular: algunos TV no explican el rechazo. */
class ClosedAtOnce(cause: Throwable) : Exception("El televisor cortó la conexión", cause)

/** El rechazo llega como alerta TLS, con distinto texto en Android y en la PC. */
internal fun asNotPaired(error: Exception): Exception {
    val rejected = generateSequence<Throwable>(error) { it.cause }.any {
        it is SSLException && it.message.orEmpty().lowercase().replace('_', ' ').contains("alert") &&
            it.message.orEmpty().lowercase().replace('_', ' ').contains("certificate unknown")
    }
    return if (rejected) NotPaired(error) else error
}

/** Para fallos anteriores al primer mensaje del TV. No poder llegar a él, porque está apagado, no cuenta como rechazo. */
internal fun refused(error: Exception): Exception {
    val dropped = generateSequence<Throwable>(error) { it.cause }.any {
        it is EOFException || it is SocketException && it !is ConnectException && it !is NoRouteToHostException
    }
    return asNotPaired(error).let { if (it is NotPaired || !dropped) it else ClosedAtOnce(it) }
}

/** Vinculación: el TV muestra un código y el celular demuestra que lo vio. */
class Pairing private constructor(private val socket: SSLSocket, private val identity: Identity) : Closeable {
    private val serverCert = socket.session.peerCertificates[0] as X509Certificate

    /** Devuelve la huella del TV, que hay que guardar para las próximas conexiones. */
    fun finish(code: String): String {
        if (!code.matches(Regex("[0-9a-fA-F]{6}"))) throw WrongCode()
        val typed = hex(code)
        val server = serverCert.publicKey as RSAPublicKey
        val secret = MessageDigest.getInstance("SHA-256").digest(
            identity.publicKey.modulus.unsigned() + identity.publicKey.publicExponent.unsigned() +
                server.modulus.unsigned() + server.publicExponent.unsigned() + typed.copyOfRange(1, 3),
        )
        // El primer byte del código es una verificación: un error de tipeo se detecta sin gastar el intento.
        if (secret[0] != typed[0]) throw WrongCode()
        exchange(40, Wire.bytes(1, secret), 41)
        return TvTls.fingerprint(serverCert)
    }

    private fun exchange(field: Int, body: ByteArray, expected: Int) {
        socket.outputStream.write(Wire.frame(Wire.message(Wire.int(1, 2), Wire.int(2, 200), Wire.bytes(field, body))))
        socket.outputStream.flush()
        val answer = Wire.parse(Wire.readFrame(socket.inputStream))
        if (answer.int(2) != 200 || !answer.has(expected)) throw IOException("El televisor rechazó la vinculación")
    }

    override fun close() = socket.close()

    companion object {
        /** Al volver de aquí, el TV ya está mostrando el código. */
        fun start(host: String, identity: Identity, deviceName: String): Pairing {
            val socket = TvTls.connect(host, TvTls.PAIRING_PORT, identity, null)
            return try {
                Pairing(socket, identity).apply {
                    val hexCode = Wire.message(Wire.int(1, 3), Wire.int(2, 6))
                    exchange(10, Wire.message(Wire.string(1, "atvremote"), Wire.string(2, deviceName)), 11)
                    exchange(20, Wire.message(Wire.bytes(1, hexCode), Wire.int(3, 1)), 20)
                    exchange(30, Wire.message(Wire.bytes(1, hexCode), Wire.int(2, 1)), 31)
                }
            } catch (e: Exception) {
                socket.close()
                throw e
            }
        }
    }
}

/** Sigue qué campo de texto está enfocado en el TV y con qué contadores hay que dirigirse a él. */
internal class TextFocus {
    private var imeCounter = 0
    private var fieldCounter = 0
    private var known = false
    @Volatile var active = false
        private set

    @Synchronized fun update(message: List<Wire.Field>) {
        if (message.has(20)) message.nested(20).let {
            imeCounter = it.nested(1).int(1)
            known = imeCounter != 0
            field(it)
        }
        if (message.has(22)) field(message.nested(22))
        // El 21 suele traer contadores genéricos (1, 1): solo sirve si el 20 no los dio.
        if (message.has(21) && !known) message.nested(21).let {
            imeCounter = it.int(1)
            fieldCounter = it.int(2)
        }
    }

    private fun field(source: List<Wire.Field>) {
        active = source.has(2)
        if (active) fieldCounter = source.nested(2).int(1)
    }

    @Synchronized fun insertion(text: String): ByteArray {
        val value = Wire.message(Wire.int(1, text.length), Wire.int(2, text.length), Wire.string(3, text))
        val edit = Wire.message(Wire.int(1, 1), Wire.bytes(2, value))
        return Wire.bytes(21, Wire.message(Wire.int(1, imeCounter), Wire.int(2, fieldCounter), Wire.bytes(3, edit)))
    }
}

/** El TV no aceptó escuchar por el celular. */
class NoVoice : Exception("El televisor no abrió el micrófono")

/** Voz hacia el TV: PCM de 16 bits, mono, a [RATE] Hz. */
class Voice internal constructor(@Volatile internal var id: Int, private val send: (ByteArray) -> Unit) {
    /** El TV ya entendió la frase, o se cortó: no hace falta seguir enviando. */
    @Volatile var ended = false
        internal set

    /** El sonido va sin envoltura: cualquier byte de más desalinea las muestras y el TV solo oye ruido. */
    fun write(samples: ByteArray, size: Int) {
        if (size > 0) send(Wire.bytes(31, samples.copyOf(size)))
    }

    fun end() {
        ended = true
        send(Wire.bytes(32, Wire.int(1, id)))
    }

    companion object {
        const val RATE = 8000
    }
}

/** Conexión de control con un TV ya vinculado. */
class Remote private constructor(private val socket: SSLSocket, private val listener: Listener) : Closeable {
    interface Listener {
        fun onReady() {}
        fun onVolume(level: Int, max: Int, muted: Boolean) {}
        fun onPower(on: Boolean) {}
        /** Una app del TV, como YouTube, abrió su micrófono y espera la voz del celular. */
        fun onListening(waiting: Boolean) {}
        fun onClosed(error: Exception) {}
    }

    private val writeLock = Any()
    @Volatile private var closed = false
    @Volatile private var features = 0
    private val focus = TextFocus()
    @Volatile private var voiceAsked: CompletableFuture<Int>? = null
    @Volatile private var voice: Voice? = null
    @Volatile private var waiting = 0   // sesión que abrió una app del TV por su cuenta

    /** Hay un campo de texto normal enfocado en el TV. */
    val hasTextField get() = focus.active

    /** El TV admite que se le hable desde el celular. */
    val canTalk get() = features and VOICE != 0

    fun press(key: Key) = pressCode(key.code)

    fun pressCode(code: Int, direction: Int = SHORT) =
        send(Wire.bytes(10, Wire.message(Wire.int(1, code), Wire.int(2, direction))))

    /** Inserta en el campo enfocado, con cualquier carácter. Solo sirve si [hasTextField]. */
    fun insertText(text: String) = send(focus.insertion(text))

    /** Abre una app del TV por su enlace. El TV no avisa si no la tiene. */
    fun launch(link: String) = send(Wire.bytes(90, Wire.string(1, link)))

    /** Habla con la app del TV que ya esté escuchando o, si no hay ninguna, abre el asistente. Bloquea hasta que el TV responde. */
    fun startVoice(): Voice {
        if (!canTalk) throw NoVoice()
        waiting.takeIf { it != 0 }?.let { return beginVoice(it) }
        val asked = CompletableFuture<Int>()
        voiceAsked = asked
        try {
            press(Key.SEARCH)
            val id = try { asked.get(VOICE_WAIT_MS, TimeUnit.MILLISECONDS) } catch (_: TimeoutException) { throw NoVoice() }
            return beginVoice(id)
        } finally {
            voiceAsked = null
        }
    }

    private fun beginVoice(id: Int): Voice {
        setWaiting(0)
        return Voice(id, ::send).also { voice = it; send(Wire.bytes(30, Wire.int(1, id))) }
    }

    private fun setWaiting(id: Int) {
        val changed = (waiting != 0) != (id != 0)
        waiting = id
        if (changed) listener.onListening(id != 0)
    }

    private fun voiceOpened(id: Int) {
        val current = voice?.takeIf { !it.ended }
        when {
            voiceAsked?.complete(id) == true -> {}
            // El TV reemplazó la sesión mientras se hablaba: la voz sigue en la nueva.
            current != null -> { current.id = id; send(Wire.bytes(30, Wire.int(1, id))) }
            else -> setWaiting(id)
        }
    }

    private fun voiceClosed(id: Int) {
        voice?.let { if (it.id == id) it.ended = true }
        if (waiting == id) setWaiting(0)
    }

    private fun send(message: ByteArray) = synchronized(writeLock) {
        socket.outputStream.write(Wire.frame(message))
        socket.outputStream.flush()
    }

    private fun listen() {
        var heard = false
        try {
            while (true) {
                val message = Wire.parse(Wire.readFrame(socket.inputStream))
                heard = true
                handle(message)
            }
        } catch (e: Exception) {
            val wasClosed = closed
            close()
            if (!wasClosed) listener.onClosed(if (heard) asNotPaired(e) else refused(e))
        }
    }

    private fun handle(message: List<Wire.Field>) {
        for (field in message) when (field.number) {
            1 -> {
                features = message.nested(1).int(1) and WANTED
                val me = Wire.message(Wire.int(3, 1), Wire.string(4, "1"), Wire.string(5, "atvremote"), Wire.string(6, "1.0.0"))
                send(Wire.bytes(1, Wire.message(Wire.int(1, features), Wire.bytes(2, me))))
            }
            2 -> send(Wire.bytes(2, Wire.int(1, features)))
            8 -> send(Wire.bytes(9, Wire.int(1, message.nested(8).int(1))))
            30 -> voiceOpened(message.nested(30).int(1))
            31 -> voiceClosed(message.nested(31).int(1))   // al TV se le avisa con el 32; él avisa con el 31
            20, 21, 22 -> focus.update(message)
            40 -> {
                // El TV envía un latido cada pocos segundos: si calla, la conexión murió.
                socket.soTimeout = SILENCE_MS
                listener.onPower(message.nested(40).int(1) != 0)
                listener.onReady()
            }
            50 -> message.nested(50).let { listener.onVolume(it.int(7), it.int(6), it.int(8) != 0) }
        }
    }

    override fun close() {
        closed = true
        voice?.ended = true
        runCatching { socket.close() }
    }

    companion object {
        const val SHORT = 3
        private const val SILENCE_MS = 20_000
        private const val VOICE_WAIT_MS = 3000L
        private const val VOICE = 8
        private const val WANTED = 1 or 2 or 4 or VOICE or 32 or 64 or 512   // latido, teclas, texto, voz, encendido, volumen y apps

        fun connect(host: String, identity: Identity, pin: String, listener: Listener): Remote {
            val socket = try { TvTls.connect(host, TvTls.REMOTE_PORT, identity, pin) } catch (e: Exception) { throw refused(e) }
            val remote = Remote(socket, listener)
            thread(name = "tv-remote", isDaemon = true) { remote.listen() }
            return remote
        }
    }
}
