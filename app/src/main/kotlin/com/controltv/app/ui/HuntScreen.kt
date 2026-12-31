package com.controltv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.controltv.app.*
import com.controltv.core.IrHunt

/** El televisor dice qué señal entendió: solo hay que apuntarle. */
@Composable fun HuntScreen(screen: Screen.IrHunt, model: AppModel) {
    val hunt = model.hunt
    val busy = screen.step in setOf(HuntStep.CONNECTING, HuntStep.ASKING, HuntStep.SEARCHING, HuntStep.LEARNING)
    val leave = { if (busy) hunt.pause() else screen.replacing?.let(model::open) ?: model.ir.chooseBrand() }
    BackHandler(onBack = leave)
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Header(if (screen.replacing != null) "Botones que faltan" else if (screen.step == HuntStep.FOUND) "¡Lo encontré!" else "Búsqueda automática", "Infrarrojo · ${screen.tv.name}", leave)
        screen.error?.let { SoftCard { Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error); Text(it, style = MaterialTheme.typography.bodyMedium) } } }
        when (screen.step) {
            HuntStep.READY -> {
                Text("El celular envía señales y el televisor avisa por Wi-Fi cuál entendió. No tienes que mirar ni tocar nada.", style = MaterialTheme.typography.titleMedium)
                Note("Pon el celular apuntando al televisor, a **uno o dos metros**, y déjalo quieto. Puede subir o bajar el volumen, o moverse algo en la pantalla: es normal. Encontrarlo toma hasta **10 minutos** y aprender todos los botones, unos **4 más**.")
                Note("Al aprender los botones, la tele puede abrir menús o apagarse y volver a encenderse: déjala, la app sigue sola. Hay un riesgo pequeño de que una señal sea una **tecla de fábrica**, que podría cambiar ajustes; si la app detecta una, se detiene.")
                if (screen.resume > 0) MainButton("Seguir donde iba", Icons.Outlined.History) { hunt.search(from = screen.resume) }
                if (screen.resume > 0) SoftButton("Empezar de nuevo", Icons.Outlined.Search) { hunt.search() } else MainButton("Empezar", Icons.Outlined.Search) { hunt.search() }
                if (screen.resumeLong > 0) SoftButton("Seguir la búsqueda larga", Icons.Outlined.History, outlined = true) { hunt.search(long = true, from = screen.resumeLong) }
            }
            HuntStep.CONNECTING -> Busy("Conectando con el televisor…")
            HuntStep.ASKING -> {
                Busy("El televisor pide permiso")
                Note("En la pantalla de la tele, elige **Permitir**.")
            }
            HuntStep.SEARCHING -> {
                Busy("Buscando… señal ${screen.index + 1} de ${screen.total}")
                LinearProgressIndicator({ (screen.index + 1f) / screen.total.coerceAtLeast(1) }, Modifier.fillMaxWidth(), Turquoise, Mist)
                Note("Deja el celular quieto, apuntando a la tele y con esta pantalla abierta.")
                SoftButton("Pausar", Icons.Outlined.Pause, outlined = true) { hunt.pause() }
            }
            HuntStep.LEARNING -> {
                Busy("Aprendiendo los botones: ${screen.buttons.size}")
                if (screen.index > 0) LinearProgressIndicator({ (screen.index / 256f).coerceAtMost(1f) }, Modifier.fillMaxWidth(), Turquoise, Mist)
                Note("La tele puede abrir menús, cambiar de pantalla o apagarse y encenderse. Sigue apuntando.")
                SoftButton("Parar aquí", Icons.Outlined.Stop, outlined = true) { hunt.pause() }
            }
            HuntStep.NOTHING -> {
                Text("El televisor no reconoció ninguna.", style = MaterialTheme.typography.titleMedium)
                Note("Antes de seguir, comprueba que el celular envía: mira su borde de arriba con la **cámara de otro celular** mientras busca. Debe verse una luz. Repite más cerca y sin sol directo.")
                MainButton("Repetir", Icons.Outlined.Autorenew) { hunt.search() }
                if (!screen.long) {
                    SoftButton("Búsqueda larga", Icons.Outlined.Search, outlined = true) { hunt.search(long = true) }
                    Note("La larga prueba 65.000 códigos más. Toma unas **4 horas**, con el celular cargando. Puedes pausarla y seguir después.")
                }
            }
            HuntStep.FOUND -> {
                val missing = IrHunt.ENOUGH - screen.buttons
                Text(if (missing.isEmpty()) "Tengo todos los botones principales." else "Tengo ${screen.buttons.size} ${if (screen.buttons.size == 1) "botón" else "botones"}. ${if (missing.size == 1) "Falta" else "Faltan"}: ${missing.joinToString { names[it] ?: it }}.", style = MaterialTheme.typography.titleMedium)
                Note("Código: **${screen.code}**. Anótalo: sirve para los demás televisores iguales.")
                if (missing.isNotEmpty()) {
                    MainButton(if (screen.left > 0) "Seguir buscando los que faltan" else "Buscar los botones que faltan", Icons.Outlined.Search) { hunt.complete() }
                    Note("Prueba el resto de órdenes de este control, unos **4 minutos**. La tele puede abrir menús, o apagarse y volver a encenderse: déjala, la app sigue sola. Hay un riesgo pequeño de que alguna sea una **tecla de fábrica**, que podría cambiar ajustes; si la app detecta una, se detiene.")
                    SoftButton("Guardar así", Icons.Outlined.Check, outlined = true) { hunt.save() }
                } else MainButton("Guardar", Icons.Outlined.Check) { hunt.save() }
            }
        }
    }
}

private val names = mapOf(
    "POWER" to "encendido", "VOLUME_UP" to "subir volumen", "VOLUME_DOWN" to "bajar volumen", "MUTE" to "silencio", "UP" to "arriba", "DOWN" to "abajo",
    "LEFT" to "izquierda", "RIGHT" to "derecha", "OK" to "OK", "BACK" to "Atrás", "HOME" to "Inicio", "MENU" to "Menú",
)

@Composable private fun Note(text: String) = SoftCard { Text(highlighted(text), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }

@Composable private fun Busy(text: String) = Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    CircularProgressIndicator(Modifier.size(24.dp), Turquoise, 3.dp)
    Text(text, style = MaterialTheme.typography.titleMedium, color = Deep)
}
