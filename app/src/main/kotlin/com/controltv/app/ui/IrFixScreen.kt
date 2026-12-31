package com.controltv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.controltv.app.AppModel
import com.controltv.app.Screen
import com.controltv.app.UiState
import com.controltv.core.IrHunt
import com.controltv.core.IrRemote
import com.controltv.core.Key

private val fixable = listOf(
    "OK" to "OK (aceptar)", "BACK" to "Atrás", "MENU" to "Menú", "HOME" to "Inicio", "INPUT" to "Entrada (HDMI)", "UP" to "Arriba", "DOWN" to "Abajo",
    "LEFT" to "Izquierda", "RIGHT" to "Derecha", "VOLUME_UP" to "Subir volumen", "VOLUME_DOWN" to "Bajar volumen", "MUTE" to "Silenciar", "POWER" to "Encender y apagar",
    "CHANNEL_UP" to "Canal siguiente", "CHANNEL_DOWN" to "Canal anterior", "GUIDE" to "Guía", "PLAY_PAUSE" to "Reproducir y pausar", "REWIND" to "Retroceder", "FORWARD" to "Adelantar",
)
/** Lo que solo se nota con algo abierto en la pantalla del televisor. */
private val needsMenu = setOf("OK", "BACK", "UP", "DOWN", "LEFT", "RIGHT")

@Composable fun IrFixScreen(ui: UiState, screen: Screen.IrFix, model: AppModel) {
    val back = { if (screen.button == null) model.open(screen.tv) else model.irFix.chooseAnother() }
    BackHandler(onBack = back)
    val label = fixable.firstOrNull { it.first == screen.button }?.second
    key(screen.button) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Header(label ?: "¿Qué botón no funciona?", screen.tv.name, back)
            val total = screen.total
            // El televisor, por Wi-Fi, puede decir cuál es sin ir una por una.
            ui.earFor(screen.tv)?.takeIf { screen.button in IrHunt.ENOUGH }?.let { ear ->
                SoftButton("Buscarlo solo con ${ear.name}", Icons.Outlined.AutoMode) { model.hunt.extend(screen.tv, ear, screen.button) }
                Text("La tele avisa por Wi-Fi cuál es. O prueba tú, una por una:", style = MaterialTheme.typography.bodyMedium)
            }
            when {
                screen.button == null -> fixable.forEach { (button, name) ->
                    Surface({ model.irFix.choose(button) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = androidx.compose.ui.graphics.Color.White, border = Hairline) {
                        Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Deep)
                        }
                    }
                }
                total == null -> CircularProgressIndicator(Modifier.padding(24.dp).align(Alignment.CenterHorizontally), Turquoise)
                screen.index >= total -> {
                    Text(if (total == 0) "No hay otras señales conocidas para este botón." else "Ninguna de las $total señales sirvió.", style = MaterialTheme.typography.titleMedium)
                    Text("El botón se queda como estaba. Los demás no cambiaron.", style = MaterialTheme.typography.bodyLarge)
                    if (total > 0) MainButton("Volver a la última", Icons.AutoMirrored.Outlined.Undo) { model.irFix.previous() }
                    SoftButton("Arreglar otro botón", Icons.Outlined.Build, outlined = true) { model.irFix.chooseAnother() }
                }
                else -> {
                    if (screen.button in needsMenu) {
                        Text("Abre un menú en el televisor y elige una opción. Si una señal lo cierra, ábrelo otra vez desde aquí.", style = MaterialTheme.typography.bodyLarge)
                        Arrows(screen, model)
                    }
                    Text("Señal ${screen.index + 1} de $total", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = Deep)
                    if (!screen.sent) MainButton("Enviar «$label»", Icons.AutoMirrored.Outlined.Send) { model.irFix.send() }
                    else {
                        Text("¿Hizo lo que debía?", style = MaterialTheme.typography.headlineSmall)
                        MainButton("Sí, guardar", Icons.Outlined.Check) { model.irFix.yes() }
                        SoftButton("No", Icons.Outlined.Close) { model.irFix.no() }
                        SoftButton("Repetir esta señal", Icons.Outlined.Autorenew, outlined = true) { model.irFix.send() }
                    }
                    if (screen.index > 0) TextButton({ model.irFix.previous() }, Modifier.align(Alignment.CenterHorizontally)) { Text("Volver a la anterior", color = Deep) }
                }
            }
        }
    }
}

/** Los botones que ya funcionan, para llegar a un menú sin salir de la prueba. */
@Composable private fun Arrows(screen: Screen.IrFix, model: AppModel) {
    val buttons = remember(screen.tv) { IrRemote.load(screen.tv.credentials?.secret.orEmpty()).available }
    CompositionLocalProvider(LocalButtons provides buttons) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val each = Modifier.weight(1f).height(54.dp)
            PressButton("Menú", Icons.Outlined.Menu, each, key = "MENU") { model.press(Key.MENU) }
            PressButton("Izquierda", Icons.AutoMirrored.Outlined.KeyboardArrowLeft, each, key = "LEFT") { model.press(Key.LEFT) }
            PressButton("Arriba", Icons.Outlined.KeyboardArrowUp, each, key = "UP") { model.press(Key.UP) }
            PressButton("Abajo", Icons.Outlined.KeyboardArrowDown, each, key = "DOWN") { model.press(Key.DOWN) }
            PressButton("Derecha", Icons.AutoMirrored.Outlined.KeyboardArrowRight, each, key = "RIGHT") { model.press(Key.RIGHT) }
        }
    }
}
