package com.controltv.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.controltv.app.*
import com.controltv.core.Brand
import com.controltv.core.Feature
import com.controltv.core.Key
import kotlin.math.abs

@Composable fun TouchTab(ui: UiState, brand: Brand, model: AppModel, onSetup: () -> Unit) {
    val needsSetup = brand == Brand.ANDROID && ui.pointer != PointerState.Ready
    val ready = if (brand == Brand.ANDROID) !needsSetup else Feature.MOUSE in brand.features
    var wantsMouse by rememberSaveable { mutableStateOf(true) }
    val mouse = ready && wantsMouse
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (ready || needsSetup) Row(Modifier.fillMaxWidth().background(Mist, CircleShape).border(Hairline, CircleShape).padding(4.dp)) {
            Mode("Mouse", Icons.Outlined.Mouse, mouse) { wantsMouse = true; if (!ready) onSetup() }
            Mode("Deslizar", Icons.Outlined.Swipe, !mouse) { wantsMouse = false }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Mist).border(Hairline, RoundedCornerShape(24.dp))) {
            Pitch(Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().then(if (mouse) Modifier.mousePad(model) else Modifier.swipePad(model)), contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.9f)) {
                    Text(
                        if (mouse) "Mueve un dedo: puntero. Toca: clic.\nDos dedos: desplazar.\nMantén y mueve: arrastrar." else "Desliza: moverse. Toca: OK.",
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (needsSetup) Surface(onSetup, Modifier.align(Alignment.TopCenter).padding(12.dp), shape = RoundedCornerShape(16.dp), color = Color.White, contentColor = Deep, border = Hairline) {
                Text(
                    if (ui.pointer == PointerState.Connecting) "Conectando el mouse…"
                    else if ((ui.pointer as? PointerState.Failed)?.unanswered == true) "Falta aceptar el mouse en el televisor. Toca aquí para pedirlo otra vez."
                    else "¿Quieres mover una flecha en la pantalla? Toca aquí para activar el mouse.",
                    Modifier.padding(14.dp), style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        NavKeys(model)
        VolumeKeys(ui, model)
        Spacer(Modifier.height(2.dp))
    }
}

@Composable private fun RowScope.Mode(label: String, icon: ImageVector, active: Boolean, onClick: () -> Unit) = Row(
    Modifier.weight(1f).height(52.dp).clip(CircleShape).background(if (active) Turquoise else Color.Transparent).selectable(active, role = Role.Tab, onClick = onClick),
    Arrangement.Center, Alignment.CenterVertically,
) {
    val color = if (active) OnTurquoise else Deep
    Icon(icon, null, Modifier.size(20.dp), tint = color)
    Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, color = color)
}

/** Los dedos rápidos llegan más lejos; los lentos dan precisión. */
private fun gain(distance: Float) = (1.2f + distance / 11f).coerceAtMost(4.5f)

@Composable private fun Modifier.mousePad(model: AppModel): Modifier {
    val haptic = LocalHapticFeedback.current
    // La clave distinta obliga a cambiar de gestos: con la misma, el panel seguía en el modo anterior.
    return pointerInput("mouse") {
        val unit = density
        val slop = 8 * unit
        awaitEachGesture {
            val first = awaitFirstDown()
            var travel = 0f
            var fingers = 1
            var dragging = false
            var restX = 0f; var restY = 0f; var restScroll = 0f
            try {
                while (true) {
                    val untilHold = first.uptimeMillis + HOLD_MS - currentEvent.changes.first().uptimeMillis
                    val event = if (!dragging && fingers == 1 && travel < slop) {
                        try {
                            withTimeout(untilHold.coerceAtLeast(1)) { awaitPointerEvent() }
                        } catch (_: PointerEventTimeoutCancellationException) {
                            dragging = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            model.holdClick(true)
                            continue
                        }
                    } else awaitPointerEvent()
                    val down = event.changes.filter { it.pressed }
                    event.changes.forEach { it.consume() }
                    if (down.isEmpty()) {
                        val quick = event.changes.first().uptimeMillis - first.uptimeMillis < HOLD_MS
                        if (!dragging && fingers == 1 && travel < slop && quick) model.click()
                        break
                    }
                    fingers = maxOf(fingers, down.size)
                    val move = down.fold(Offset.Zero) { sum, change -> sum + (change.position - change.previousPosition) } / down.size.toFloat() / unit
                    travel += move.getDistance() * unit
                    if (fingers >= 2) {
                        if (down.size < 2) continue   // se está levantando el segundo dedo
                        restScroll += move.y / SCROLL_DP
                        val steps = restScroll.toInt()
                        if (steps != 0) { model.scroll(steps); restScroll -= steps }
                    } else {
                        val g = gain(move.getDistance())
                        restX += move.x * g; restY += move.y * g
                        val x = restX.toInt(); val y = restY.toInt()
                        if ((x != 0 || y != 0) && (dragging || travel >= slop)) { model.movePointer(x, y); restX -= x; restY -= y }
                    }
                }
            } finally {
                if (dragging) model.holdClick(false)
            }
        }
    }
}

@Composable private fun Modifier.swipePad(model: AppModel): Modifier {
    val haptic = LocalHapticFeedback.current
    return pointerInput("deslizar") {
        val step = 56 * density
        awaitEachGesture {
            awaitFirstDown()
            var total = Offset.Zero
            var travel = 0f
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.first()
                val move = change.positionChange()
                total += move
                travel += move.getDistance()
                change.consume()
                if (!change.pressed) {
                    if (travel < 10 * density) model.press(Key.OK)
                    break
                }
                if (maxOf(abs(total.x), abs(total.y)) >= step) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    model.press(if (abs(total.x) > abs(total.y)) { if (total.x > 0) Key.RIGHT else Key.LEFT } else { if (total.y > 0) Key.DOWN else Key.UP })
                    total = Offset.Zero
                }
            }
        }
    }
}

private const val HOLD_MS = 450L
private const val SCROLL_DP = 22f
