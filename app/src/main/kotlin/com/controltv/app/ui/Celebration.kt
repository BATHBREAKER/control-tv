package com.controltv.app.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import com.controltv.app.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Duración total. El sonido (tools/celebracion.py) usa los mismos tiempos. */
const val CELEBRATION_MS = 3600
private const val JUMP = 1.10f
private const val LAND = 1.80f

/** Ángulos en grados desde la vertical hacia abajo; positivo es hacia la derecha. */
private class Pose(val arms: List<Float>, val legs: List<Float>, val lean: Float = 0f)

/** La postura final es la del dibujo de Stitch: brazos abiertos hacia abajo y piernas firmes. */
private val celebrating = Pose(listOf(-38f, -32f, 38f, 32f), listOf(-13f, -13f, 13f, 13f))
private val flying = Pose(listOf(-150f, -165f, 150f, 165f), listOf(-28f, 18f, 28f, -18f))

private fun running(time: Float): Pose {
    val phase = time * 2 * PI.toFloat() / 0.36f
    fun leg(p: Float): List<Float> { val thigh = 46 * sin(p); return listOf(thigh, thigh - 18 - 62 * max(0f, cos(p))) }
    fun arm(p: Float): List<Float> { val upper = 48 * sin(p); return listOf(upper, upper + 78) }
    val half = PI.toFloat()
    return Pose(arm(phase + half) + arm(phase), leg(phase) + leg(phase + half), 10f)
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun mix(a: Pose, b: Pose, t: Float) =
    Pose(a.arms.zip(b.arms) { x, y -> mix(x, y, t) }, a.legs.zip(b.legs) { x, y -> mix(x, y, t) }, mix(a.lean, b.lean, t))
private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** El jugador entra corriendo, salta girando y cae celebrando, con sonido si el celular no está en silencio. */
@Composable fun Celebration(modifier: Modifier) {
    val context = LocalContext.current
    val clock = remember { Animatable(0f) }
    val sound = remember { cheer(context) }
    DisposableEffect(Unit) { onDispose { sound?.release() } }
    LaunchedEffect(Unit) {
        sound?.start()
        clock.animateTo(CELEBRATION_MS / 1000f, tween(CELEBRATION_MS, easing = LinearEasing))
    }
    Canvas(modifier) {
        fit(220f, 220f) {
            val time = clock.value
            medallion()
            val after = time - LAND
            if (after in 0f..0.7f) drawCircle(Turquoise.copy(alpha = 0.5f * (1 - after / 0.7f)), 98f + 70 * after, Offset(110f, 110f), style = Stroke(4f))
            player(time)
        }
    }
}

private fun cheer(context: Context): MediaPlayer? {
    val audio = context.getSystemService(AudioManager::class.java)
    if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return null
    val use = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    return runCatching { MediaPlayer.create(context, R.raw.celebracion, use, audio.generateAudioSessionId()) }.getOrNull()
}

private fun DrawScope.player(time: Float) {
    val air = ((time - JUMP) / (LAND - JUMP)).coerceIn(0f, 1f)
    val pose = when {
        time < JUMP -> running(time)
        time < LAND -> if (air < 0.6f) mix(running(JUMP), flying, ease(air / 0.35f)) else mix(flying, celebrating, ease((air - 0.6f) / 0.4f))
        else -> celebrating
    }
    val x = -210 * (1 - (time / JUMP).coerceIn(0f, 1f))
    val bounce = if (time < JUMP) -5 * abs(sin(time * 2 * PI.toFloat() / 0.36f)) else 0f
    val height = -62 * 4 * air * (1 - air)
    val spin = if (air > 0f && air < 1f) cos(2 * PI.toFloat() * ease(air)) else 1f
    val turn = if (abs(spin) < 0.45f) 0.45f else spin   // de perfil sigue teniendo volumen
    val after = time - LAND
    val squash = if (after in 0f..0.3f) 1 - 0.12f * sin(PI.toFloat() * after / 0.3f) else 1f
    withTransform({
        translate(20 + x, 20 + bounce + height)
        scale(turn, squash, Offset(90f, 164f))
        rotate(pose.lean, Offset(90f, 106f))
    }) {
        // De lado al correr, el cuerpo se ve más angosto.
        val side = if (time < JUMP) 0.45f else mix(0.45f, 1f, ease(air / 0.4f))
        limb(Offset(90 - 9 * side, 106f), pose.legs[0], pose.legs[1], 26f, 15f)
        limb(Offset(90 + 9 * side, 106f), pose.legs[2], pose.legs[3], 26f, 15f)
        limb(Offset(90 - 19 * side, 62f), pose.arms[0], pose.arms[1], 27f, 13f)
        withTransform({ scale(mix(0.62f, 1f, (side - 0.45f) / 0.55f), 1f, Offset(90f, 80f)) }) {
            drawPath(torso, Deep)
            if (time >= JUMP && spin > 0.6f) drawPath(backNumber, Mist, style = line(3f))
        }
        limb(Offset(90 + 19 * side, 62f), pose.arms[2], pose.arms[3], 27f, 13f)
        withTransform({ scale(1 / abs(turn), 1f, Offset(90f, 40f)) }) { drawCircle(Deep, 13f, Offset(90f, 40f)) }
    }
}

private fun DrawScope.limb(from: Offset, upper: Float, lower: Float, length: Float, width: Float) {
    fun step(at: Offset, degrees: Float) = (degrees * PI.toFloat() / 180).let { at + Offset(sin(it), cos(it)) * length }
    val joint = step(from, upper)
    drawLine(Deep, from, joint, width, StrokeCap.Round)
    drawLine(Deep, joint, step(joint, lower), width, StrokeCap.Round)
}

internal fun DrawScope.medallion() {
    drawCircle(Color.White.copy(alpha = 0.72f), 98f, Offset(110f, 110f))
    drawCircle(Turquoise.copy(alpha = 0.35f), 98f, Offset(110f, 110f), style = Stroke(2f))
    drawPath(sevenFill, Turquoise.copy(alpha = 0.22f))
    drawPath(sevenLine, Turquoise.copy(alpha = 0.45f), style = line(3f))
}
