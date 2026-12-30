package com.controltv.app

import android.annotation.SuppressLint
import android.app.Application
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.controltv.core.Adb
import com.controltv.core.AdbNotApproved
import com.controltv.core.ClosedAtOnce
import com.controltv.core.Identity
import com.controltv.core.Key
import com.controltv.core.NoVoice
import com.controltv.core.NotPaired
import com.controltv.core.Pairing
import com.controltv.core.Pointer
import com.controltv.core.Remote
import com.controltv.core.TvIdentityChanged
import com.controltv.core.TvInfo
import com.controltv.core.TvTls
import com.controltv.core.Typing
import com.controltv.core.Voice
import com.controltv.core.WrongCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.net.ConnectException

private const val TALK_LIMIT_S = 15

enum class Link { CONNECTING, READY, RETRYING }
enum class PairStep { REQUESTING, CODE, CHECKING }

sealed interface PointerState {
    data object Off : PointerState
    data object Connecting : PointerState
    /** El TV está preguntando si permite la depuración. */
    data object AskingOnTv : PointerState
    data object Ready : PointerState
    data class Failed(val message: String) : PointerState
}

sealed interface Screen {
    data object Tvs : Screen
    data class Pair(val tv: TvInfo, val step: PairStep, val error: String? = null) : Screen
    data class Control(val tv: Tv, val link: Link) : Screen
}

data class UiState(
    val screen: Screen = Screen.Tvs,
    val saved: List<Tv> = emptyList(),
    val found: List<TvInfo> = emptyList(),
    val searching: Boolean = false,
    val noWifi: Boolean = false,
    val pointer: PointerState = PointerState.Off,
    val volume: Int? = null,
    val muted: Boolean = false,
    /** El micrófono del celular está enviando voz al televisor. */
    val talking: Boolean = false,
    /** Una app del televisor abrió su micrófono y espera la voz. */
    val tvListening: Boolean = false,
    val notice: String? = null,
)

/** Apps con botón propio. [link] es el enlace que abre solo esa app; [id], su nombre interno en el TV. */
enum class TvApp(val label: String, val id: String, val link: String) {
    YOUTUBE("YouTube", "com.google.android.youtube.tv", "vnd.youtube://"),
    NETFLIX("Netflix", "com.netflix.ninja", "netflix://"),
    PRIME("Prime Video", "com.amazon.amazonvideo.livingroom", "https://app.primevideo.com"),
    DISNEY("Disney+", "com.disney.disneyplus", "disneyplus://www.disneyplus.com"),
}

class AppModel(app: Application) : AndroidViewModel(app) {
    private val state = MutableStateFlow(UiState())
    val ui = state.asStateFlow()

    private val saved = SavedTvs(app)
    private val io = Dispatchers.IO
    private val sendOrder = Dispatchers.IO.limitedParallelism(1)   // las teclas llegan en el orden en que se tocan
    private val identity by lazy { Identity.loadOrCreate(File(app.noBackupFilesDir, "identity")) }
    private val finder by lazy { Finder(app, identity) }
    private val phoneName = Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL ?: "celular"

    private var searchJob: Job? = null
    private var linkJob: Job? = null
    private var pairJob: Job? = null
    private var pointerJob: Job? = null
    private var talkJob: Job? = null
    @Volatile private var stopTalk = false
    private var pairing: Pairing? = null
    @Volatile private var remote: Remote? = null
    @Volatile private var pointer: Pointer? = null

    init {
        val tvs = saved.all()
        state.update { it.copy(saved = tvs, screen = tvs.firstOrNull()?.let { tv -> Screen.Control(tv, Link.CONNECTING) } ?: Screen.Tvs) }
    }

    // ---- Ciclo de vida: fuera de pantalla no se mantiene ninguna conexión ----

    fun onStart() {
        when (val screen = state.value.screen) {
            is Screen.Control -> link(screen.tv)
            is Screen.Tvs -> search()
            is Screen.Pair -> {}
        }
    }

    fun onStop() {
        searchJob?.cancel()
        unlink()
    }

    override fun onCleared() {
        unlink()
        closeLater(pairing)
    }

    // ---- Buscar ----

    fun search() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val local = withContext(io) { finder.hasLocalNetwork() }
            state.update { it.copy(found = emptyList(), searching = local, noWifi = !local) }
            if (!local) return@launch
            finder.search().collect { tv ->
                state.update { s -> s.copy(found = s.found.filter { it.id != tv.id } + tv) }
                saved.all().find { it.id == tv.id && it.host != tv.host }?.let { store(it.copy(host = tv.host)) }
            }
            state.update { it.copy(searching = false) }
        }
    }

    fun addByIp(text: String) {
        val host = text.trim()
        val parts = host.split('.').map { it.toIntOrNull() }
        if (parts.size != 4 || parts.any { it == null || it !in 0..255 }) return notify("La IP tiene este formato: 192.168.1.50")
        viewModelScope.launch {
            val tv = withContext(io) { runCatching { TvTls.identify(host, identity) }.getOrNull() }
            if (tv == null) notify("No hay un Android TV en $host. Revisa que esté encendido y en el mismo Wi-Fi.") else choose(tv)
        }
    }

    fun choose(tv: TvInfo) {
        searchJob?.cancel()
        val known = saved.all().find { it.id == tv.id }
        if (known != null) open(known.copy(host = tv.host)) else startPairing(tv)
    }

    fun open(tv: Tv) {
        searchJob?.cancel()
        store(tv)
        state.update { it.copy(searching = false, screen = Screen.Control(tv, Link.CONNECTING)) }
        link(tv)
    }

    fun forget(tv: Tv) {
        saved.remove(tv.id)
        state.update { it.copy(saved = saved.all()) }
    }

    fun showTvs() {
        unlink()
        pairJob?.cancel()
        closeLater(pairing)
        pairing = null
        state.update { it.copy(screen = Screen.Tvs) }
        search()
    }

    // ---- Vincular ----

    fun startPairing(tv: TvInfo, reason: String? = null) {
        pairJob?.cancel()
        closeLater(pairing)
        pairing = null
        state.update { it.copy(searching = false, screen = Screen.Pair(tv, PairStep.REQUESTING)) }
        pairJob = viewModelScope.launch {
            val started = withContext(io) { runCatching { Pairing.start(tv.host, identity, "Control TV ($phoneName)") } }
            started.onSuccess {
                pairing = it
                pairStep(PairStep.CODE, reason)
            }.onFailure { pairStep(PairStep.CODE, "El televisor no respondió. Enciéndelo y toca \"Pedir otro código\".") }
        }
    }

    fun sendCode(code: String) {
        val screen = state.value.screen as? Screen.Pair ?: return
        val current = pairing ?: return pairStep(PairStep.CODE, "Ese código ya no sirve. Toca \"Pedir otro código\".")
        pairStep(PairStep.CHECKING)
        pairJob = viewModelScope.launch {
            withContext(io) { runCatching { current.finish(code) } }.onSuccess { pin ->
                closeLater(current)
                pairing = null
                open(Tv(screen.tv.id, screen.tv.name, screen.tv.host, pin, saved.all().find { it.id == screen.tv.id }?.pointer == true))
            }.onFailure { error ->
                if (error is WrongCode) {
                    pairStep(PairStep.CODE, "Ese código no coincide. Revisa las letras y los números.")
                } else {
                    closeLater(current)
                    pairing = null
                    pairStep(PairStep.CODE, "El código venció. Toca \"Pedir otro código\".")
                }
            }
        }
    }

    private fun pairStep(step: PairStep, error: String? = null) = state.update {
        val screen = it.screen as? Screen.Pair ?: return@update it
        it.copy(screen = screen.copy(step = step, error = error))
    }

    // ---- Conexión de control: se rehace sola mientras la app está abierta ----

    private fun link(first: Tv) {
        unlink()
        linkJob = viewModelScope.launch {
            var tv = first
            var failures = 0
            var refusals = 0
            while (true) {
                val lost = CompletableDeferred<Exception?>()
                try {
                    val ready = CompletableDeferred<Unit>()
                    remote = withContext(io) { Remote.connect(tv.host, identity, tv.pin, events(ready, lost)) }
                    withTimeout(8000) { ready.await() }
                    failures = 0
                    refusals = 0
                    setLink(tv, Link.READY)
                    if (tv.pointer && pointer?.isOpen != true) startPointer()
                    lost.await()?.let { throw it }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                    refusals = if (e is ClosedAtOnce) refusals + 1 else 0
                    if (e is NotPaired || refusals == 3) {
                        startPairing(TvInfo(tv.id, tv.name, tv.host), "El televisor olvidó este celular. Escribe el código nuevo.")
                        return@launch
                    }
                    if (generateSequence<Throwable>(e) { it.cause }.any { it is TvIdentityChanged }) {
                        forget(tv)
                        notify("Este televisor fue restablecido. Vincúlalo de nuevo.")
                        showTvs()
                        return@launch
                    }
                }
                closeLater(remote)
                remote = null
                state.update { it.copy(tvListening = false) }
                failures++
                setLink(tv, Link.RETRYING)
                // Quizá el router le dio otra dirección.
                if (failures == 2) {
                    finder.search().firstOrNull { it.id == tv.id }?.let { moved ->
                        if (moved.host != tv.host) tv = tv.copy(host = moved.host).also(::store)
                    }
                }
                delay(minOf(1000L * failures, 8000L))
                tv = saved.all().find { it.id == tv.id } ?: tv
            }
        }
    }

    private fun events(ready: CompletableDeferred<Unit>, lost: CompletableDeferred<Exception?>) = object : Remote.Listener {
        override fun onReady() { ready.complete(Unit) }
        override fun onVolume(level: Int, max: Int, muted: Boolean) =
            state.update { it.copy(volume = if (max > 0) level else null, muted = muted) }
        override fun onListening(waiting: Boolean) = state.update { it.copy(tvListening = waiting) }
        override fun onClosed(error: Exception) { ready.completeExceptionally(error); lost.complete(error) }
    }

    private fun setLink(tv: Tv, link: Link) = state.update {
        val screen = it.screen as? Screen.Control ?: return@update it
        if (screen.tv.id != tv.id) it else it.copy(screen = Screen.Control(tv, link))
    }

    private fun unlink() {
        stopTalk = true
        linkJob?.cancel()
        pointerJob?.cancel()
        closeLater(remote)
        closeLater(pointer)
        remote = null
        pointer = null
        state.update { it.copy(pointer = PointerState.Off, volume = null, muted = false, tvListening = false) }
    }

    // ---- Mouse ----

    fun startPointer() {
        val tv = (state.value.screen as? Screen.Control)?.tv ?: return
        pointerJob?.cancel()
        closeLater(pointer)
        pointer = null
        state.update { it.copy(pointer = PointerState.Connecting) }
        pointerJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            val result = withContext(io) {
                runCatching {
                    val adb = Adb.connect(tv.host, identity, "ControlTV@${phoneName.filter(Char::isLetterOrDigit)}") {
                        if (job?.isActive == true) state.update { it.copy(pointer = PointerState.AskingOnTv) }
                    }
                    val jar = getApplication<Application>().assets.open("scrcpy-server").use { it.readBytes() }
                    Pointer.start(adb, jar) { onPointerLost() }.also { if (job?.isActive != true) it.close() }
                }
            }
            result.onSuccess {
                pointer = it
                state.update { s -> s.copy(pointer = PointerState.Ready) }
                if (!tv.pointer) {
                    val updated = tv.copy(pointer = true)
                    store(updated)
                    state.update { s -> (s.screen as? Screen.Control)?.let { c -> s.copy(screen = c.copy(tv = updated)) } ?: s }
                }
            }.onFailure { error ->
                state.update {
                    it.copy(
                        pointer = PointerState.Failed(
                            when (error) {
                                is ConnectException -> "El televisor no aceptó la conexión. Revisa que «Depuración por USB» esté encendida. Si ya lo está, apágala, enciéndela y vuelve a intentarlo."
                                is AdbNotApproved -> "No se aceptó el permiso en el televisor. Inténtalo otra vez y elige \"Permitir\"."
                                else -> "No se pudo activar el mouse: ${error.message ?: "error desconocido"}."
                            },
                        ),
                    )
                }
            }
        }
    }

    private fun onPointerLost() {
        pointer = null
        state.update { it.copy(pointer = PointerState.Failed("Se perdió la conexión del mouse.")) }
    }

    fun movePointer(dx: Int, dy: Int) { pointer?.move(dx, dy) }
    fun scroll(steps: Int) { pointer?.scroll(steps) }
    fun click() { pointer?.click() }
    fun holdClick(down: Boolean) { pointer?.hold(down) }

    // ---- Teclas y texto ----

    fun press(key: Key) {
        viewModelScope.launch(sendOrder) { runCatching { remote?.press(key) } }
    }

    fun digit(number: Int) {
        viewModelScope.launch(sendOrder) { runCatching { remote?.pressCode(7 + number) } }
    }

    fun open(app: TvApp) {
        val target = remote ?: return notify("Espera a que se conecte el televisor.")
        viewModelScope.launch(io) {
            // Con el mouse activo se abre directo; sin él, el enlace puede hacer que el TV pregunte con qué abrirlo.
            val opened = pointer?.takeIf { it.isOpen }?.let { runCatching { it.openApp(app.id) }.getOrNull() }
            when (opened) {
                true -> {}
                false -> notify("${app.label} no está instalada en este televisor.")
                null -> runCatching { target.launch(app.link) }.onFailure { notify("No se pudo abrir ${app.label}. Inténtalo otra vez.") }
            }
        }
    }

    // ---- Voz ----

    /** Lleva la voz del celular a la app del TV que esté escuchando o, si no hay ninguna, a su asistente. Requiere el permiso del micrófono. */
    @SuppressLint("MissingPermission")
    fun startTalking() {
        if (talkJob?.isActive == true) return
        val target = remote ?: return notify("Espera a que se conecte el televisor.")
        stopTalk = false
        state.update { it.copy(talking = true) }
        talkJob = viewModelScope.launch(io) {
            var mic: AudioRecord? = null
            try {
                // El búfer de 4 segundos guarda lo que se dice mientras el TV abre su asistente.
                val rate = Voice.RATE
                val room = maxOf(rate * 2 * 4, AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT))
                mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, room)
                mic.startRecording()
                val voice = target.startVoice()
                val part = ByteArray(1600)
                val limit = System.nanoTime() + TALK_LIMIT_S * 1_000_000_000L
                while (!stopTalk && !voice.ended && System.nanoTime() < limit) {
                    val size = mic.read(part, 0, part.size)
                    if (size < 0) throw IOException("micrófono")
                    voice.write(part, size)
                }
                while (!voice.ended) {   // lo que quedaba grabado al soltar
                    val size = mic.read(part, 0, part.size, AudioRecord.READ_NON_BLOCKING)
                    if (size <= 0) break
                    voice.write(part, size)
                }
                voice.end()
            } catch (_: NoVoice) {
                notify("Este televisor no recibe la voz del celular. Usa Teclado → Dictar.")
            } catch (_: Exception) {
                notify("No se pudo enviar tu voz. Inténtalo otra vez.")
            } finally {
                mic?.release()
                state.update { it.copy(talking = false) }
            }
        }
    }

    fun stopTalking() { stopTalk = true }

    fun type(text: String, onSent: () -> Unit) {
        if (text.isEmpty()) return
        val target = remote ?: return notify("Espera a que se conecte el televisor.")
        viewModelScope.launch {
            val result = withContext(sendOrder) { runCatching { Typing.send(text, target, pointer) } }
            when (result.getOrNull()) {
                Typing.Result.EXACT -> onSent()
                Typing.Result.SIMPLIFIED -> { onSent(); notify("Esta app del televisor no acepta tildes ni ñ: se escribió sin ellas.") }
                Typing.Result.NEEDS_POINTER ->
                    notify("Selecciona primero dónde escribir en el televisor. En apps como YouTube hay que activar antes el mouse.")
                null -> notify("No se pudo enviar el texto. Inténtalo otra vez.")
            }
        }
    }

    fun notify(message: String?) = state.update { it.copy(notice = message) }

    private fun store(tv: Tv) {
        saved.put(tv)
        state.update { it.copy(saved = saved.all()) }
    }

    /** Cerrar una conexión segura escribe en la red: nunca en el hilo principal. */
    private fun closeLater(target: java.io.Closeable?) {
        if (target != null) Thread { runCatching { target.close() } }.start()
    }
}
