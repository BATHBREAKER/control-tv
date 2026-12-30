package com.controltv.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

// Dibujos del diseño de Stitch, con sus coordenadas originales.
internal val sevenFill = path("M56 54H164L104 176H72L126 78H56V54Z")
internal val sevenLine = path("M60 58H158L100 174")
internal val torso = path("M66 60C66 56 75 54 90 54C105 54 114 56 114 60L108 106H72L66 60Z")
internal val backNumber = path("M84 68H97L89 89")
private val bigSeven = path("M24 22H96L56 102")

internal fun line(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

internal inline fun DrawScope.fit(width: Float, height: Float, crossinline draw: DrawScope.() -> Unit) {
    val factor = minOf(size.width / width, size.height / height)
    translate((size.width - width * factor) / 2, (size.height - height * factor) / 2) { scale(factor, Offset.Zero) { draw() } }
}

@Composable fun FaintSeven(modifier: Modifier) = Canvas(modifier) { fit(120f, 120f) { drawPath(bigSeven, Mist, style = line(6f)) } }

/** Líneas de cancha, blancas, para la zona táctil. */
@Composable fun Pitch(modifier: Modifier) = Canvas(modifier) {
    val pen = Stroke(2.5.dp.toPx())
    val edge = 16.dp.toPx()
    val w = size.width - 2 * edge
    val h = size.height - 2 * edge
    val area = androidx.compose.ui.geometry.Size(w * 0.41f, h * 0.14f)
    drawRoundRect(Color.White, Offset(edge, edge), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(edge), pen)
    drawLine(Color.White, Offset(edge, size.height / 2), Offset(edge + w, size.height / 2), pen.width)
    drawCircle(Color.White, w * 0.165f, center, style = pen)
    drawRect(Color.White, Offset(center.x - area.width / 2, edge), area, style = pen)
    drawRect(Color.White, Offset(center.x - area.width / 2, edge + h - area.height), area, style = pen)
}

@Composable fun BackButton(description: String, onClick: () -> Unit) =
    Surface(onClick, Modifier.size(56.dp), shape = CircleShape, color = Mist, contentColor = Deep) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, description) }
    }

@Composable fun Header(title: String, over: String? = null, onBack: (() -> Unit)? = null) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (onBack != null) BackButton("Volver", onBack)
        Column {
            if (over != null) Text(over, style = MaterialTheme.typography.labelMedium, color = Deep)
            Text(title.uppercase(), style = MaterialTheme.typography.headlineMedium)
        }
    }

@Composable fun MainButton(text: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) =
    Button(
        onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled,
        colors = ButtonDefaults.buttonColors(disabledContainerColor = Mist, disabledContentColor = Muted),
    ) { ButtonContent(text, icon) }

@Composable fun SoftButton(text: String, icon: ImageVector? = null, outlined: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) =
    Button(
        onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled, border = if (outlined) Hairline else null,
        colors = ButtonDefaults.buttonColors(if (outlined) Color.White else Mist, Deep, Foam, Muted),
    ) { ButtonContent(text, icon) }

@Composable private fun ButtonContent(text: String, icon: ImageVector?) {
    if (icon != null) { Icon(icon, null, Modifier.size(22.dp)); Spacer(Modifier.width(10.dp)) }
    Text(text, style = MaterialTheme.typography.labelLarge)
}

@Composable fun ErrorCard(text: String) =
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.ErrorOutline, null)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }

@Composable fun SoftCard(modifier: Modifier = Modifier, color: Color = Mist, border: BorderStroke = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), content: @Composable () -> Unit) =
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(24.dp), color, border = border, content = content)
