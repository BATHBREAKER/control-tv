package com.controltv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.WifiFind
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controltv.app.*
import com.controltv.core.Brand
import com.controltv.core.TvInfo
import kotlinx.coroutines.delay

@Composable fun App(model: AppModel) {
    val ui by model.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var welcome by rememberSaveable { mutableStateOf(true) }
    if (welcome) return Welcome(firstTime = ui.saved.isEmpty()) { welcome = false }
    LaunchedEffect(ui.notice) {
        // Se borra después de mostrarlo: borrarlo antes reinicia este efecto y el aviso no llega a verse.
        ui.notice?.let { snackbar.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long); model.notify(null) }
    }
    Scaffold(containerColor = Color.White, snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = if (ui.screen is Screen.Control) 84.dp else 0.dp)) }, contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            when (val screen = ui.screen) {
                Screen.Tvs -> TvList(ui, model)
                is Screen.Pair -> PairScreen(screen, model)
                is Screen.Control -> ControlScreen(ui, screen, model)
                is Screen.IrBrands -> IrBrandsScreen(screen, ui.saved, model)
                is Screen.IrTest -> IrTestScreen(screen, ui.saved, model)
                is Screen.Bluetooth -> BtScreen(screen, model)
                is Screen.IrHunt -> HuntScreen(screen, model)
                is Screen.IrFix -> IrFixScreen(ui, screen, model)
                is Screen.Doctor -> DoctorScreen(screen, model)
            }
        }
    }
}

/** La primera vez espera al botón; después saluda un momento mientras el TV se conecta por detrás. */
@Composable private fun Welcome(firstTime: Boolean, onDone: () -> Unit) {
    if (!firstTime) LaunchedEffect(Unit) { delay(CELEBRATION_MS.toLong()); onDone() }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.White, Mist, Color(0xFFC4EDEB))))
            .clickable(remember { MutableInteractionSource() }, null, enabled = !firstTime, onClick = onDone)
            .safeDrawingPadding().padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Surface(shape = CircleShape, border = Hairline, contentColor = Deep) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Wifi, null, Modifier.size(18.dp))
                    Text("Android TV · Google TV · LG · Samsung · VIDAA", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
            Text("Edición 7", style = MaterialTheme.typography.labelMedium, color = Deep)
        }
        Spacer(Modifier.weight(1f))
        Celebration(Modifier.size(240.dp))
        Text("CONTROL TV", Modifier.padding(top = 28.dp), style = MaterialTheme.typography.displaySmall)
        Text("Hecho con amor para ti", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = Deep)
        Spacer(Modifier.weight(1f))
        if (firstTime) {
            MainButton("Buscar mi televisor", Icons.AutoMirrored.Outlined.ArrowForward, onClick = onDone)
            Text("Conecta tu teléfono y tu TV a la misma red Wi-Fi", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable private fun TvList(ui: UiState, model: AppModel) {
    var askIp by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf<Tv?>(null) }
    var about by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(false) }
    if (manual) return Manual(onSetup = null, onClose = { manual = false })
    val fresh = ui.found.filter { found -> ui.saved.none { it.id == found.id } }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Header("Elige tu televisor") }
            item {
                SoftCard(Modifier.padding(top = 12.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (ui.searching) CircularProgressIndicator(Modifier.size(24.dp), Turquoise, 3.dp) else Icon(Icons.Outlined.WifiFind, null, tint = Deep)
                        Text(
                            when {
                                ui.noWifi -> "Este celular no está en una red Wi-Fi. Conéctate a la misma que usa el televisor y vuelve a buscar."
                                ui.searching -> "Buscando en tu Wi-Fi…"
                                ui.found.isEmpty() -> "No apareció ninguno. Revisa que el televisor sea Android TV, Google TV, LG, Samsung (desde 2016) o Hisense/Riviera con VIDAA, que esté encendido y que no esté en la red de invitados."
                                else -> "Búsqueda terminada"
                            },
                            Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleSmall, color = Deep,
                        )
                    }
                }
            }
            if (!ui.searching) item { SoftButton("¿No aparece tu televisor?", Icons.Outlined.NetworkCheck) { model.diagnose() } }
            if (ui.saved.isNotEmpty()) {
                item { Section("Tus televisores") }
                items(ui.saved, key = { "s" + it.id }) { tv ->
                    TvRow(tv.name, tv.place, true, { model.open(tv) }) {
                        IconButton({ forgetting = tv }, Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Olvidar ${tv.name}", tint = Muted) }
                    }
                }
            }
            if (fresh.isNotEmpty()) item { Section("Televisores encontrados") }
            items(fresh, key = { "f" + it.id }) { tv ->
                TvRow(tv.name, tv.place, false, { model.choose(tv) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(end = 10.dp), tint = Deep) }
            }
            if (ui.infrared) item { SoftButton("Agregar por infrarrojo, sin Wi-Fi", Icons.Outlined.SettingsRemote, outlined = true) { model.ir.chooseBrand() } }
            if (ui.bluetooth) item { SoftButton("Agregar por Bluetooth, sin Wi-Fi", Icons.Outlined.Bluetooth, outlined = true) { model.bt.start() } }
            item { SoftButton("Cómo funciona", Icons.AutoMirrored.Outlined.HelpOutline) { manual = true } }
            item { TextButton({ about = true }) { Text("Privacidad y licencias", color = Deep) } }
        }
        MainButton("Buscar de nuevo", Icons.Outlined.Refresh, !ui.searching) { model.search() }
        Spacer(Modifier.height(10.dp))
        SoftButton("Escribir la IP", Icons.Outlined.Dialpad, outlined = true) { askIp = true }
        Spacer(Modifier.height(16.dp))
    }
    if (askIp) {
        var ip by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askIp = false },
            title = { Text("IP del televisor") },
            text = {
                Column {
                    Text("En el televisor, entra a los ajustes de red y busca «Dirección IP». Si no conecta, te digo por qué.")
                    OutlinedTextField(
                        ip, { ip = it }, Modifier.padding(top = 12.dp), singleLine = true, placeholder = { Text("192.168.1.50") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            },
            confirmButton = { TextButton({ askIp = false; model.addByIp(ip.replace(',', '.')) }) { Text("Conectar") } },
            dismissButton = { TextButton({ askIp = false }) { Text("Cancelar") } },
        )
    }
    if (about) About { about = false }
    forgetting?.let { tv ->
        AlertDialog(
            onDismissRequest = { forgetting = null },
            title = { Text("¿Olvidar ${tv.name}?") },
            text = { Text(if (tv.brand == Brand.INFRARED) "Para volver a usarlo tendrás que buscar otra vez sus señales." else if (tv.brand == Brand.BLUETOOTH) "Para volver a usarlo tendrás que agregarlo otra vez. El emparejamiento sigue en los ajustes de Bluetooth del celular." else if (tv.brand == Brand.VIDAA) "Para volver a usarlo, elígelo otra vez en la lista." else if (tv.brand == Brand.ANDROID) "Para volver a usarlo tendrás que vincularlo con un código nuevo." else "Para volver a usarlo tendrás que aceptar otra vez el aviso en el televisor.") },
            confirmButton = { TextButton({ model.forget(tv); forgetting = null }) { Text("Olvidar") } },
            dismissButton = { TextButton({ forgetting = null }) { Text("Cancelar") } },
        )
    }
}

private val TvInfo.place get() = if (brand == Brand.ANDROID) host else "${brand.label} · $host"
private val Tv.place get() = if (brand == Brand.INFRARED) listOf(brand.label, pin).filter { it.isNotEmpty() }.joinToString(" · ") else if (brand == Brand.BLUETOOTH) brand.label else info.place

@Composable private fun Section(text: String) = Text(text, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleSmall, color = Deep)

@Composable private fun TvRow(name: String, host: String, own: Boolean, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = if (own) Mist else Color.White, border = Hairline) {
        Row(Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(if (own) Color.White else Mist, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Tv, null, tint = Deep) }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(host, style = MaterialTheme.typography.bodyMedium, fontFamily = Mono, color = if (own) Deep else Muted)
            }
            trailing()
        }
    }
}

/** LG y Samsung no usan código: se acepta un aviso en el televisor. VIDAA no pide nada. */
@Composable private fun ApproveScreen(screen: Screen.Pair, model: AppModel) = Box(Modifier.fillMaxSize()) {
    val waiting = screen.step == PairStep.APPROVE
    // Buscar el control original toma tiempo: que la pantalla no se apague mientras tanto.
    val view = LocalView.current
    DisposableEffect(waiting) { view.keepScreenOn = waiting; onDispose { view.keepScreenOn = false } }
    FaintSeven(Modifier.align(Alignment.TopEnd).padding(top = 80.dp, end = 16.dp).size(150.dp))
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Header("Vincular ${screen.tv.name}", "Emparejamiento Wi-Fi") { model.showTvs() }
            if (waiting) Text(if (screen.tv.brand == Brand.VIDAA) "Conectando con el televisor…" else "Acepta el aviso que aparece en el televisor. Usa su control original para elegir «Permitir» o «Aceptar».", style = MaterialTheme.typography.bodyLarge)
            screen.error?.let { ErrorCard(it) }
            if (waiting) CircularProgressIndicator(Modifier.size(28.dp).align(Alignment.CenterHorizontally), Turquoise)
        }
        SoftButton("Intentar de nuevo", Icons.Outlined.Autorenew) { model.startPairing(screen.tv) }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable private fun PairScreen(screen: Screen.Pair, model: AppModel) {
    BackHandler { model.showTvs() }
    if (screen.tv.brand != Brand.ANDROID) return ApproveScreen(screen, model)
    var code by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(screen.step) {
        if (screen.step == PairStep.CHECKING) return@LaunchedEffect
        code = ""   // tras un error se empieza de nuevo, con el teclado aún abierto
        if (screen.step == PairStep.CODE) { runCatching { focus.requestFocus() }; keyboard?.show() }
    }
    Box(Modifier.fillMaxSize()) {
        FaintSeven(Modifier.align(Alignment.TopEnd).padding(top = 80.dp, end = 16.dp).size(150.dp))
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Header("Vincular ${screen.tv.name}", "Emparejamiento Wi-Fi") { model.showTvs() }
                Text(if (screen.step == PairStep.REQUESTING) "Pidiendo un código al televisor…" else "Escribe el código que aparece en la pantalla del televisor", style = MaterialTheme.typography.bodyLarge)
                BasicTextField(
                    code,
                    typing@{ typed ->
                        if (screen.step != PairStep.CODE) return@typing
                        val clean = typed.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                        val completed = clean.length == 6 && clean != code
                        code = clean
                        if (completed) model.sendCode(clean)
                    },
                    Modifier.fillMaxWidth().focusRequester(focus), enabled = screen.step != PairStep.REQUESTING,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, false, KeyboardType.Ascii, ImeAction.Done),
                    decorationBox = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(6) { i ->
                                val active = i == code.length && screen.step == PairStep.CODE
                                Surface(Modifier.weight(1f).height(64.dp), RoundedCornerShape(16.dp), Color.White, border = if (active) BorderStroke(2.dp, Turquoise) else Hairline) {
                                    Box(contentAlignment = Alignment.Center) { Text(code.getOrNull(i)?.toString() ?: "", style = MaterialTheme.typography.headlineSmall, fontFamily = Mono) }
                                }
                            }
                        }
                    },
                )
                screen.error?.let { ErrorCard(it) }
                if (screen.step != PairStep.CODE) CircularProgressIndicator(Modifier.size(28.dp).align(Alignment.CenterHorizontally), Turquoise)
            }
            SoftButton("Pedir otro código", Icons.Outlined.Autorenew, enabled = screen.step == PairStep.CODE) { code = ""; model.startPairing(screen.tv) }
            Spacer(Modifier.height(16.dp))
        }
    }
}
