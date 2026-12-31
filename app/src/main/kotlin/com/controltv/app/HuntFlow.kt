package com.controltv.app

import android.content.Context
import com.controltv.core.Adb
import com.controltv.core.AdbEar
import com.controltv.core.AdbNotApproved
import com.controltv.core.Brand
import com.controltv.core.Credentials
import com.controltv.core.Identity
import com.controltv.core.IrEar
import com.controltv.core.IrHunt
import com.controltv.core.IrRemote
import com.controltv.core.IrSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.ConnectException

/** Encontrar solo el código infrarrojo de un Android TV: el celular envía señales y el televisor dice por Wi-Fi cuál entendió. */
class HuntFlow(
    private val context: Context, private val scope: CoroutineScope, private val state: MutableStateFlow<UiState>, private val infrared: Infrared,
    private val identity: () -> Identity, private val phoneName: String, private val onSaved: (Tv) -> Unit,
) {
    private var job: Job? = null
    @Volatile private var ear: IrEar? = null
    /** Cortes seguidos de la conexión. */
    private var cuts = 0
    /** Lo encontrado hasta ahora; se conserva aunque se corte a la mitad. */
    private var found: MutableMap<String, IrSignal> = LinkedHashMap()
    /** Órdenes que ya se enviaron al buscar botones. */
    private var tried: MutableSet<String> = HashSet()
    /** El botón que se está buscando otra vez, como estaba. */
    private var old: Map<String, IrSignal> = emptyMap()
    /** Una señal del control: las demás se arman cambiándole la orden. */
    private var like: IrSignal? = null

    private val progress = context.getSharedPreferences("infrarrojo", Context.MODE_PRIVATE)
    private val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
    private fun mark(tv: Tv, long: Boolean) = "$version/tele/${tv.id}/$long"

    private val screen get() = state.value.screen as? Screen.IrHunt
    private fun change(edit: (Screen.IrHunt) -> Screen.IrHunt) = state.update { s -> (s.screen as? Screen.IrHunt)?.let { s.copy(screen = edit(it)) } ?: s }

    fun open(tv: Tv) {
        stop()
        like = null
        old = emptyMap()
        found = LinkedHashMap()
        tried = HashSet()
        state.update { it.copy(searching = false, screen = Screen.IrHunt(tv, resume = progress.getInt(mark(tv, false), 0), resumeLong = progress.getInt(mark(tv, true), 0))) }
    }

    /** Completa un control ya guardado; [ear] es el mismo televisor, conectado por Wi-Fi. */
    fun extend(remote: Tv, ear: Tv) = extend(remote, ear, null)

    /** Lo mismo, y además vuelve a buscar [wrong], un botón que quedó mal. Si no aparece, se queda como estaba. */
    fun extend(remote: Tv, ear: Tv, wrong: String?) {
        stop()
        found = LinkedHashMap(IrRemote.load(remote.credentials?.secret.orEmpty()).buttons)
        like = found.values.filter { it.device != null }.groupBy { it.device }.maxByOrNull { it.value.size }?.value?.first() ?: return
        old = found.filterKeys { it == wrong }
        found -= old.keys
        tried = HashSet()
        state.update { it.copy(searching = false, screen = Screen.IrHunt(ear, HuntStep.FOUND, code = like!!.text, buttons = found.keys.toSet(), replacing = remote)) }
    }

    /** [long]: también las direcciones de 16 bits, que toman horas. */
    fun search(long: Boolean = false, from: Int = 0) { cuts = 0; go(long, from) }

    private fun go(long: Boolean, from: Int) = run { tv, hunt, active ->
        val saved = progress.edit()
        change { it.copy(step = HuntStep.SEARCHING, total = if (long) hunt.long else hunt.short.size, index = from, long = long) }
        val got = hunt.find(from, long) { i ->
            change { it.copy(index = i) }
            if (i == from + 50) cuts = 0   // la conexión volvió de verdad
            if (i % 50 == 0) saved.putInt(mark(tv, long), i).apply()
        }
        if (got == null) {
            if (active()) { saved.putInt(mark(tv, long), 0).apply(); change { it.copy(step = HuntStep.NOTHING, resume = 0, resumeLong = 0) } }
            return@run
        }
        like = got.signal
        found = hunt.start(got)
        tried = HashSet()
        saved.putInt(mark(tv, long), 0).apply()
        change { it.copy(step = HuntStep.LEARNING, code = got.signal.text) }
        hunt.known(got, found, tried, ::count)
        rest(hunt)
    }

    /** Busca a ciegas los botones que faltan. */
    fun complete() { cuts = 0; finish() }

    private fun finish() = run { _, hunt, _ ->
        change { it.copy(step = HuntStep.LEARNING) }
        rest(hunt)
    }

    /** Los que no se conocen de antemano, hasta tener los principales. */
    private fun rest(hunt: IrHunt) {
        try {
            // Si se probaron todas y faltan, la próxima vez se repiten: alguna pudo no llegar.
            if (hunt.complete(like ?: return, found, tried) { count() }) tried = HashSet()
        } catch (_: IrHunt.ServiceKey) {
            change { it.copy(error = "Paré porque llegó una tecla de servicio del fabricante. Mira si cambió algo en la tele. Puedes guardar así o seguir con las que faltan: esa no se repite.") }
        }
        show()
    }

    private fun count() { cuts = 0; change { it.copy(buttons = found.keys.toSet(), index = tried.size) } }

    private fun show() = change { it.copy(step = HuntStep.FOUND, buttons = found.keys.toSet(), left = tried.size) }

    private fun run(work: suspend (Tv, IrHunt, () -> Boolean) -> Unit) {
        val tv = screen?.tv ?: return
        stop()
        change { it.copy(step = HuntStep.CONNECTING, error = null) }
        job = scope.launch {
            val here = coroutineContext[Job]!!
            var mine: IrEar? = null
            try {
                withContext(Dispatchers.IO) {
                    val adb = Adb.connect(tv.host, identity(), "ControlTV@${phoneName.filter(Char::isLetterOrDigit)}", approvalMs = 120_000) { if (here.isActive) change { it.copy(step = HuntStep.ASKING) } }
                    mine = AdbEar(adb)
                    ear = mine
                    ensureActive()
                    work(tv, IrHunt(infrared.book, mine!!, { infrared.send(it.wave()) }, active = { here.isActive })) { here.isActive }
                }
            } catch (e: Exception) {
                ensureActive()
                val last = screen
                // El Wi-Fi de una casa parpadea: se vuelve a conectar y sigue sola.
                if (last != null && (last.step == HuntStep.SEARCHING || last.step == HuntStep.LEARNING || cuts > 0) && cuts < CUTS) {
                    cuts++
                    change { it.copy(step = HuntStep.CONNECTING) }
                    delay(3000)
                    return@launch if (like != null) finish() else go(last.long, maxOf(last.index - BACK, 0))
                }
                change {
                    it.copy(
                        step = if (like != null) HuntStep.FOUND else HuntStep.READY, buttons = found.keys.toSet(),
                        resume = if (last?.long == false && last.total > 0) maxOf(last.index - BACK, 0) else it.resume,
                        resumeLong = if (last?.long == true) maxOf(last.index - BACK, 0) else it.resumeLong,
                        error = when (e) {
                            is ConnectException -> "El televisor no deja escuchar. Conéctalo primero por Wi-Fi y activa el mouse en Táctil: usa el mismo permiso."
                            is AdbNotApproved -> "Nadie aceptó el permiso en el televisor. Inténtalo otra vez y elige «Permitir»."
                            else -> if ((last?.index ?: 0) > 0) "Se cortó la conexión. Si el televisor se apagó, ¡buena señal!: entendió la de encendido. Enciéndelo y sigue desde donde iba." else "El televisor no respondió. Revisa que esté encendido y en el mismo Wi-Fi."
                        },
                    )
                }
            } finally {
                mine?.close()
            }
        }
    }

    fun save() {
        val now = screen ?: return
        if (found.isEmpty()) return
        val keys = Credentials(IrRemote(old + found).save(), null, false)
        stop()
        now.replacing?.let { return onSaved(it.copy(credentials = keys)) }
        onSaved(Tv("ir-" + System.currentTimeMillis(), (now.tv.name + " infrarrojo").take(60), "", "", brand = Brand.INFRARED, credentials = keys))
    }

    /** Detiene la búsqueda y deja anotado por dónde iba. */
    fun pause() {
        val now = screen ?: return
        val busy = job?.isActive == true
        stop()
        if (!busy) return
        val at = maxOf(now.index - BACK, 0)
        if (like != null) return show()
        if (now.step == HuntStep.SEARCHING) progress.edit().putInt(mark(now.tv, now.long), at).apply()
        change { it.copy(step = HuntStep.READY, resume = if (now.long || now.step != HuntStep.SEARCHING) it.resume else at, resumeLong = if (now.long && now.step == HuntStep.SEARCHING) at else it.resumeLong) }
    }

    private fun stop() {
        job?.cancel()
        job = null
        ear?.let { old -> scope.launch(Dispatchers.IO) { runCatching { old.close() } } }
        ear = null
    }

    private companion object {
        /** Al seguir otro día se repiten unas pocas: la que acertó pudo ser una de las últimas. */
        const val BACK = 15
        const val CUTS = 5
    }
}
