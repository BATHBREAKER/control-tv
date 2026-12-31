package com.controltv.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.controltv.app.AppModel
import com.controltv.app.IrStep
import com.controltv.app.Screen
import com.controltv.app.Tv
import com.controltv.core.Brand
import java.text.Normalizer

/** Las que más se buscan, primero. */
private val common = listOf("Samsung", "LG", "Sony", "Riviera", "Indurama", "Hisense", "TCL", "RCA", "Hyundai", "Blaupunkt", "Panasonic", "Philips", "Sharp")

private fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).filter(Char::isLetterOrDigit)

@Composable fun IrBrandsScreen(screen: Screen.IrBrands, saved: List<Tv>, model: AppModel) {
    var help by rememberSaveable { mutableStateOf(false) }
    if (help) return Manual(null, Brand.INFRARED, onClose = { help = false })
    BackHandler { model.showTvs() }
    var query by rememberSaveable { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> if (file != null) model.ir.open(file) }
    val names = screen.names
    val shown = remember(names, query) {
        val wanted = plain(query)
        if (names == null) emptyList() else if (wanted.isEmpty()) common.filter { it in names } + names.filter { it !in common }
        else names.filter { wanted in plain(it) }.sortedBy { !plain(it).startsWith(wanted) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(Modifier.padding(top = 24.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Header("Marca del televisor", "Infrarrojo") { model.showTvs() }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(24.dp), leadingIcon = { Icon(Icons.Outlined.Search, null) }, placeholder = { Text("Busca la marca", color = Muted) })
            HowTo { help = true }
            AskTheTv(saved, model)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (names == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(color = Turquoise) } }
            else if (shown.isEmpty()) item { Text("No está esa marca. Toca «No encuentro mi marca» para probar las señales más comunes.", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge) }
            items(shown, key = { it }) { name ->
                Surface({ model.ir.start(name) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = androidx.compose.ui.graphics.Color.White, border = Hairline) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Deep)
                    }
                }
            }
        }
        SoftButton("No encuentro mi marca", Icons.Outlined.Search, enabled = names != null) { model.ir.start(null) }
        TextButton({ pick.launch(arrayOf("*/*")) }, Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Outlined.FileOpen, null, Modifier.size(20.dp), tint = Deep)
            Text("Abrir un archivo .ir", Modifier.padding(start = 8.dp), color = Deep)
        }
        Spacer(Modifier.height(8.dp))
    }
}

private class Question(val action: String, val ask: String)

private val questions = mapOf(
    "VOLUME_UP" to Question("Subir volumen", "¿Subió el volumen?"),
    "MUTE" to Question("Silenciar", "¿Se quedó sin sonido?"),
    "MENU" to Question("Menú", "¿Se abrió un menú?"),
    "DOWN" to Question("Flecha abajo", "¿La selección se movió hacia abajo?"),
    "OK" to Question("OK (aceptar)", "¿Aceptó la opción elegida?"),
    "POWER" to Question("Apagar", "¿Se apagó el televisor?"),
)

/** Los Android TV ya conectados pueden decir por Wi-Fi qué señal entendieron: no hay que adivinar. */
@Composable private fun AskTheTv(saved: List<Tv>, model: AppModel) = saved.filter { it.brand == Brand.ANDROID }.take(3).forEach { tv ->
    SoftButton("Búsqueda automática con ${tv.name}", Icons.Outlined.AutoAwesome) { model.hunt.open(tv) }
}

/** Lleva al manual del infrarrojo sin perder lo que se estaba haciendo. */
@Composable private fun HowTo(onClick: () -> Unit) = TextButton(onClick, Modifier.fillMaxWidth()) {
    Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, Modifier.size(20.dp), tint = Deep)
    Text("¿Cómo se hace?", Modifier.padding(start = 8.dp), color = Deep)
}

@Composable fun IrTestScreen(screen: Screen.IrTest, saved: List<Tv>, model: AppModel) {
    var help by rememberSaveable { mutableStateOf(false) }
    if (help) return Manual(null, Brand.INFRARED, onClose = { help = false })
    val leave = { screen.replacing?.let(model::open) ?: model.ir.chooseBrand() }
    BackHandler(onBack = leave)
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Header(if (screen.step == IrStep.DONE) "¡Listo!" else screen.brand ?: "Señales comunes", "Infrarrojo", leave)
        when (screen.step) {
            IrStep.LOADING -> CircularProgressIndicator(Modifier.padding(24.dp).align(Alignment.CenterHorizontally), Turquoise)
            IrStep.TESTING -> Testing(screen, model)
            IrStep.NOTHING -> {
                Text("El televisor no obedeció ninguna señal.", style = MaterialTheme.typography.titleMedium)
                Tip("Revisa que esté encendido, acércate a uno o dos metros y apunta con el borde de arriba del celular a la parte de abajo del televisor. Quita la funda si tapa ese borde.")
                AskTheTv(saved, model)
                if (screen.untried > 0) MainButton("Probar las ${screen.untried} que faltan", Icons.Outlined.Search) { model.ir.more() }
                SoftButton("Probar otra vez", Icons.Outlined.Autorenew) { model.ir.start(screen.brand, screen.replacing) }
                if (screen.brand != null && screen.startsWith == null) SoftButton("Probar señales de otras marcas", Icons.Outlined.Search) { model.ir.start(null, screen.replacing) }
                SoftButton("Elegir otra marca", Icons.Outlined.SettingsRemote, outlined = true) { model.ir.chooseBrand() }
            }
            IrStep.DONE -> {
                var name by rememberSaveable { mutableStateOf(screen.replacing?.name ?: screen.brand ?: "Televisor") }
                Text("Este control tiene ${screen.buttons} botones para tu televisor.", style = MaterialTheme.typography.bodyLarge)
                if (screen.replacing == null) OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(24.dp), label = { Text("Nombre, por ejemplo «Sala»") })
                Tip("Si algún botón no hace nada, ve a Ayuda y toca «Arreglar un botón».")
                MainButton("Guardar", Icons.Outlined.Check) { model.ir.save(name) }
            }
        }
        if (screen.step == IrStep.NOTHING || screen.step == IrStep.TESTING && !screen.auto) HowTo { help = true }
    }
}

@Composable private fun Tip(text: String) = SoftCard { Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }

@Composable private fun Testing(screen: Screen.IrTest, model: AppModel) {
    val question = questions[screen.button] ?: return
    if (!screen.matched) {
        screen.startsWith?.let { near ->
            val order = if (screen.brand == "Riviera") "Se prueba primero el que funcionó en un Riviera real, después los de ${near.joinToString(" y ")} y al final los más comunes."
                else if (near.isEmpty()) "Se prueban los más comunes de todas las marcas."
                else "Se prueban primero los de ${near.joinToString(" y ")}, y después los más comunes."
            Tip("No hay códigos publicados de ${screen.brand}. $order Puede que ninguno sirva.")
        }
        Text("Enciende el televisor, ponle algo de sonido y apúntale con el borde de arriba del celular, a uno o dos metros.", style = MaterialTheme.typography.bodyLarge)
    }
    if (screen.button == "DOWN") Text("Deja abierto un menú en el televisor para ver si se mueve.", style = MaterialTheme.typography.bodyLarge)
    if (screen.button == "OK") Text("En un menú del televisor, elige una opción que se abra al aceptar.", style = MaterialTheme.typography.bodyLarge)
    Text("${question.action}: señal ${screen.index + 1} de ${screen.total}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = Deep)
    if (screen.auto) {
        LinearProgressIndicator({ (screen.index + 1f) / screen.total }, Modifier.fillMaxWidth(), Turquoise, Mist)
        Text("Probando una señal tras otra. Avísame apenas responda.", style = MaterialTheme.typography.bodyLarge)
        MainButton("¡Respondió!", Icons.Outlined.Stop) { model.ir.stop() }
        return
    }
    if (!screen.sent) {
        MainButton("Enviar «${question.action}»", Icons.AutoMirrored.Outlined.Send) { model.ir.send() }
        if (screen.resume > 0) SoftButton("Seguir desde la señal ${screen.resume + 1}", Icons.Outlined.History) { model.ir.resume() }
        if (!screen.matched && screen.total > 5) SoftButton("Probar todas sin tocar nada", Icons.Outlined.Autorenew) { model.ir.tryAlone() }
        if (screen.untried > 0) SoftButton("Ya probé estas: ir a las otras ${screen.untried}", Icons.Outlined.Search, outlined = true) { model.ir.more() }
    } else {
        Text(question.ask, style = MaterialTheme.typography.headlineSmall)
        MainButton("Sí", Icons.Outlined.Check) { model.ir.yes() }
        SoftButton(if (screen.index + 1 < screen.total) "No, probar otra" else "No", Icons.Outlined.Close) { model.ir.no() }
        SoftButton("Repetir esta señal", Icons.Outlined.Autorenew, outlined = true) { model.ir.send() }
        if (screen.index > 0) SoftButton("Volver a la anterior", Icons.AutoMirrored.Outlined.Undo, outlined = true) { model.ir.previous() }
        if (!screen.matched && screen.total - screen.index > 5) TextButton({ model.ir.tryAlone() }, Modifier.fillMaxWidth()) { Text("Seguir probando sin tocar nada", color = Deep) }
    }
    if (screen.matched) TextButton({ model.ir.skip() }) { Text("No puedo comprobarlo ahora", color = Deep) }
}

