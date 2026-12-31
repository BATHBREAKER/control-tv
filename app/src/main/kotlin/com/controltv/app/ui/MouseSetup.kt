package com.controltv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.controltv.app.AppModel
import com.controltv.app.PointerState

/**
 * Activar el mouse con los pasos justos. Primero intenta conectar: si la depuración ya está encendida no hace falta la guía.
 * Cuando el televisor pregunta, las flechas para aceptar están en esta misma pantalla.
 */
@Composable fun MouseSetup(pointer: PointerState, model: AppModel, onClose: () -> Unit) {
    var checked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!checked && (pointer == PointerState.Off || pointer is PointerState.Failed && !pointer.unanswered)) model.startPointer() }
    LaunchedEffect(pointer) { if (pointer is PointerState.Failed || pointer == PointerState.AskingOnTv) checked = true }
    when {
        pointer == PointerState.AskingOnTv || pointer is PointerState.Failed && pointer.unanswered -> Permission(pointer, model, onClose)
        checked || pointer == PointerState.Ready -> PointerSetup(pointer, model, onClose)
        else -> {
            BackHandler(onBack = onClose)
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Header("Activar el mouse", "Un momento", onClose)
                Text("Revisando si tu televisor ya está listo…", style = MaterialTheme.typography.bodyLarge)
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), Turquoise)
            }
        }
    }
}

@Composable private fun Permission(pointer: PointerState, model: AppModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val asking = pointer == PointerState.AskingOnTv
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Header(if (asking) "Acepta en el televisor" else "Falta tu permiso", "Activar el mouse", onClose)
            if (asking) {
                Text(highlighted("Mira la tele y usa estas flechas. Marca **«Permitir siempre»**, baja a **Permitir** y toca **OK**."), style = MaterialTheme.typography.bodyLarge)
                TvPicture("Pregunta del televisor con la casilla Permitir siempre marcada") { TvQuestion() }
            } else Text("El televisor no recibió respuesta a tiempo, o se eligió «Cancelar». Pídelo otra vez y acéptalo con las flechas.", style = MaterialTheme.typography.bodyLarge)
        }
        if (asking) ArrowPad(model, Modifier.padding(bottom = 20.dp))
        else MainButton("Pedir permiso otra vez", Icons.Outlined.Autorenew) { model.startPointer() }
        Spacer(Modifier.height(12.dp))
    }
}
