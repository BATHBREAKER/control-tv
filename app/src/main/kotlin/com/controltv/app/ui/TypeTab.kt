package com.controltv.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.controltv.app.*
import com.controltv.core.Brand
import com.controltv.core.Feature
import com.controltv.core.Key

@Composable fun TypeTab(ui: UiState, brand: Brand, model: AppModel, onSetup: () -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var autoSend by rememberSaveable { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var before by remember { mutableStateOf("") }
    val sendAlone by rememberUpdatedState(autoSend)
    fun send() = model.type(text) { text = "" }

    val dictation = remember {
        Dictation(context, object : Dictation.Listener {
            override fun onListening(active: Boolean) { listening = active }
            override fun onText(text_: String, final: Boolean) {
                text = if (before.isBlank()) text_ else before.trimEnd() + " " + text_
                if (final && sendAlone) send()
            }
            override fun onProblem(message: String) = model.notify(message)
        })
    }
    DisposableEffect(Unit) { onDispose { dictation.stop() } }
    fun listen() { before = text; dictation.start() }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else model.notify("Para dictar, permite el micrófono en los ajustes de la app.")
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("En el televisor, selecciona primero dónde quieres escribir.", style = MaterialTheme.typography.labelMedium, color = Deep)
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 5, readOnly = listening, shape = RoundedCornerShape(24.dp),
                placeholder = { Text("Escribe o dicta", color = Muted) }, textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
            )
            SoftCard {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledIconButton(
                        {
                            when {
                                listening -> dictation.finish()
                                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> listen()
                                else -> askMic.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        Modifier.size(64.dp),
                    ) { Icon(if (listening) Icons.Outlined.Stop else Icons.Outlined.Mic, if (listening) "Terminar dictado" else "Dictar", Modifier.size(28.dp)) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (listening) SoundWaves()
                        Text(if (listening) "Te escucho…" else "Toca para dictar", style = MaterialTheme.typography.titleMedium, color = Deep)
                    }
                }
            }
            SoftCard(color = Color.White, border = Hairline) {
                Row(Modifier.toggleable(autoSend, role = Role.Switch) { autoSend = it }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Enviar el dictado sin revisar", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(autoSend, null)
                }
            }
            if (brand == Brand.ANDROID && ui.pointer != PointerState.Ready) TextButton(onSetup) { Text("¿No escribe en YouTube? Activa el mouse", color = Deep) }
        }
        Spacer(Modifier.height(10.dp))
        MainButton("Escribir en el TV", Icons.AutoMirrored.Outlined.Send, text.isNotEmpty() && !listening) { send() }
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val size = Modifier.weight(1f).height(56.dp)
            if (Feature.DELETE in brand.features) PressButton("Borrar en el televisor", Icons.AutoMirrored.Outlined.Backspace, size, shape = CircleShape, label = "Borrar", repeat = true) { model.press(Key.DELETE) }
            PressButton("Aceptar en el televisor", Icons.Outlined.Check, size, Color.White, CircleShape, Hairline, label = "Aceptar") { model.press(Key.ENTER) }
        }
    }
}

@Composable private fun SoundWaves() {
    val time by rememberInfiniteTransition(label = "voz").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "voz")
    Canvas(Modifier.size(46.dp, 26.dp)) {
        repeat(6) { i ->
            val height = size.height * (0.35f + 0.6f * abs(sin((time + i * 0.17f) * PI.toFloat())))
            val x = size.width * (i + 0.5f) / 6
            drawLine(if (i % 2 == 0) Turquoise else Deep, Offset(x, (size.height - height) / 2), Offset(x, (size.height + height) / 2), 4.dp.toPx(), StrokeCap.Round)
        }
    }
}
