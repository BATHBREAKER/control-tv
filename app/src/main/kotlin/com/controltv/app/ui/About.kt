package com.controltv.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Lo mismo que dice la política publicada (docs/play/privacidad.html): si cambia una, cambia la otra. */
private val privacy = listOf(
    "Control TV no tiene cuentas, anuncios ni estadísticas, y quien la hizo no recibe ningún dato tuyo.",
    "Tu celular habla directamente con el televisor, dentro de tu Wi-Fi. La lista de tus televisores y las claves para conectarse se guardan solo en este celular. Se borran con «Olvidar» o al desinstalar la app.",
    "Por Bluetooth, la app solo busca televisores cercanos cuando tocas «Agregar por Bluetooth». En Android 11 y anteriores el sistema exige para eso el permiso de ubicación; la app no lee ni guarda dónde estás.",
    "El micrófono se usa solo mientras dictas o le hablas al televisor. Cuando le hablas al televisor, tu voz va directo a él y la procesa la app que te está escuchando (por ejemplo, YouTube) o su asistente (por lo general, el de Google), según su propia política. Al dictar, el servicio de voz de tu celular (por lo general, el de Google) convierte lo que dices en texto y puede procesarlo en internet según su propia política. La app no guarda el audio.",
)

@Composable fun About(onClose: () -> Unit) {
    val context = LocalContext.current
    val apache = remember { runCatching { context.assets.open("apache-2.0.txt").bufferedReader().use { it.readText() } }.getOrDefault("") }
    val mit = remember { runCatching { context.assets.open("mit-irdb.txt").bufferedReader().use { it.readText() } }.getOrDefault("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Privacidad y licencias") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                privacy.forEach { Text(it) }
                Text("Licencias", style = MaterialTheme.typography.titleMedium, color = Deep)
                Text("El mouse usa scrcpy-server 5.2, © Genymobile y Romain Vimont, con licencia Apache 2.0 (abajo). Las letras son Sofia Sans, Red Hat Text y Spline Sans Mono, con licencia SIL Open Font 1.1 (openfontlicense.org). La conexión con televisores LG adapta parte de aiowebostv, con licencia Apache 2.0 (abajo). Los códigos infrarrojos vienen de Flipper-IRDB (dominio público, CC0) y de IRDB, © Flipper Zero, con licencia MIT (abajo).")
                Text("App independiente, sin relación con Google ni con las marcas de televisores. Android TV y Google TV son marcas de Google LLC; las demás son de sus dueños.")
                Text(mit, style = MaterialTheme.typography.bodySmall, color = Muted)
                Text(apache, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        },
        confirmButton = { TextButton(onClose) { Text("Cerrar") } },
    )
}
