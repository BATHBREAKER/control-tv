package com.controltv.app.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.controltv.app.*
import com.controltv.core.Brand

/** Agregar un televisor por Bluetooth, con lo que haga falta en cada momento. */
@Composable fun BtScreen(screen: Screen.Bluetooth, model: AppModel) {
    var help by rememberSaveable { mutableStateOf(false) }
    if (help) return Manual(null, Brand.BLUETOOTH, onClose = { help = false })
    val leave = { if (screen.step == BtStep.PAIRING || screen.step == BtStep.WAITING) model.bt.start() else model.showTvs() }
    BackHandler(onBack = leave)
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    val context = LocalContext.current
    // Android deja de mostrar la pregunta si se negó dos veces: entonces solo queda ir a los ajustes.
    var denied by rememberSaveable { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers -> denied = answers.values.any { !it }; model.bt.start() }
    val turnOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.bt.start() }
    val beVisible = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        // Devuelve los segundos que será visible, no RESULT_OK.
        if (answer.resultCode != Activity.RESULT_CANCELED) model.bt.waitForTv() else model.notify("Para que la tele lo encuentre, el celular tiene que ser visible.")
    }
    fun visible() {
        runCatching { beVisible.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)) }
            .onFailure { model.notify("Este celular no deja hacerse visible desde la app. Abre sus ajustes de Bluetooth y déjalos en pantalla.") }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Header(if (screen.step == BtStep.PAIRING) screen.name.orEmpty() else "Agregar televisor", "Bluetooth", leave)
        screen.error?.let { SoftCard { Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error); Text(it, style = MaterialTheme.typography.bodyMedium) } } }
        when (screen.step) {
            BtStep.PERMISSION -> {
                Text("Tu celular puede ser el control: sin Wi-Fi, sin infrarrojo y sin el control original.", style = MaterialTheme.typography.titleMedium)
                Card(if (screen.location) "Para buscar televisores por Bluetooth, este Android pide el permiso de ubicación. La app no lee ni guarda dónde estás." else "Android te va a preguntar si la app puede encontrar dispositivos cercanos. Es para buscar tu televisor.")
                if (denied) MainButton("Abrir los ajustes de la app", Icons.Outlined.Settings) { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
                if (denied) SoftButton("Preguntar otra vez", Icons.Outlined.Bluetooth) { askPermission.launch(Bluetooth.permissions) }
                else MainButton("Continuar", Icons.Outlined.Bluetooth) { askPermission.launch(Bluetooth.permissions) }
            }
            BtStep.TURN_ON -> {
                Text("El Bluetooth del celular está apagado.", style = MaterialTheme.typography.titleMedium)
                MainButton("Encender Bluetooth", Icons.Outlined.Bluetooth) { runCatching { turnOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } }
            }
            BtStep.SEARCHING, BtStep.CHOOSING -> {
                val searching = screen.step == BtStep.SEARCHING
                if (searching) Waiting("Buscando televisores cerca…")
                else if (screen.found.isEmpty()) Card("No apareció ninguno. Acércate y revisa que el televisor esté encendido." + (if (screen.location) " Enciende también la Ubicación del celular: este Android la necesita para buscar." else "") + " Muchos solo aparecen si los buscas desde la tele, con el botón de abajo.")
                screen.found.forEach { Found(it) { model.bt.choose(it) } }
                if (!searching) MainButton("Buscar de nuevo", Icons.Outlined.Refresh) { model.bt.start() }
                SoftButton("Que la tele busque mi celular", Icons.Outlined.Tv, outlined = true) { visible() }
            }
            BtStep.PAIRING -> {
                Waiting("Conectando…")
                Card("Si el celular pregunta, toca **Emparejar**. Si la tele también pregunta, acepta ahí con sus botones, con un mouse USB o con esta app por Wi-Fi.")
            }
            BtStep.WAITING -> {
                Waiting("Esperando a la tele…")
                Card("En el televisor, entra en **Configuración → Controles remotos y accesorios → Vincular accesorio** y elige **el nombre de tu celular**. Acepta en los dos.")
                SoftButton("Volver a la lista", Icons.Outlined.Search, outlined = true) { model.bt.start() }
            }
            BtStep.UNSUPPORTED -> {
                Text("Este celular no deja que una app haga de control Bluetooth.", style = MaterialTheme.typography.titleMedium)
                Card("Algunos fabricantes lo desactivan. También pasa si otra app de control remoto lo está usando: ciérrala y prueba otra vez. Si sigue igual, usa el Wi-Fi o prueba desde otro celular.")
                SoftButton("Probar otra vez", Icons.Outlined.Refresh) { model.bt.start() }
            }
        }
        TextButton({ help = true }, Modifier.fillMaxWidth()) {
            Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, Modifier.size(20.dp), tint = Deep)
            Text("¿Cómo se hace?", Modifier.padding(start = 8.dp), color = Deep)
        }
    }
}

@Composable private fun Card(text: String) = SoftCard { Text(highlighted(text), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }

@Composable private fun Waiting(text: String) = Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    CircularProgressIndicator(Modifier.size(24.dp), Turquoise, 3.dp)
    Text(text, style = MaterialTheme.typography.titleMedium, color = Deep)
}

@Composable private fun Found(device: BtDevice, onClick: () -> Unit) =
    Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, border = Hairline) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Icon(if (device.likely) Icons.Outlined.Tv else Icons.Outlined.Bluetooth, null, tint = Deep)
            Text(device.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Deep)
        }
    }
