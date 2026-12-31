package com.controltv.app

import android.content.Context
import android.net.Uri
import com.controltv.core.Brand
import com.controltv.core.Credentials
import com.controltv.core.IrFinder
import com.controltv.core.IrRemote
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val AUTO_MS = 1500L
private const val MAX_FILE = 1 shl 20

/** Agregar un televisor por infrarrojo: elegir la marca, encontrar qué señales obedece y guardarlo. */
class IrFlow(
    private val context: Context, private val scope: CoroutineScope, private val state: MutableStateFlow<UiState>,
    private val infrared: Infrared, private val sendOrder: CoroutineDispatcher, private val onSaved: (Tv) -> Unit,
) {
    private var finder: IrFinder? = null
    private var remote: IrRemote? = null
    private var auto: Job? = null

    /** Hasta qué señal se llegó con cada marca. Otra versión de la app puede ordenarlas distinto: ahí se empieza de nuevo. */
    private val progress = context.getSharedPreferences("infrarrojo", Context.MODE_PRIVATE)
    private val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
    private fun mark(brand: String?) = "$version/${brand.orEmpty()}"

    private val test get() = state.value.screen as? Screen.IrTest
    private fun say(text: String) = state.update { it.copy(notice = text) }
    private fun change(edit: (Screen.IrTest) -> Screen.IrTest) = state.update { s -> (s.screen as? Screen.IrTest)?.let { s.copy(screen = edit(it)) } ?: s }

    fun chooseBrand() {
        stop()
        state.update { it.copy(searching = false, screen = Screen.IrBrands()) }
        scope.launch {
            val names = withContext(Dispatchers.IO) { runCatching { infrared.book.names }.getOrDefault(emptyList()) }
            state.update { if (it.screen is Screen.IrBrands) it.copy(screen = Screen.IrBrands(names)) else it }
        }
    }

    /** [brand] null: las señales más comunes de todas las marcas. Con [replacing], el televisor guardado conserva su nombre. */
    fun start(brand: String?, replacing: Tv? = null) {
        stop()
        state.update { it.copy(screen = Screen.IrTest(brand, replacing, startsWith = null)) }
        scope.launch {
            val (made, near) = withContext(Dispatchers.Default) { IrFinder(infrared.book.candidates(brand)) to brand?.let(infrared.book::startsWith) }
            finder = made
            change { it.copy(startsWith = near, resume = progress.getInt(mark(brand), 0)) }
            show(sent = false)
        }
    }

    private fun show(sent: Boolean) {
        val now = finder ?: return
        if (now.found) remote = now.result()
        change {
            it.copy(
                button = now.button, index = now.index, total = now.options.size, sent = sent, matched = now.matched,
                step = if (now.found) IrStep.DONE else if (now.exhausted) IrStep.NOTHING else IrStep.TESTING, buttons = if (now.found) remote!!.available.size else 0,
                untried = now.untried,
            )
        }
    }

    /** Envía la señal que se está probando. */
    fun send() {
        val now = finder ?: return
        val signal = now.signal ?: return
        // Solo cuenta la búsqueda larga, la del volumen.
        if (!now.matched && now.button == "VOLUME_UP" && now.index > progress.getInt(mark(test?.brand), 0)) progress.edit().putInt(mark(test?.brand), now.index).apply()
        scope.launch(sendOrder) { runCatching { infrared.send(signal.wave()) }.onFailure { say("El celular no pudo enviar la señal.") } }
        show(sent = true)
    }

    /** Vuelve a la señal donde se dejó otro día. */
    fun resume() {
        stop()
        finder?.goTo(test?.resume ?: return)
        change { it.copy(resume = 0) }
        show(sent = false)
    }

    fun yes() {
        stop()
        val now = finder ?: return
        val again = now.button == "MUTE"
        if (again) send()   // devuelve el sonido
        now.yes()
        show(sent = false)
    }

    fun no() {
        stop()
        val now = finder ?: return
        val last = !now.matched && now.button == "VOLUME_UP" && now.untried == 0
        if (now.no()) return send()
        if (last) progress.edit().remove(mark(test?.brand)).apply()   // se probaron todas
        show(sent = false)
    }

    /** Sigue con las señales menos comunes. */
    fun more() { stop(); finder?.more(); show(sent = false) }

    fun previous() { stop(); finder?.previous(); send() }
    fun skip() { stop(); finder?.skip(); show(sent = false) }

    /** Prueba una señal tras otra hasta que la persona avise. */
    fun tryAlone() {
        stop()
        change { it.copy(auto = true) }
        auto = scope.launch {
            send()
            while (true) {
                delay(AUTO_MS)
                val now = finder ?: break
                if (now.index + 1 >= now.options.size) break
                now.no()
                send()
            }
            change { it.copy(auto = false) }
        }
    }

    fun stop() {
        auto?.cancel()
        auto = null
        change { it.copy(auto = false) }
    }

    fun open(file: Uri) {
        scope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(file)!!.use { input ->
                        val data = ByteArray(MAX_FILE)
                        var size = 0
                        while (size < MAX_FILE) { val n = input.read(data, size, MAX_FILE - size); if (n < 0) break; size += n }
                        IrRemote.fromFile(String(data, 0, size))
                    }
                }.getOrNull()
            } ?: return@launch say("Ese archivo no trae botones de televisor. Tiene que ser un archivo .ir de Flipper Zero.")
            remote = read
            state.update { it.copy(screen = Screen.IrTest(null, null, null, step = IrStep.DONE, buttons = read.available.size)) }
        }
    }

    fun save(name: String) {
        val screen = test ?: return
        val keys = Credentials(remote?.save() ?: return, null, false)
        val tv = screen.replacing?.copy(credentials = keys, pin = screen.brand.orEmpty())
            ?: Tv("ir-" + System.currentTimeMillis(), name.trim().take(60).ifEmpty { screen.brand ?: "Televisor" }, "", screen.brand.orEmpty(), brand = Brand.INFRARED, credentials = keys)
        progress.edit().remove(mark(screen.brand)).apply()
        onSaved(tv)
    }
}
