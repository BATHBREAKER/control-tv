package com.controltv.app

import com.controltv.core.Brand
import com.controltv.core.Credentials
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Agregar un televisor por Bluetooth: el celular se empareja con él como si fuera su control. */
class BtFlow(private val scope: CoroutineScope, private val state: MutableStateFlow<UiState>, private val bluetooth: Bluetooth, private val onSaved: (Tv) -> Unit) {
    private var job: Job? = null

    private fun change(edit: (Screen.Bluetooth) -> Screen.Bluetooth) = state.update { s -> (s.screen as? Screen.Bluetooth)?.let { s.copy(screen = edit(it)) } ?: s }

    /** Revisa lo que falta y, si no falta nada, busca. También se llama después de dar el permiso o encender el Bluetooth. */
    fun start(error: String? = null) {
        stop()
        val step = if (!bluetooth.allowed()) BtStep.PERMISSION else if (!bluetooth.on) BtStep.TURN_ON else BtStep.SEARCHING
        state.update { it.copy(searching = false, screen = Screen.Bluetooth(step, error = error, location = bluetooth.needsLocation)) }
        if (step != BtStep.SEARCHING) return
        job = scope.launch {
            try {
                bluetooth.register()   // antes de buscar: si el celular no lo permite, mejor saberlo ya
                bluetooth.search().collect { found ->
                    change { it.copy(found = (it.found.filter { old -> old.address != found.address } + found).sortedByDescending(BtDevice::likely)) }
                }
                change { it.copy(step = BtStep.CHOOSING) }
            } catch (e: Exception) {
                ensureActive()
                failed(e)
            }
        }
    }

    fun choose(device: BtDevice) {
        stop()
        change { it.copy(step = BtStep.PAIRING, name = device.name, error = null) }
        job = scope.launch {
            try {
                bluetooth.connect(device.address, pairing = true)
                save(device)
            } catch (e: Exception) {
                ensureActive()
                failed(e)
            }
        }
    }

    /** El camino contrario: el televisor busca y encuentra a este celular. */
    fun waitForTv() {
        stop()
        change { it.copy(step = BtStep.WAITING, error = null) }
        job = scope.launch {
            try {
                save(bluetooth.incoming())
            } catch (e: Exception) {
                ensureActive()
                failed(e)
            }
        }
    }

    private fun failed(error: Exception) = when (error) {
        is NoHid -> change { it.copy(step = BtStep.UNSUPPORTED, error = null) }
        is NotBonded -> change { it.copy(step = BtStep.CHOOSING, error = "No se completó el emparejamiento. Mira si el televisor muestra un aviso y acéptalo. Después toca otra vez su nombre.") }
        else -> change { it.copy(step = BtStep.CHOOSING, error = if (!bluetooth.on) "El Bluetooth del celular está apagado. Enciéndelo y busca de nuevo." else "El televisor no se conectó. Acércate, toca otra vez su nombre o prueba con «Que la tele busque mi celular».") }
    }

    private fun save(device: BtDevice) =
        onSaved(Tv("bt-" + device.address, device.name.take(60), device.address, "", brand = Brand.BLUETOOTH, credentials = Credentials(null, null, false, listOf(device.address))))

    fun stop() { job?.cancel(); job = null }
}
