package com.controltv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.controltv.app.AppModel
import com.controltv.app.Screen
import com.controltv.core.Doctor

/** Por qué no aparece el televisor: qué funciona, qué no y qué hacer. */
@Composable fun DoctorScreen(screen: Screen.Doctor, model: AppModel) {
    BackHandler { model.showTvs() }
    var ip by rememberSaveable { mutableStateOf(screen.target.orEmpty()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Header("¿Por qué no aparece?", screen.target?.let { "Revisando $it" } ?: "Diagnóstico de tu red") { model.showTvs() }
        Text("La app revisa tu Wi-Fi y busca la causa. Solo mira: no cambia nada en el televisor ni en el router.", style = MaterialTheme.typography.bodyLarge)
        val net = screen.net
        SoftCard {
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Step(if (net == null) null else net.ip != null, net?.ip?.let { if (net.hotspot) "El celular comparte su Wi-Fi ($it)" else "El celular está en el Wi-Fi ($it)" } ?: if (net == null) "Mirando el Wi-Fi del celular" else "El celular no está en una red Wi-Fi", screen.running)
                if (net?.ip != null) {
                    if (net.vpn) Step(false, "Hay una VPN encendida", false)
                    if (net.router != null) Step(net.routerAnswers, when (net.routerAnswers) { true -> "El router (el aparato que da el Wi-Fi) responde"; false -> "El router no responde"; null -> "Preguntando al router" }, screen.running)
                    Step(if (screen.running) null else screen.hosts.any(Doctor.Host::alive), if (screen.running) "Buscando equipos: ${screen.answering} hasta ahora" else "Otros equipos que responden: ${screen.hosts.size}", screen.running)
                }
            }
        }
        if (screen.running) Text("Toma menos de un minuto.", style = MaterialTheme.typography.bodyMedium, color = Muted)
        screen.end?.let { end ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (end.good) Icons.Outlined.CheckCircle else Icons.Outlined.Lightbulb, null, Modifier.padding(end = 10.dp), tint = Deep)
                Text(end.title, style = MaterialTheme.typography.headlineSmall)
            }
            SoftCard { Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) { end.steps.forEachIndexed { i, step -> Text(if (end.steps.size == 1) step else "${i + 1}. $step", style = MaterialTheme.typography.bodyLarge) } } }
            end.use?.let { tv -> MainButton("Usar ${tv.name}", Icons.Outlined.Tv) { model.choose(tv) } }
        }
        if (!screen.running) {
            if (screen.net?.ip != null) {
                Text("Revisar un televisor por su IP", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = Deep)
                Text("La IP es la dirección del televisor en tu Wi-Fi: cuatro números separados por puntos. En LG: Ajustes → Red → tu conexión. En Samsung: Ajustes → General → Red → Estado de red → Configuración de IP.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(ip, { ip = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("192.168.1.50") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                SoftButton("Revisar esa IP", Icons.Outlined.TravelExplore, enabled = ip.isNotBlank()) { model.diagnose(ip.replace(',', '.')) }
            }
            if (screen.path.isNotEmpty()) Text("Camino hasta esa IP: " + screen.path.joinToString(" → "), style = MaterialTheme.typography.bodyMedium, color = Muted)
            if (screen.hosts.isNotEmpty()) {
                Text("Equipos en tu red", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = Deep)
                screen.hosts.forEach { host ->
                    Column {
                        Text(host.label, style = MaterialTheme.typography.titleMedium)
                        Text(host.ip + if (host.kind == Doctor.Kind.READY) " · compatible" else "", style = MaterialTheme.typography.bodyMedium, color = Muted)
                    }
                }
            }
            MainButton("Revisar de nuevo", Icons.Outlined.Refresh) { model.diagnose(screen.target) }
            Text("No siempre se puede: hay televisores que no aceptan celulares por Wi-Fi, y ajustes del router que la app no puede cambiar.", style = MaterialTheme.typography.bodyMedium, color = Muted)
            if (screen.report != null) {
                SoftButton("Compartir informe", Icons.Outlined.Share, outlined = true) { model.doctor.share() }
                Text("Lleva las direcciones internas y los modelos de los equipos de tu red. No lleva claves ni el nombre de tu Wi-Fi.", style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
        }
    }
}

/** [ok] null: todavía no se sabe. */
@Composable private fun Step(ok: Boolean?, text: String, running: Boolean) = Row(verticalAlignment = Alignment.CenterVertically) {
    when {
        ok == null && running -> CircularProgressIndicator(Modifier.size(22.dp), Turquoise, 3.dp)
        ok == true -> Icon(Icons.Outlined.CheckCircle, "Bien", Modifier.size(22.dp), tint = Deep)
        else -> Icon(Icons.Outlined.ErrorOutline, "Problema", Modifier.size(22.dp), tint = MaterialTheme.colorScheme.error)
    }
    Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall)
}
