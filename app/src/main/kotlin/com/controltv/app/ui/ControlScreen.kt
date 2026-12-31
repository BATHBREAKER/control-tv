package com.controltv.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Input
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.controltv.app.*
import com.controltv.app.R
import com.controltv.core.Brand
import com.controltv.core.Feature
import com.controltv.core.IrRemote
import com.controltv.core.HidTv
import com.controltv.core.IrHunt
import com.controltv.core.Key
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Tab(val label: String, val icon: ImageVector) {
    REMOTE("Control", Icons.Outlined.SettingsRemote), TOUCH("Táctil", Icons.Outlined.TouchApp), TYPE("Teclado", Icons.Outlined.Keyboard),
    HELP("Ayuda", Icons.AutoMirrored.Outlined.HelpOutline)
}

/** Los botones que tiene el control por infrarrojo; null si los tiene todos. */
val LocalButtons = compositionLocalOf<Set<String>?> { null }
private val arrows = listOf(Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT)

/** El Android TV que puede decir por Wi-Fi qué señales entiende: el mismo del control [remote] o, si no se sabe cuál es, el primero. */
fun UiState.earFor(remote: Tv): Tv? = saved.filter { it.brand == Brand.ANDROID }.let { all -> all.find { remote.name.startsWith(it.name) } ?: all.firstOrNull() }

@Composable fun ControlScreen(ui: UiState, screen: Screen.Control, model: AppModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.REMOTE) }
    var setup by rememberSaveable { mutableStateOf(false) }
    // El permiso solo se puede aceptar con flechas, y la pestaña Táctil no tiene.
    LaunchedEffect(ui.pointer, tab) { if (tab == Tab.TOUCH && ui.pointer == PointerState.AskingOnTv) setup = true }
    if (setup) return MouseSetup(ui.pointer, model) { setup = false; if (tab == Tab.TOUCH && ui.pointer == PointerState.AskingOnTv) tab = Tab.REMOTE }
    val infrared = screen.tv.brand == Brand.INFRARED
    val buttons = remember(screen.tv) { if (infrared) IrRemote.load(screen.tv.credentials?.secret.orEmpty()).available else if (screen.tv.brand == Brand.BLUETOOTH) HidTv.available else null }
    val tabs = Tab.entries.filter { !infrared || (it != Tab.TYPE && (it != Tab.TOUCH || arrows.all { a -> a.name in buttons.orEmpty() })) }
    // El mismo televisor por Wi-Fi puede decir qué señal es cada botón que falta.
    val ear = ui.earFor(screen.tv)?.takeIf { infrared && !buttons.orEmpty().containsAll(IrHunt.ENOUGH) }
    if (tab !in tabs) tab = Tab.REMOTE
    BackHandler { if (tab != Tab.REMOTE) tab = Tab.REMOTE else model.showTvs() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton("Cambiar de televisor") { model.showTvs() }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(screen.tv.name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val ready = screen.link == Link.READY
                    Box(Modifier.size(8.dp).background(if (ready) Turquoise else MaterialTheme.colorScheme.error, CircleShape))
                    Text(
                        when (screen.link) {
                            Link.READY -> if (infrared) "Infrarrojo: apunta al televisor" else if (ui.pointer == PointerState.AskingOnTv) "La tele pide permiso para el mouse" else if (screen.tv.brand == Brand.BLUETOOTH) "Conectado por Bluetooth" else "Conectado"
                            Link.CONNECTING -> "Conectando…"
                            Link.RETRYING -> "Sin respuesta. Reintentando…"
                        },
                        Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = if (ready) Deep else MaterialTheme.colorScheme.error,
                    )
                }
            }
            CompositionLocalProvider(LocalButtons provides buttons) { PressButton("Encender o apagar", Icons.Outlined.PowerSettingsNew, Modifier.size(56.dp), shape = CircleShape, border = Hairline, key = "POWER") { model.press(Key.POWER) } }
        }
        CompositionLocalProvider(LocalButtons provides buttons) { Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                Tab.REMOTE -> RemotePad(ui, screen.tv.brand, model)
                Tab.TOUCH -> TouchTab(ui, screen.tv.brand, model) { setup = true }
                Tab.TYPE -> TypeTab(ui, screen.tv.brand, model) { setup = true }
                Tab.HELP -> Manual(if (screen.tv.brand == Brand.ANDROID) ({ setup = true }) else null, screen.tv.brand, onRetry = if (infrared) ({ model.ir.start(screen.tv.pin.ifEmpty { null }, screen.tv) }) else null, onFix = if (infrared) ({ model.irFix.start(screen.tv) }) else null, onShare = if (infrared) ({ model.shareRemote(screen.tv) }) else null, onComplete = ear?.let { { model.hunt.extend(screen.tv, it) } })
            }
        } }
        HorizontalDivider(color = Silver)
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEach {
                val active = tab == it
                val color = if (active) OnTurquoise else Muted
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (active) Turquoise else Color.White)
                        .clickable(role = Role.Tab) { tab = it }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(it.icon, null, Modifier.size(24.dp), tint = color)
                    Text(it.label, style = MaterialTheme.typography.labelMedium, color = color)
                }
            }
        }
    }
}

/** El círculo de flechas con OK. */
@Composable fun ArrowPad(model: AppModel, modifier: Modifier = Modifier) {
    Box(modifier.size(264.dp).shadow(18.dp, CircleShape, ambientColor = Deep, spotColor = Deep).background(Color.White, CircleShape).border(Hairline, CircleShape)) {
        Box(Modifier.size(156.dp).align(Alignment.Center).border(BorderStroke(1.5.dp, Mist), CircleShape))
        HorizontalDivider(Modifier.align(Alignment.Center).padding(horizontal = 18.dp), 1.5.dp, Mist)
        val arrow = Modifier.size(82.dp)
        PressButton("Arriba", Icons.Outlined.KeyboardArrowUp, arrow.align(Alignment.TopCenter), Color.Transparent, repeat = true, key = "UP") { model.press(Key.UP) }
        PressButton("Abajo", Icons.Outlined.KeyboardArrowDown, arrow.align(Alignment.BottomCenter), Color.Transparent, repeat = true, key = "DOWN") { model.press(Key.DOWN) }
        PressButton("Izquierda", Icons.AutoMirrored.Outlined.KeyboardArrowLeft, arrow.align(Alignment.CenterStart), Color.Transparent, repeat = true, key = "LEFT") { model.press(Key.LEFT) }
        PressButton("Derecha", Icons.AutoMirrored.Outlined.KeyboardArrowRight, arrow.align(Alignment.CenterEnd), Color.Transparent, repeat = true, key = "RIGHT") { model.press(Key.RIGHT) }
        PressButton("OK", null, Modifier.size(88.dp).align(Alignment.Center), Turquoise, CircleShape, label = "OK", big = true, key = "OK") { model.press(Key.OK) }
    }
}

@Composable private fun RemotePad(ui: UiState, brand: Brand, model: AppModel) {
    var numbers by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        ArrowPad(model, Modifier.padding(bottom = 8.dp))
        if (Feature.VOICE in brand.features) TalkButton(ui.talking, ui.tvListening, model)
        NavKeys(model)
        VolumeKeys(ui, model)
        KeyRow("REWIND", "PLAY_PAUSE", "FORWARD") {
            PressButton("Retroceder", Icons.Outlined.FastRewind, it, Color.White, border = Hairline, key = "REWIND") { model.press(Key.REWIND) }
            PressButton("Reproducir o pausar", ImageVector.vectorResource(R.drawable.ic_play_pause), it, Turquoise, key = "PLAY_PAUSE") { model.press(Key.PLAY_PAUSE) }
            PressButton("Adelantar", Icons.Outlined.FastForward, it, Color.White, border = Hairline, key = "FORWARD") { model.press(Key.FORWARD) }
        }
        if (anyOf(*TvApp.entries.map { it.stream.name }.toTypedArray())) Label("Abrir en el televisor")
        TvApp.entries.chunked(2).forEach { pair ->
            KeyRow(*pair.map { it.stream.name }.toTypedArray()) { size -> pair.forEach { app -> PressButton("Abrir ${app.label}", null, size, Color.White, border = Hairline, label = app.label, key = app.stream.name) { model.open(app) } } }
        }
        if (anyOf("CHANNEL_UP", "CHANNEL_DOWN", "1", "GUIDE", "INPUT")) Label("Canales de televisión")
        KeyRow("CHANNEL_DOWN", "1", "CHANNEL_UP") {
            PressButton("Canal anterior", Icons.Outlined.KeyboardArrowDown, it, label = "Canal −", key = "CHANNEL_DOWN") { model.press(Key.CHANNEL_DOWN) }
            PressButton("Escribir el número del canal", Icons.Outlined.Dialpad, it, Color.White, border = Hairline, label = "123", key = "1") { numbers = true }
            PressButton("Canal siguiente", Icons.Outlined.KeyboardArrowUp, it, label = "Canal +", key = "CHANNEL_UP") { model.press(Key.CHANNEL_UP) }
        }
        KeyRow("GUIDE", "INPUT") {
            PressButton("Guía de canales", Icons.AutoMirrored.Outlined.ViewList, it, label = "Guía", key = "GUIDE") { model.press(Key.GUIDE) }
            PressButton("Cambiar la entrada, como HDMI o antena", Icons.AutoMirrored.Outlined.Input, it, label = "Entrada", key = "INPUT") { model.press(Key.INPUT) }
        }
    }
    if (numbers) Numbers(model) { numbers = false }
}

@Composable private fun Label(text: String) = Text(text, Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, color = Deep)

@Composable private fun Numbers(model: AppModel, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("Número del canal") },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..9).chunked(3).forEach { row -> KeyRow { size -> row.forEach { n -> PressButton("$n", null, size, label = "$n", big = true, key = "$n") { model.digit(n) } } } }
            KeyRow {
                Spacer(it)
                PressButton("0", null, it, label = "0", big = true, key = "0") { model.digit(0) }
                PressButton("OK", null, it, Turquoise, label = "OK", big = true) { model.press(Key.OK) }
            }
        }
    },
    confirmButton = { TextButton(onClose) { Text("Cerrar") } },
)

/** Como el micrófono del control original: se mantiene para hablar. Un toque corto también sirve y lo deja escuchando. */
@Composable private fun TalkButton(talking: Boolean, tvListening: Boolean, model: AppModel) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val active by rememberUpdatedState(talking)
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        model.notify(if (granted) "Listo. Ahora mantén presionado el micrófono y di qué quieres ver." else "Para hablarle al televisor, permite el micrófono en los ajustes de la app.")
    }
    fun begin(): Boolean {
        val allowed = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (allowed) model.startTalking() else askMic.launch(Manifest.permission.RECORD_AUDIO)
        return allowed
    }
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(CircleShape).background(if (talking) Turquoise else Foam).border(if (tvListening) BorderStroke(3.dp, Turquoise) else Hairline, CircleShape)
            .semantics(mergeDescendants = true) { contentDescription = if (talking) "Terminar de hablar" else "Hablarle al televisor"; role = Role.Button; onClick { if (active) model.stopTalking() else begin(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Un instante de espera distingue hablar de arrastrar la página.
                    val quick = try {
                        withTimeout(150) { waitForUpOrCancellation() } ?: return@awaitEachGesture
                    } catch (_: PointerEventTimeoutCancellationException) { null }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (active) { model.stopTalking(); return@awaitEachGesture }
                    if (!begin() || quick != null) return@awaitEachGesture
                    // Al hablar el dedo se mueve un poco: solo cuenta cuando se levanta.
                    var last = down.uptimeMillis
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                            last = event.changes.first().uptimeMillis
                            if (event.changes.none { it.pressed }) break
                        }
                    } finally {
                        if (last - down.uptimeMillis > 500) model.stopTalking()
                    }
                }
            },
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Mic, null, tint = if (talking) OnTurquoise else Deep)
        Text(if (talking) "Te escucho… habla ahora" else if (tvListening) "El televisor te espera: mantén y habla" else "Mantén presionado y habla", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, color = if (talking) OnTurquoise else Deep)
    }
}

/** Una fila que desaparece si el control no tiene ninguno de sus botones. */
@Composable private fun KeyRow(vararg names: String, keys: @Composable (Modifier) -> Unit) =
    if (names.isNotEmpty() && !anyOf(*names)) Unit else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { keys(Modifier.weight(1f).height(56.dp)) }

@Composable private fun anyOf(vararg names: String) = LocalButtons.current.let { all -> all == null || names.any { it in all } }

@Composable fun NavKeys(model: AppModel) = KeyRow("BACK", "HOME", "MENU") {
    PressButton("Atrás", Icons.AutoMirrored.Outlined.Undo, it, label = "Atrás", key = "BACK") { model.press(Key.BACK) }
    PressButton("Inicio", Icons.Outlined.Home, it, label = "Inicio", key = "HOME") { model.press(Key.HOME) }
    PressButton("Menú", Icons.Outlined.Menu, it, label = "Menú", key = "MENU") { model.press(Key.MENU) }
}

@Composable fun VolumeKeys(ui: UiState, model: AppModel) = KeyRow("VOLUME_UP", "VOLUME_DOWN", "MUTE") {
    PressButton("Bajar volumen", Icons.AutoMirrored.Outlined.VolumeDown, it, Color.White, border = Hairline, repeat = true, key = "VOLUME_DOWN") { model.press(Key.VOLUME_DOWN) }
    PressButton(
        if (ui.muted) "Activar sonido" else "Silenciar", null, it, if (ui.muted) Turquoise else Foam, border = Hairline,
        label = if (ui.muted) "Silencio" else ui.volume?.let { v -> "Vol $v" } ?: "Vol", detail = if (ui.muted) "Toca para oír" else "Toca para silenciar", key = "MUTE",
    ) { model.press(Key.MUTE) }
    PressButton("Subir volumen", Icons.AutoMirrored.Outlined.VolumeUp, it, Color.White, border = Hairline, repeat = true, key = "VOLUME_UP") { model.press(Key.VOLUME_UP) }
}

/** Botón que actúa al soltarlo (así, arrastrar la página no lo pulsa), vibra y, con [repeat], se repite mientras se mantiene. */
@Composable fun PressButton(
    description: String, icon: ImageVector?, modifier: Modifier = Modifier, color: Color = Mist, shape: Shape = RoundedCornerShape(16.dp),
    border: BorderStroke? = null, label: String? = null, detail: String? = null, big: Boolean = false, repeat: Boolean = false, key: String? = null, onPress: () -> Unit,
) {
    // El hueco se conserva para que los demás botones no cambien de lugar.
    if (key != null && LocalButtons.current?.contains(key) == false) return Spacer(modifier)
    val haptic = LocalHapticFeedback.current
    val action by rememberUpdatedState(onPress)
    var pressed by remember { mutableStateOf(false) }
    val content = if (color == Turquoise) OnTurquoise else Deep
    Column(
        modifier.scale(if (pressed) 0.95f else 1f).clip(shape).background(color).background(if (pressed) Turquoise.copy(alpha = 0.25f) else Color.Transparent)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = description; role = Role.Button; onClick { action(); true } }
            .pointerInput(repeat) {
                coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        pressed = true
                        var repeated = false
                        val repeating = if (repeat) launch { delay(420); repeated = true; while (true) { action(); delay(130) } } else null
                        try {
                            if (waitForUpOrCancellation() != null && !repeated) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                action()
                            }
                        } finally { repeating?.cancel(); pressed = false }
                    }
                }
            },
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(if (label == null) 28.dp else 22.dp), tint = content)
        if (label != null) Text(
            label, color = content, maxLines = 1,
            style = if (big) MaterialTheme.typography.headlineMedium else if (detail != null) MaterialTheme.typography.titleSmall.copy(fontFamily = Mono) else MaterialTheme.typography.labelMedium,
        )
        if (detail != null) Text(detail, color = if (color == Turquoise) OnTurquoise else Muted, maxLines = 1, style = MaterialTheme.typography.bodySmall)
    }
}
