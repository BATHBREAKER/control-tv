@file:OptIn(ExperimentalTextApi::class)

package com.controltv.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.controltv.app.R

// Sistema de diseño "CR7 Luminoso" (docs/diseno).
val Turquoise = Color(0xFF14B8B0)
val OnTurquoise = Color(0xFF06302F)
val Deep = Color(0xFF0B6E6E)
val Mist = Color(0xFFE6F8F7)
val Foam = Color(0xFFF2FFFD)
val Silver = Color(0xFFC9D6D8)
val Muted = Color(0xFF53615F)
val Hairline = BorderStroke(1.dp, Silver)

private val colors = lightColorScheme(
    primary = Turquoise, onPrimary = OnTurquoise, primaryContainer = Mist, onPrimaryContainer = Deep,
    secondary = Deep, onSecondary = Color.White, secondaryContainer = Mist, onSecondaryContainer = Deep,
    background = Color.White, onBackground = Color(0xFF12302F), surface = Color.White, onSurface = Color(0xFF12302F),
    surfaceVariant = Mist, onSurfaceVariant = Deep, surfaceContainer = Foam, surfaceContainerHigh = Color.White, surfaceContainerHighest = Mist,
    outline = Silver, outlineVariant = Color(0xFFD7E5E3), error = Color(0xFFBA1A1A), errorContainer = Color(0xFFFFEDEA), onErrorContainer = Color(0xFF93000A),
)

private fun family(file: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(file, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)
val Sporty = family(R.font.sofia_sans_extra_condensed, 700, 800)
val Mono = family(R.font.spline_sans_mono, 500, 600)
private val Reading = family(R.font.red_hat_text, 400, 500, 600, 700)

private fun reading(size: Int, line: Int, weight: Int = 400) = TextStyle(fontFamily = Reading, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))
private fun sporty(size: Int, line: Int, weight: Int = 800) = TextStyle(fontFamily = Sporty, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))

private val type = Typography(
    displayLarge = sporty(48, 52), displaySmall = sporty(40, 44), headlineLarge = sporty(36, 40), headlineMedium = sporty(30, 34), headlineSmall = sporty(26, 30),
    titleLarge = reading(20, 26, 700), titleMedium = reading(16, 22, 600), titleSmall = reading(15, 20, 600),
    bodyLarge = reading(16, 24), bodyMedium = reading(14, 20), bodySmall = reading(12, 16),
    labelLarge = reading(15, 20, 600), labelMedium = reading(12, 16, 600), labelSmall = reading(12, 14, 500),
)

@Composable fun ControlTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, typography = type, content = content)
