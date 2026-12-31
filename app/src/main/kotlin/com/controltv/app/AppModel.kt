package com.controltv.app

import android.annotation.SuppressLint
import android.app.Application
import android.content.ClipData
import android.content.Intent
import androidx.core.content.FileProvider
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.controltv.core.Adb
import com.controltv.core.AdbNotApproved
import com.controltv.core.Brand
import com.controltv.core.ClosedAtOnce
import com.controltv.core.Credentials
import com.controltv.core.Identity
import com.controltv.core.IrRemote
import com.controltv.core.IrTv
import com.controltv.core.HidTv
import com.controltv.core.Key
import com.controltv.core.LgTv
import com.controltv.core.NoVoice
import com.controltv.core.Lan
import com.controltv.core.NotAllowed
import com.controltv.core.NotPaired
import com.controltv.core.NotSupported
import com.controltv.core.Pairing
import com.controltv.core.Pointer
import com.controltv.core.Remote
import com.controltv.core.SamsungTv
import com.controltv.core.SmartTv
import com.controltv.core.StreamApp
import com.controltv.core.TvIdentityChanged
import com.controltv.core.TvInfo
import com.controltv.core.Typing
import com.controltv.core.VidaaTv
import com.controltv.core.Voice
import com.controltv.core.WrongCode
import com.controltv.core.wakeOnLan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
import java.util.concurrent.atomic.AtomicInteger

private const val TALK_LIMIT_S = 15
private const val TOO_NEW = "Este televisor usa una versión de VIDAA que la app todavía no puede manejar."

enum class Link { CONNECTING, READY, RETRYING }
/** Android TV vincula con un código; LG y Samsung, aceptando un aviso en el televisor; VIDAA no pide nada. */
enum class PairStep { REQUESTING, CODE, CHECKING, APPROVE, REFUSED }

/** Agregar un televisor por Bluetooth. WAITING: el televisor busca al celular, y no al revés. */
enum class BtStep { PERMISSION, TURN_ON, SEARCHING, CHOOSING, PAIRING, WAITING, UNSUPPORTED }

/** Búsqueda en la que el televisor confirma las señales. LEARNING: ya contestó y se averiguan sus botones. */
enum class HuntStep { READY, CONNECTING, ASKING, SEARCHING, LEARNING, FOUND, NOTHING }

enum class IrStep { LOADING, TESTING, NOTHING, DONE }

sealed interface PointerState {
    data object Off : PointerState
    data object Connecting : PointerState
    /** El TV está preguntando si permite la depuración. */
    data object AskingOnTv : PointerState
    data object Ready : PointerState
    /** [unanswered]: el TV preguntó y nadie aceptó. */
    data class Failed(val message: String, val unanswered: Boolean = false) : PointerState
}

sealed interface Screen {
    data object Tvs : Screen
    data class Pair(val tv: TvInfo, val step: PairStep, val error: String? = null) : Screen
    data class Control(val tv: Tv, val link: Link) : Screen
    /** Marcas con control infrarrojo; null mientras se leen. */
    data class IrBrands(val names: List<String>? = null) : Screen
    /** Prueba de señales. [sent]: ya se envió la actual y falta saber si funcionó. [startsWith]: marcas por las que se empieza si [brand] no tiene códigos. [untried]: señales menos comunes que faltan. [resume]: hasta dónde se llegó otro día. */
    data class IrTest(
        val brand: String?, val replacing: Tv?, val startsWith: List<String>?, val step: IrStep = IrStep.LOADING, val button: String? = null,
        val index: Int = 0, val total: Int = 0, val sent: Boolean = false, val matched: Boolean = false, val auto: Boolean = false, val buttons: Int = 0,
        val untried: Int = 0, val resume: Int = 0,
    ) : Screen
    /** [tv]: el Android TV que confirma. [long]: la búsqueda de horas. [resume] y [resumeLong]: por dónde seguir. [left]: órdenes ya enviadas al buscar botones; con más de 0 se puede seguir. [replacing]: el control guardado que se está completando. */
    data class IrHunt(
        val tv: Tv, val step: HuntStep = HuntStep.READY, val index: Int = 0, val total: Int = 0, val long: Boolean = false, val resume: Int = 0, val resumeLong: Int = 0,
        val code: String = "", val buttons: Set<String> = emptySet(), val left: Int = 0, val replacing: Tv? = null, val error: String? = null,
    ) : Screen
    /** [name]: el televisor con el que se está emparejando. [location]: este Android pide la Ubicación encendida para buscar. */
    data class Bluetooth(val step: BtStep, val found: List<BtDevice> = emptyList(), val name: String? = null, val error: String? = null, val location: Boolean = false) : Screen
    /** Arreglar un botón. [button] null: falta elegirlo; [total] null: buscando señales. */
    data class IrFix(val tv: Tv, val button: String? = null, val index: Int = 0, val total: Int? = null, val sent: Boolean = false) : Screen
    /** Por qué no aparece un televisor. [target]: la IP que se está revisando. [answering]: equipos que han contestado. */
    data class Doctor(
        val target: String? = null, val running: Boolean = true, val net: com.controltv.core.Doctor.Net? = null, val answering: Int = 0, val hosts: List<com.controltv.core.Doctor.Host> = emptyList(),
        val path: List<String> = emptyList(), val end: com.controltv.core.Doctor.Conclusion? = null, val report: String? = null,
    ) : Screen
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
    /** El celular tiene emisor infrarrojo. */
    val infrared: Boolean = false,
    /** El celular tiene Bluetooth y su Android permite usarlo como control. */
    val bluetooth: Boolean = false,
)

/** Apps con botón propio. [link] es el enlace que abre solo esa app; [id], su nombre interno en el TV. */
enum class TvApp(val label: String, val id: String, val link: String, val stream: StreamApp) {
    YOUTUBE("YouTube", "com.google.android.youtube.tv", "vnd.youtube://", StreamApp.YOUTUBE),
    NETFLIX("Netflix", "com.netflix.ninja", "netflix://", StreamApp.NETFLIX),
    PRIME("Prime Video", "com.amazon.amazonvideo.livingroom", "https://app.primevideo.com", StreamApp.PRIME),
    DISNEY("Disney+", "com.disney.disneyplus", "disneyplus://www.disneyplus.com", StreamApp.DISNEY),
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
    /** El LG, Samsung, VIDAA o televisor por infrarrojo en uso; con un Android TV es null. */
    @Volatile private var smart: SmartTv? = null
    /** Conexión a un LG o Samsung que quizá todavía espera el permiso. */
    @Volatile private var dialing: java.io.Closeable? = null

    private val infrared = Infrared(app)
    private val irWaiting = AtomicInteger()
    val ir = IrFlow(app, viewModelScope, state, infrared, sendOrder, ::open)
    private val bluetooth = Bluetooth.of(app)
    val bt = BtFlow(viewModelScope, state, bluetooth, ::open)
    val irFix = IrFix(viewModelScope, state, infrared, sendOrder, ::open)

    val hunt = HuntFlow(app, viewModelScope, state, infrared, { identity }, phoneName, ::open)

    val doctor = DoctorFlow(app, viewModelScope, state, { finder }, { identity })

    init {
        val tvs = saved.all()
        state.update { it.copy(infrared = infrared.present, bluetooth = bluetooth.present, saved = tvs, screen = tvs.firstOrNull()?.let { tv -> Screen.Control(tv, Link.CONNECTING) } ?: Screen.Tvs) }
    }

    // ---- Ciclo de vida: fuera de pantalla no se mantiene ninguna conexión ----

    fun onStart() {
        when (val screen = state.value.screen) {
            is Screen.Control -> link(screen.tv)
            is Screen.Tvs -> search()
            // LG y Samsung: al salir se dejó de esperar el permiso; al volver se pide otra vez.
            is Screen.Pair -> if (screen.step == PairStep.APPROVE) startPairing(screen.tv)
            is Screen.IrFix -> linkInfrared(screen.tv)
            is Screen.Bluetooth -> if (screen.step != BtStep.UNSUPPORTED) bt.start(screen.error)
            is Screen.IrBrands, is Screen.IrTest, is Screen.IrHunt -> {}
            is Screen.Doctor -> if (screen.end == null) doctor.start(screen.target)
        }
    }

    fun onStop() {
        ir.stop()
        bt.stop()
        hunt.pause()
        doctor.stop()
        searchJob?.cancel()
        if ((state.value.screen as? Screen.Pair)?.step == PairStep.APPROVE) pairJob?.cancel()
        unlink()
        bluetooth.release()
        viewModelScope.launch(io) { finder.release() }
    }

    override fun onCleared() {
        unlink()
        bluetooth.release()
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
        val host = validIp(text) ?: return
        viewModelScope.launch {
            val tv = withContext(io) { finder.identify(host) }
            // Decir «no lo encontré» no ayuda: se revisa y se explica por qué.
            if (tv == null) doctor.start(host) else choose(tv)
        }
    }

    private fun validIp(text: String): String? = text.trim().takeIf { Lan.number(it) != null }.also { if (it == null) notify("La IP tiene este formato: 192.168.1.50") }

    fun diagnose(ip: String? = null) {
        searchJob?.cancel()
        doctor.start(if (ip == null) null else validIp(ip) ?: return)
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

    /** Pasa el control infrarrojo a otro celular o persona como archivo. Solo lleva los códigos de los botones. */
    fun shareRemote(tv: Tv) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            runCatching {
                val file = withContext(io) {
                    val folder = File(app.cacheDir, "compartir").apply { deleteRecursively(); mkdirs() }
                    File(folder, tv.name.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').ifEmpty { "control" } + ".ir").apply { writeText(IrRemote.load(tv.credentials?.secret.orEmpty()).toFile()) }
                }
                val link = FileProvider.getUriForFile(app, "${app.packageName}.archivos", file)
                val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, link).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = ClipData.newRawUri(file.name, link)
                app.startActivity(Intent.createChooser(send, "Compartir este control").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { notify("No se pudo compartir el control.") }
        }
    }

    fun forget(tv: Tv) {
        saved.remove(tv.id)
        state.update { it.copy(saved = saved.all()) }
    }

    fun showTvs() {
        ir.stop()
        bt.stop()
        doctor.stop()
        unlink()
        bluetooth.release()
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
        if (tv.brand != Brand.ANDROID) return askPermission(tv, reason)
        state.update { it.copy(searching = false, screen = Screen.Pair(tv, PairStep.REQUESTING)) }
        pairJob = viewModelScope.launch {
            val started = withContext(io) { runCatching { Pairing.start(tv.host, identity, "Control TV ($phoneName)") } }
            started.onSuccess {
                pairing = it
                pairStep(PairStep.CODE, reason)
            }.onFailure { pairStep(PairStep.CODE, "El televisor no respondió. Enciéndelo y toca \"Pedir otro código\".") }
        }
    }

    /** LG y Samsung: alguien tiene que aceptar el aviso que aparece en el televisor. Un VIDAA conecta directo. */
    private fun askPermission(tv: TvInfo, reason: String?) {
        closeLater(dialing)
        dialing = null
        state.update { it.copy(searching = false, screen = Screen.Pair(tv, PairStep.APPROVE, reason)) }
        pairJob = viewModelScope.launch {
            try {
                val session = dial(tv, null)
                dialing = null
                val paired = Tv(tv.id, tv.name, tv.host, "", brand = tv.brand, credentials = session.tv.credentials)
                store(paired)
                state.update { it.copy(screen = Screen.Control(paired, Link.CONNECTING)) }
                // Se sigue con la misma conexión: algunos Samsung preguntan de nuevo en cada una.
                link(paired, session)
            } catch (e: Exception) {
                ensureActive()   // si ya se canceló, este fallo es de un intento viejo
                pairStep(
                    PairStep.REFUSED,
                    if (e is NotSupported) TOO_NEW
                    else if (e is NotAllowed) "No se aceptó el permiso. Toca «Intentar de nuevo» y elige «Permitir» en el televisor." + if (tv.brand == Brand.SAMSUNG) " Si el aviso ya no sale, en el televisor entra a Ajustes → General → Administrador de dispositivos externos → Administrador de conexión de dispositivos → Lista de dispositivos, y permite este celular." else ""
                    else "El televisor no respondió. Enciéndelo y toca «Intentar de nuevo».",
                )
            }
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

    private class Session(val tv: SmartTv, val lost: CompletableDeferred<Exception>, val volume: () -> Pair<Int, Boolean>?)

    /** Conecta con un LG, Samsung o VIDAA. Sin [saved], espera a que acepten el aviso. */
    private suspend fun dial(tv: TvInfo, saved: Credentials?): Session {
        if (tv.brand == Brand.BLUETOOTH) {
            val lost = CompletableDeferred<Exception>()
            return Session(bluetooth.connect(tv.host) { lost.complete(it) }, lost) { null }
        }
        val job = kotlin.coroutines.coroutineContext[Job]
        val lost = CompletableDeferred<Exception>()
        var volume: Pair<Int, Boolean>? = null
        val listener = object : SmartTv.Listener {
            override fun onVolume(level: Int, muted: Boolean) {
                volume = level to muted
                if (smart != null) state.update { it.copy(volume = level, muted = muted) }
            }
            override fun onClosed(error: Exception) { lost.complete(error) }
        }
        val opened = { socket: java.io.Closeable -> if (job?.isActive == false) socket.close() else dialing = socket }
        val live = withContext(io) {
            finder.stayOnWifi()
            when (tv.brand) {
                Brand.SAMSUNG -> SamsungTv.connect(tv.host, identity, saved, listener, opened = opened)
                Brand.VIDAA -> VidaaTv.connect(tv.host, identity, listener, opened = opened)
                else -> LgTv.connect(tv.host, identity, saved, listener, opened = opened)
            }
        }
        return Session(live, lost) { volume }
    }

    private fun linkSmart(first: Tv, live: Session?) {
        linkJob = viewModelScope.launch {
            var tv = first
            var session = live
            var failures = 0
            while (true) {
                try {
                    val current = session ?: dial(tv.info, tv.credentials)
                    smart = current.tv
                    current.volume()?.let { (level, muted) -> state.update { it.copy(volume = level, muted = muted) } }
                    failures = 0
                    if (current.tv.credentials != tv.credentials) tv = tv.copy(credentials = current.tv.credentials).also(::store)
                    setLink(tv, Link.READY)
                    throw current.lost.await()
                } catch (e: Exception) {
                    ensureActive()   // un intento viejo no debe tocar el televisor que se abrió después
                    if (e is NotAllowed) return@launch startPairing(tv.info, "El televisor pide permiso otra vez.")
                    if (generateSequence<Throwable>(e) { it.cause }.any { it is TvIdentityChanged }) return@launch forgotten(tv)
                    if (tv.brand == Brand.BLUETOOTH && failures == 0) bluetoothTrouble(e)?.let(::notify)
                    // Una sola negativa puede ser del rato en que el TV no acepta conexiones.
                    if (e is NotSupported && failures >= 2) { notify(TOO_NEW); return@launch showTvs() }
                }
                session = null
                smart = null
                failures++
                setLink(tv, Link.RETRYING)
                // Los VIDAA cortan cada pocos minutos y tardan unos 20 segundos en volver a atender: se insiste seguido.
                val vidaa = tv.brand == Brand.VIDAA
                if (failures == 2 && !vidaa && tv.brand != Brand.BLUETOOTH) tv = relocated(tv)
                delay(minOf(1000L * failures, if (vidaa) 3000L else 8000L))
            }
        }
    }

    /** Lo que la persona puede arreglar. null: solo queda esperar a que el televisor conteste. */
    private fun bluetoothTrouble(error: Exception) = when {
        !bluetooth.allowed() -> "Falta el permiso de dispositivos cercanos. Actívalo en los ajustes de la app."
        !bluetooth.on -> "Enciende el Bluetooth del celular. La app se conecta sola."
        error is NoHid -> "El celular no dejó usar el Bluetooth como control. Cierra otras apps de control remoto y vuelve a abrir esta."
        else -> null
    }

    private fun forgotten(tv: Tv) {
        forget(tv)
        notify("Este televisor fue restablecido. Vincúlalo de nuevo.")
        showTvs()
    }

    /** Quizá el router le dio otra dirección. */
    private suspend fun relocated(tv: Tv): Tv {
        val moved = finder.search().firstOrNull { it.id == tv.id }
        return if (moved == null || moved.host == tv.host) tv else tv.copy(host = moved.host).also(::store)
    }

    /** No hay conexión que mantener: el televisor recibe y nunca contesta. */
    private fun linkInfrared(tv: Tv) {
        smart = IrTv(IrRemote.load(tv.credentials?.secret.orEmpty()), infrared::send)
        setLink(tv, Link.READY)
    }

    private fun link(first: Tv, live: Session? = null) {
        unlink()
        if (first.brand == Brand.INFRARED) return linkInfrared(first)
        if (first.brand != Brand.ANDROID) return linkSmart(first, live)
        linkJob = viewModelScope.launch {
            var tv = first
            var failures = 0
            var refusals = 0
            while (true) {
                val lost = CompletableDeferred<Exception?>()
                try {
                    val ready = CompletableDeferred<Unit>()
                    remote = withContext(io) { finder.stayOnWifi(); Remote.connect(tv.host, identity, tv.pin, events(ready, lost)) }
                    withTimeout(8000) { ready.await() }
                    failures = 0
                    refusals = 0
                    setLink(tv, Link.READY)
                    if (tv.pointer && pointer?.isOpen != true) startPointer()
                    lost.await()?.let { throw it }
                } catch (e: Exception) {
                    ensureActive()
                    if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                    refusals = if (e is ClosedAtOnce) refusals + 1 else 0
                    if (e is NotPaired || refusals == 3) {
                        startPairing(TvInfo(tv.id, tv.name, tv.host), "El televisor olvidó este celular. Escribe el código nuevo.")
                        return@launch
                    }
                    if (generateSequence<Throwable>(e) { it.cause }.any { it is TvIdentityChanged }) {
                        forgotten(tv)
                        return@launch
                    }
                }
                closeLater(remote)
                remote = null
                state.update { it.copy(tvListening = false) }
                failures++
                setLink(tv, Link.RETRYING)
                if (failures == 2) tv = relocated(tv)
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
        closeLater(smart)
        closeLater(dialing)
        remote = null
        pointer = null
        smart = null
        dialing = null
        state.update { it.copy(pointer = PointerState.Off, volume = null, muted = false, tvListening = false) }
    }

    // ---- Mouse ----

    fun startPointer() {
        val tv = (state.value.screen as? Screen.Control)?.tv ?: return
        if (tv.brand != Brand.ANDROID) return
        pointerJob?.cancel()
        closeLater(pointer)
        pointer = null
        state.update { it.copy(pointer = PointerState.Connecting) }
        pointerJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            val result = withContext(io) {
                runCatching {
                    val adb = Adb.connect(tv.host, identity, "ControlTV@${phoneName.filter(Char::isLetterOrDigit)}", approvalMs = 120_000) {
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
                            unanswered = error is AdbNotApproved,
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

    fun movePointer(dx: Int, dy: Int) { smart?.move(dx, dy) ?: pointer?.move(dx, dy) }
    fun scroll(steps: Int) { smart?.scroll(steps) ?: pointer?.scroll(steps) }
    fun click() { smart?.click() ?: pointer?.click() }
    fun holdClick(down: Boolean) { smart?.hold(down) ?: pointer?.hold(down) }

    // ---- Teclas y texto ----

    fun press(key: Key) {
        val screen = state.value.screen as? Screen.Control
        if (key == Key.POWER && smart == null && screen != null && screen.tv.brand != Brand.ANDROID)
            return if (screen.link == Link.CONNECTING) notify("Espera a que se conecte el televisor.") else wake(screen.tv)
        if (smart is IrTv) return pressInfrared(key)
        viewModelScope.launch(sendOrder) { runCatching { smart?.press(key) ?: remote?.press(key) } }
    }

    /** Cada señal tarda una décima de segundo o más: si se acumulan, el volumen seguiría subiendo después de soltar. */
    private fun pressInfrared(key: Key) {
        if (irWaiting.get() >= 2) return
        irWaiting.incrementAndGet()
        viewModelScope.launch(sendOrder) {
            try { smart?.press(key) } catch (_: Exception) { notify("El celular no pudo enviar la señal.") } finally { irWaiting.decrementAndGet() }
        }
    }

    private fun wake(tv: Tv) {
        val macs = tv.credentials?.macs.orEmpty()
        if (tv.brand == Brand.VIDAA) return notify("Si el televisor está encendido, espera unos segundos: se está reconectando. Si está apagado, enciéndelo con su control original.")
        if (tv.brand == Brand.BLUETOOTH) return notify("El televisor no está conectado. Si está apagado, enciéndelo con el botón que trae en el borde o por detrás.")
        if (macs.isEmpty()) return notify("Este televisor solo se puede encender con su control original.")
        notify("Intentando encender el televisor. Si no enciende, activa en sus ajustes el encendido por Wi-Fi.")
        viewModelScope.launch(io) { macs.forEach { runCatching { wakeOnLan(it) } } }
    }

    fun digit(number: Int) {
        viewModelScope.launch(sendOrder) { runCatching { smart?.digit(number) ?: remote?.pressCode(7 + number) } }
    }

    fun open(app: TvApp) {
        smart?.let { tv ->
            viewModelScope.launch(io) {
                val opened = runCatching { tv.open(app.stream) }
                if (opened.isFailure) notify("No se pudo abrir ${app.label}. Inténtalo otra vez.")
                else if (opened.getOrNull() == false) notify("${app.label} no está instalada en este televisor.")
            }
            return
        }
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
        smart?.let { tv ->
            viewModelScope.launch {
                when (withContext(sendOrder) { runCatching { tv.type(text) } }.getOrNull()) {
                    true -> {
                        onSent()
                        if (tv is HidTv && Typing.plain(text) != text) notify("Por Bluetooth se escribe sin tildes ni ñ.")
                    }
                    // El texto se conserva en el celular por si no llegó.
                    false -> notify("¿No apareció en el televisor? Entra primero donde se escribe, hasta que salga su teclado, y envíalo otra vez. YouTube y otras apps con teclado propio pueden no aceptarlo.")
                    null -> notify("No se pudo enviar el texto. Inténtalo otra vez.")
                }
            }
            return
        }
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
