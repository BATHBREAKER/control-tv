package com.controltv.app

import com.controltv.core.IrRemote
import com.controltv.core.IrSignal
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Corregir un solo botón de un televisor por infrarrojo, sin tocar los que ya funcionan. */
class IrFix(
    private val scope: CoroutineScope, private val state: MutableStateFlow<UiState>, private val infrared: Infrared,
    private val sendOrder: CoroutineDispatcher, private val onSaved: (Tv) -> Unit,
) {
    private var options: List<IrSignal> = emptyList()
    private val screen get() = state.value.screen as? Screen.IrFix
    private fun change(edit: (Screen.IrFix) -> Screen.IrFix) = state.update { s -> (s.screen as? Screen.IrFix)?.let { s.copy(screen = edit(it)) } ?: s }
    private fun remote(tv: Tv) = IrRemote.load(tv.credentials?.secret.orEmpty())

    fun start(tv: Tv) = state.update { it.copy(screen = Screen.IrFix(tv)) }

    fun choose(button: String) {
        val tv = screen?.tv ?: return
        change { Screen.IrFix(tv, button) }
        scope.launch {
            val found = withContext(Dispatchers.Default) { runCatching { infrared.book.alternatives(remote(tv), button) }.getOrDefault(emptyList()) }
            if (screen?.button != button) return@launch
            options = found
            change { it.copy(total = found.size) }
        }
    }

    fun send() {
        val signal = options.getOrNull(screen?.index ?: return) ?: return
        scope.launch(sendOrder) { runCatching { infrared.send(signal.wave()) }.onFailure { state.update { it.copy(notice = "El celular no pudo enviar la señal.") } } }
        change { it.copy(sent = true) }
    }

    /** Pasa a la siguiente sin enviarla: antes puede hacer falta abrir otra vez un menú en el televisor. */
    fun no() = change { it.copy(index = it.index + 1, sent = false) }
    fun previous() = change { it.copy(index = maxOf(0, it.index - 1), sent = false) }
    fun chooseAnother() = change { Screen.IrFix(it.tv) }

    fun yes() {
        val now = screen ?: return
        val signal = options.getOrNull(now.index) ?: return
        val keys = now.tv.credentials?.copy(secret = remote(now.tv).with(now.button ?: return, signal).save()) ?: return
        onSaved(now.tv.copy(credentials = keys))
        state.update { it.copy(notice = "Botón arreglado.") }
    }
}
