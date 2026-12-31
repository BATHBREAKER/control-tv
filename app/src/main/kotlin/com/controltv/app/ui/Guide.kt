package com.controltv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.controltv.app.AppModel
import com.controltv.app.PointerState
import com.controltv.core.Key

private enum class Step { SETTINGS, WHICH, ABOUT, SEVEN, DEVELOPER, USB, CONNECT }

/**
 * Guía para activar la depuración del TV, un paso por pantalla. Los nombres son los que usa Android TV en español
 * latino; en "También puede decir" van los de España, los de versiones antiguas y los de inglés.
 */
@Composable fun PointerSetup(pointer: PointerState, model: AppModel, onClose: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.SETTINGS) }
    var classic by rememberSaveable { mutableStateOf(false) }   // Android TV antiguo: "Preferencias del dispositivo"
    var presses by rememberSaveable { mutableIntStateOf(0) }
    var help by rememberSaveable { mutableStateOf(false) }
    val busy = pointer == PointerState.Connecting || pointer == PointerState.AskingOnTv
    val back = { if (step == Step.SETTINGS || pointer == PointerState.Ready) onClose() else step = Step.entries[step.ordinal - 1] }
    BackHandler(onBack = back)

    if (pointer == PointerState.Ready) return Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Header("¡Listo!", "Mouse activado", onClose)
            Text("Desliza un dedo en la pestaña Táctil y verás la flecha en el televisor. No tendrás que repetir estos pasos.", style = MaterialTheme.typography.bodyLarge)
        }
        MainButton("Empezar", onClick = onClose)
        Spacer(Modifier.height(16.dp))
    }

    val scroll = rememberScrollState()
    LaunchedEffect(step) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(top = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Header("Activar el mouse", "Paso ${step.ordinal + 1} de ${Step.entries.size}", back)
            LinearProgressIndicator({ (step.ordinal + 1f) / Step.entries.size }, Modifier.fillMaxWidth(), Turquoise, Mist, drawStopIndicator = {})
            when (step) {
                Step.SETTINGS -> {
                    Say("Abre la configuración", "En el **televisor**, ve al inicio y entra en el **engranaje**. Casi siempre está arriba a la derecha.")
                    TvPicture("Inicio del televisor con el engranaje resaltado arriba a la derecha") { TvHome() }
                    Note("Si se abre un panel pequeño, entra otra vez en el engranaje. En tu celular no tienes que activar nada.")
                }
                Step.WHICH -> {
                    Say("¿Cuál de estas ves en la lista?", "Baja por la lista del televisor hasta encontrar una. **Entra en ella** y toca aquí la misma.")
                    Choice("Sistema", "Google TV y televisores recientes") { classic = false; step = Step.ABOUT }
                    Choice("Preferencias del dispositivo", "Android TV más antiguos") { classic = true; step = Step.ABOUT }
                    AlsoCalled("System", "Device Preferences")
                }
                Step.ABOUT -> {
                    Say("Entra en «Acerca de»", "Búscalo en esa misma lista y pulsa **OK**.")
                    TvPicture("Lista con Acerca de resaltado") { TvMenu(if (classic) "Preferencias del dispositivo" else "Sistema", if (classic) listOf("Acerca de", "Fecha y hora", "Idioma") else listOf("Accesibilidad", "Acerca de", "Fecha y hora"), if (classic) 0 else 1) }
                    AlsoCalled("Información", "About")
                }
                Step.SEVEN -> {
                    val build = if (classic) "Compilación" else "Compilación del SO de Android TV"
                    Say("Pulsa OK 7 veces", "Baja hasta **«$build»**, casi al final. Pulsa **OK 7 veces seguidas**, hasta que diga **«¡Ya eres programador!»**.")
                    TvPicture("Lista con $build resaltado") { TvMenu("Acerca de", listOf("Versión", "Nivel de parche de seguridad", build), 2) }
                    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Has pulsado OK $presses de 7 veces" }, Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        repeat(7) { i ->
                            val on = i < presses
                            Box(Modifier.size(34.dp).background(if (on) Turquoise else Color.White, CircleShape).border(BorderStroke(1.5.dp, if (on) Turquoise else Silver), CircleShape), contentAlignment = Alignment.Center) {
                                Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = if (on) OnTurquoise else Muted)
                            }
                        }
                    }
                    AlsoCalled("Compilación", "Número de compilación", "Android TV OS build")
                    Note("Si pide un PIN, es el que alguien puso en ese televisor.")
                }
                Step.DEVELOPER -> {
                    Say("Entra en «Opciones del programador»", "Pulsa **Atrás una vez**. En esa lista apareció una opción nueva: **«Opciones del programador»**.")
                    TvPicture("Lista con Opciones del programador resaltado") { TvMenu(if (classic) "Preferencias del dispositivo" else "Sistema", listOf("Encendido y energía", "Opciones del programador", "Transmitir"), 1) }
                    AlsoCalled("Opciones para desarrolladores", "Opciones de desarrollador", "Developer options")
                }
                Step.USB -> {
                    Say("Enciende «Depuración por USB»", "Baja hasta encontrarla y pulsa **OK** para encenderla. Si el televisor pregunta, **acepta**.")
                    TvPicture("Lista con Depuración por USB encendida") { TvMenu("Opciones para programadores", listOf("Pantalla activa", "Depuración por USB", "Revocar autorizaciones"), 1, switch = true) }
                    Note("Aunque diga USB, no necesitas ningún cable. No cambies las demás opciones.")
                    AlsoCalled("Depuración USB", "Depuración ADB", "USB debugging")
                }
                Step.CONNECT -> {
                    Say("Conecta y acepta", "Toca **Conectar**. En el televisor saldrá una pregunta: marca **«Permitir siempre»** y elige **Permitir**.")
                    TvPicture("Pregunta del televisor con la casilla Permitir siempre marcada") { TvQuestion() }
                    Note("El televisor habla de una «computadora»: se refiere a tu celular.")
                    if (pointer is PointerState.Failed) ErrorCard(pointer.message)
                }
            }
            TextButton({ help = true }, Modifier.align(Alignment.CenterHorizontally)) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, Modifier.size(20.dp), tint = Deep)
                Text("¿No te sale igual?", Modifier.padding(start = 8.dp), color = Deep)
            }
        }
        if (pointer == PointerState.AskingOnTv) Surface(Modifier.fillMaxWidth().padding(bottom = 10.dp), CircleShape, Foam, Deep, border = BorderStroke(2.dp, Turquoise)) {
            Text("Mira el televisor y acepta", Modifier.padding(14.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        }
        MiniRemote(model) { if (step == Step.SEVEN && presses < 7) presses++ }
        Spacer(Modifier.height(10.dp))
        when (step) {
            Step.WHICH -> {}
            Step.CONNECT -> MainButton(if (busy) "Conectando…" else "Conectar", Icons.Outlined.Mouse, !busy) { model.startPointer() }
            else -> MainButton("Ya está, siguiente", Icons.AutoMirrored.Outlined.ArrowForward) { step = Step.entries[step.ordinal + 1] }
        }
        if (step == Step.SETTINGS) TextButton({ step = Step.CONNECT }, Modifier.align(Alignment.CenterHorizontally)) { Text("Ya tengo la depuración encendida", color = Deep) }
        Spacer(Modifier.height(12.dp))
    }
    if (help) Help { help = false }
}

/** Las teclas justas para recorrer los menús del TV sin salir de la guía. */
@Composable private fun MiniRemote(model: AppModel, onOk: () -> Unit) = Column {
    Text("Mueve el televisor desde aquí", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Muted)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val key = Modifier.weight(1f).height(54.dp)
        PressButton("Atrás", Icons.AutoMirrored.Outlined.Undo, key, label = "Atrás") { model.press(Key.BACK) }
        PressButton("Izquierda", Icons.AutoMirrored.Outlined.KeyboardArrowLeft, key) { model.press(Key.LEFT) }
        PressButton("Arriba", Icons.Outlined.KeyboardArrowUp, key, repeat = true) { model.press(Key.UP) }
        PressButton("Abajo", Icons.Outlined.KeyboardArrowDown, key, repeat = true) { model.press(Key.DOWN) }
        PressButton("Derecha", Icons.AutoMirrored.Outlined.KeyboardArrowRight, key) { model.press(Key.RIGHT) }
        PressButton("OK", null, key, Turquoise, label = "OK", big = true) { onOk(); model.press(Key.OK) }
    }
}

@Composable private fun Say(title: String, text: String) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Text(highlighted(text), style = MaterialTheme.typography.bodyLarge)
}

@Composable private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = Muted)

@Composable private fun AlsoCalled(vararg names: String) =
    Text(highlighted("También puede decir: " + names.joinToString(", ") { "**$it**" } + "."), style = MaterialTheme.typography.bodyMedium, color = Muted)

@Composable private fun Choice(name: String, detail: String, onClick: () -> Unit) =
    Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Mist, border = Hairline) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Deep)
        }
    }

// ---- Dibujos del televisor ----

private val TvDark = Color(0xFF1F2933)

@Composable private fun TvPicture(description: String, content: @Composable BoxScope.() -> Unit) =
    Box(
        Modifier.fillMaxWidth().heightIn(min = 186.dp).background(TvDark, RoundedCornerShape(14.dp)).border(BorderStroke(5.dp, OnTurquoise), RoundedCornerShape(14.dp))
            .clearAndSetSemantics { contentDescription = "Dibujo: $description" }.padding(16.dp),
        content = content,
    )

@Composable private fun BoxScope.TvHome() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Inicio", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium)
        Box(Modifier.size(46.dp).background(Color.White, CircleShape).border(BorderStroke(4.dp, Turquoise), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Settings, null, tint = OnTurquoise) }
    }
    Row(Modifier.padding(top = 70.dp), Arrangement.spacedBy(10.dp)) {
        repeat(3) { Box(Modifier.weight(1f).height(74.dp).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))) }
    }
}

@Composable private fun TvMenu(title: String, rows: List<String>, chosen: Int, switch: Boolean = false) = Column {
    Text(title, Modifier.padding(start = 12.dp, bottom = 8.dp), color = Color.White, maxLines = 1, style = MaterialTheme.typography.titleMedium)
    rows.forEachIndexed { i, row ->
        val on = i == chosen
        Row(
            Modifier.fillMaxWidth().heightIn(min = 38.dp).background(if (on) Color.White else Color.Transparent, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(row, Modifier.weight(1f), maxLines = 1, color = if (on) OnTurquoise else Color.White.copy(alpha = 0.6f), style = if (on) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
            if (on && switch) Box(Modifier.size(40.dp, 22.dp).background(Turquoise, CircleShape).padding(3.dp), contentAlignment = Alignment.CenterEnd) { Box(Modifier.size(16.dp).background(Color.White, CircleShape)) }
        }
    }
}

@Composable private fun TvQuestion() = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text("¿Permitir depuración por USB?", color = Color.White, style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.CheckBox, null, tint = Turquoise)
        Text("Permitir siempre desde esta computadora", Modifier.padding(start = 8.dp), color = Color.White, style = MaterialTheme.typography.bodyMedium)
    }
    Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
        Text("Permitir", Modifier.background(Color.White, RoundedCornerShape(8.dp)).padding(vertical = 10.dp, horizontal = 22.dp), color = OnTurquoise, style = MaterialTheme.typography.labelLarge)
        Text("Cancelar", Modifier.padding(vertical = 10.dp, horizontal = 12.dp), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelLarge)
    }
}

private val answers = listOf(
    "No encuentro «Compilación»" to "Está dentro de «Acerca de», casi al final. Si no la ves, busca «Número de compilación» o entra antes en «Información de software» o «Versión».",
    "Pulsé 7 veces y no pasó nada" to "Pulsa más rápido, sin mover la flecha a otra opción. Si dice que ya eres programador, sigue al próximo paso.",
    "No veo «Opciones del programador»" to "En algunos televisores aparece en la primera pantalla de Configuración. Si tampoco está ahí, repite los 7 toques.",
    "El televisor no me preguntó nada" to "Apaga «Depuración por USB», enciéndela otra vez y toca Conectar. Si sigue igual, reinicia el televisor.",
    "Solo veo «Depuración inalámbrica»" to "Por ahora el mouse no funciona con esa opción. Los botones, el volumen y el modo Deslizar sí. También puedes escribir en la mayoría de los campos.",
    "¿Es seguro?" to "Úsalo solo en el Wi-Fi de tu casa y acepta únicamente permisos que pediste tú. Si dejas de usar el mouse, apaga «Depuración por USB» en ese mismo lugar.",
    "Mi televisor es Samsung, LG o Roku" to "Esta guía es solo para Android TV y Google TV. LG, Samsung y VIDAA (Hisense y algunos Riviera) no la necesitan: elígelos en la lista de televisores. Roku no funciona con esta app.",
)

@Composable private fun Help(onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("¿No te sale igual?") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            answers.forEach { (question, answer) ->
                Column {
                    Text(question, style = MaterialTheme.typography.titleSmall, color = Deep)
                    Text(answer, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    },
    confirmButton = { TextButton(onClose) { Text("Entendido") } },
)

/** Convierte **esto** en negrita turquesa. */
internal fun highlighted(text: String) = buildAnnotatedString {
    text.split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(Deep, fontWeight = FontWeight.SemiBold)) { append(part) } else append(part)
    }
}
