package com.controltv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.controltv.core.Brand
import com.controltv.core.Feature

/** Gestos que el manual muestra en movimiento: el celular a la izquierda y lo que pasa en el TV a la derecha. */
private enum class Gesture(val title: String, val text: String) {
    POINT("Mover la flecha", "Desliza **un dedo**. Rápido llega lejos; lento es más preciso."),
    CLICK("Hacer clic", "**Toca una vez** cuando la flecha esté encima de lo que quieres abrir."),
    SCROLL("Bajar o subir la página", "Desliza **dos dedos** a la vez."),
    DRAG("Arrastrar", "**Mantén** el dedo quieto hasta que vibre y, sin soltar, muévelo."),
    SWIPE("Modo Deslizar", "No hay flecha: cada deslizamiento **salta a la opción de al lado**. Toca una vez para OK."),
}

private class Topic(val title: String, val detail: String, val icon: ImageVector, val steps: List<String>, val gestures: List<Gesture> = emptyList(), val note: String? = null, val guide: Boolean = false)

/** Para cualquier televisor: qué esperar de la app y qué hacer si no aparece. */
private val basics = listOf(
    Topic("Qué puede y qué no puede", "Léelo antes de empezar", Icons.Outlined.Info, listOf(
        "**Por Wi-Fi:** el televisor tiene que tener Wi-Fi o cable de red, estar encendido y en la **misma red** que el celular.",
        "**Por infrarrojo:** sirve para televisores sin Wi-Fi, pero el **celular** necesita un emisor. Muchos no lo tienen; la app te avisa.",
        "**Por Bluetooth:** el celular se empareja como un control. Depende del celular y del televisor, y está **en prueba**.",
        "**No todos los botones sirven en todos los televisores.** Cada marca y cada modelo decide qué obedece.",
        "**Encender el televisor** es lo que más falla: apagados, muchos se desconectan. Ten a mano el control original.",
        "La app **no arregla** el Wi-Fi, no cambia el router ni funciona desde otra casa.",
    ), note = "La app no hace magia: hace lo posible con lo que tu televisor y tu celular permiten. Si algo no se puede, te lo dice y te propone otro camino."),
    Topic("Mi televisor no aparece", "Qué revisar, paso a paso", Icons.Outlined.Search, listOf(
        "**Enciende** el televisor y deja la pantalla prendida.",
        "En el celular, abre Ajustes → Wi-Fi y mira el **nombre de tu red**.",
        "En el televisor, abre los ajustes de red. Tiene que decir **el mismo nombre**. La red de invitados no sirve.",
        "En la lista de televisores, toca **Buscar de nuevo**.",
        "Si sigue sin salir, toca **«¿No aparece tu televisor?»**. La app revisa tu red y te dice qué encontró y qué hacer.",
    ), note = "Si el televisor no tiene Wi-Fi, no va a aparecer: agrégalo por infrarrojo o por Bluetooth, si tu celular lo permite."),
)

private val topics = listOf(
    Topic("Conectar mi televisor", "Solo la primera vez", Icons.Outlined.Wifi, listOf(
        "Enciende el televisor y conecta el celular al **mismo Wi-Fi**.",
        "Abre la app y toca tu televisor en la lista.",
        "En la pantalla del televisor sale un **código de 6 letras y números**. Escríbelo en el celular.",
        "¡Listo! La próxima vez se conecta solo.",
    ), note = "¿No aparece? Toca «Buscar de nuevo» o «Escribir la IP». Funciona con Android TV y Google TV. LG y Samsung (desde 2016) están en prueba: en vez del código, aceptas un aviso en el televisor. También en prueba, Hisense y Riviera con VIDAA: conectan sin código. No funciona con Roku."),
    Topic("Botones del control", "Flechas, volumen y películas", Icons.Outlined.SettingsRemote, listOf(
        "El **círculo** mueve la selección. **OK** abre lo que está resaltado.",
        "**Atrás** regresa y **Inicio** va a la pantalla principal del televisor.",
        "Mantén presionado el **volumen** o una flecha para avanzar más rápido.",
        "Toca **Vol** para silenciar. Tócalo otra vez para volver a oír.",
        "El botón de arriba a la derecha **apaga o enciende** el televisor.",
    ), note = "Algunos televisores apagan su Wi-Fi al apagarse. Esos hay que encenderlos con su control original."),
    Topic("Hablarle al televisor", "Como el micrófono del control original", Icons.Outlined.Mic, listOf(
        "En la pestaña **Control**, busca el botón del micrófono: **«Mantén presionado y habla»**.",
        "Di lo que quieres. Por ejemplo: **«Busca música de los ochenta en YouTube»**, sin soltar el botón.",
        "**Suelta** al terminar. El televisor busca solo.",
        "Para buscar **dentro de YouTube**, entra primero en su búsqueda y elige su micrófono. Cuando el botón diga **«El televisor te espera»**, mantenlo y habla.",
    ), note = "Si prefieres no mantenerlo, toca una vez, habla y toca otra vez. La primera vez, el celular pide permiso para usar el micrófono. Quien entiende tu voz es el asistente del televisor: tiene que estar activado."),
    Topic("Abrir YouTube y otras apps", "Con un solo toque", Icons.Outlined.PlayCircle, listOf(
        "En la pestaña **Control**, baja hasta **Abrir en el televisor**.",
        "Toca la app que quieres ver.",
    ), note = "La app tiene que estar instalada en el televisor. Si pregunta con qué abrirla, elige la app y «Siempre»."),
    Topic("Cambiar de canal", "Televisión en vivo", Icons.Outlined.LiveTv, listOf(
        "Abre en el televisor la app o la entrada donde ves los **canales**.",
        "En **Control**, toca **Canal +** o **Canal −**.",
        "Para ir directo a uno, toca **123** y escribe el número.",
    ), note = "Funciona con la televisión de antena y con las apps de canales que obedecen estos botones. YouTube y Netflix no tienen canales, así que ahí no hacen nada."),
    Topic("Mouse y Deslizar", "Gestos en movimiento", Icons.Outlined.TouchApp, listOf(
        "En la pestaña **Táctil**, elige arriba **Mouse** o **Deslizar**.",
        "**Mouse** mueve una flecha, como en una computadora. Hay que activarlo una vez en el televisor.",
        "**Deslizar** funciona siempre, sin activar nada.",
    ), Gesture.entries),
    Topic("Activar el mouse", "Guía de 7 pasos con dibujos", Icons.Outlined.Mouse, listOf(
        "Se hace **una sola vez** en cada televisor.",
        "La guía te muestra qué elegir en la pantalla. No necesitas cables ni activar nada en el celular.",
    ), guide = true),
    Topic("Televisores sin Wi-Fi", "Con el infrarrojo del celular", Icons.Outlined.SettingsRemote, listOf(
        "En la lista de televisores, toca **Agregar por infrarrojo**.",
        "Elige la **marca**. Si no está, toca «No encuentro mi marca».",
        "Apunta al televisor con el **borde de arriba** del celular y envía la señal.",
        "Responde si **subió el volumen**. Si no, prueba la siguiente hasta que obedezca.",
        "Ponle un nombre y **guárdalo**.",
        "¿Dudas mientras pruebas? Toca **«¿Cómo se hace?»** en esa misma pantalla.",
    ), note = "¿No ves «Agregar por infrarrojo»? Tu celular no tiene emisor. Muchos Xiaomi, Redmi y POCO lo tienen; los Samsung actuales y los Pixel, no. Si tu televisor es Android TV o Google TV, el Wi-Fi hace más cosas."),
    Topic("Escribir y dictar", "Búsquedas sin sufrir con las flechas", Icons.Outlined.Keyboard, listOf(
        "En el televisor, entra en el lugar donde quieres **escribir**.",
        "En la pestaña **Teclado**, escribe o toca el **micrófono** para dictar.",
        "Toca **Escribir en el TV** y después **Aceptar**.",
    ), note = "YouTube usa su propio teclado: para escribir ahí, activa antes el mouse. En YouTube se escribe sin tildes ni ñ, pero la búsqueda funciona igual."),
    Topic("Algo no funciona", "Soluciones rápidas", Icons.Outlined.Build, listOf(
        "**Dice «Sin respuesta»:** revisa que el televisor esté encendido y que los dos usen el mismo Wi-Fi.",
        "**Pide el código otra vez:** el televisor olvidó tu celular. Escribe el código nuevo y listo.",
        "**El volumen no cambia:** si usas barra de sonido, quizá solo obedece a su propio control.",
        "**El mouse dejó de funcionar:** revisa que «Depuración por USB» siga encendida en el televisor.",
        "**Nada de lo anterior:** apaga y enciende el televisor y abre la app de nuevo.",
    )),
)

private val infraredTopics = listOf(
    Topic("Agregar mi televisor", "Paso a paso, unos minutos", Icons.Outlined.Search, listOf(
        "**Enciende el televisor** y ponle algo con sonido. Quita la funda del celular si tapa el borde de arriba.",
        "Ponte a **uno o dos metros**. Apunta con el **borde de arriba** del celular a la parte de abajo del televisor.",
        "En la lista de televisores, toca **Agregar por infrarrojo** y elige la **marca**.",
        "Toca **Probar todas sin tocar nada** y mira la tele. La app envía una señal cada segundo y medio.",
        "Apenas suba el volumen, toca **¡Respondió!**. Como va rápido, puede haberse pasado: toca **Repetir esta señal** y, si no sube, **Volver a la anterior**.",
        "Cuando suba otra vez, toca **Sí**. La app te pregunta por unos botones más.",
        "Ponle un nombre y toca **Guardar**. No tendrás que repetirlo.",
    ), note = "Cada marca usa sus propias señales y a veces varias. Por eso hay que probar: el televisor no puede decirle al celular cuál entiende."),
    Topic("Búsqueda automática", "Si tu tele es Android TV o Google TV", Icons.Outlined.AutoAwesome, listOf(
        "Conecta primero el televisor por **Wi-Fi** y activa el **mouse** en Táctil: la búsqueda usa el mismo permiso.",
        "Vuelve a la lista, toca **Agregar por infrarrojo** y después **Búsqueda automática**.",
        "Deja el celular quieto, apuntando a la tele a **uno o dos metros**, y toca **Empezar**. Toma hasta 10 minutos.",
        "Cuando la tele reconozca una señal, la app se detiene sola y aprende los botones. Toca **Guardar**.",
    ), note = "El Wi-Fi solo hace falta para buscar. Después el infrarrojo funciona sin él."),
    Topic("Ninguna señal sirvió", "Qué hacer, en orden", Icons.Outlined.Autorenew, listOf(
        "Comprueba que el celular envía: abre la **cámara de otro celular**, apunta al borde de arriba del tuyo y envía una señal. En muchas cámaras se ve una luz.",
        "Repite **más cerca** y sin sol directo sobre el televisor.",
        "Toca **Probar señales de otras marcas**: muchas marcas usan piezas de otro fabricante.",
        "Si tampoco, toca **Probar las que faltan**. Tarda unos 17 minutos, pero puedes **salir y seguir después** donde ibas.",
        "¿Tu televisor es Android TV o Google TV? Conéctalo por **Wi-Fi**: es más fácil y hace más cosas.",
    ), note = "Puede que el código de tu televisor no esté en la app. También hay controles que no usan infrarrojo, sino Bluetooth. Si tienes un archivo .ir de tu control, ábrelo desde la lista de marcas."),
    Topic("Un botón no funciona", "Si casi todo lo demás sí", Icons.Outlined.Build, listOf(
        "Abre tu televisor en la app y entra en **Ayuda → Arreglar un botón**.",
        "Elige el botón que falla. Por ejemplo, **OK**.",
        "Para OK, Atrás y las flechas, abre antes un **menú** en el televisor. Ahí mismo tienes flechas para moverte.",
        "Toca **Enviar** y mira la tele. Si hizo lo que debía, toca **Sí, guardar**. Si no, toca **No** y envía la siguiente.",
    ), note = "Los demás botones no cambian. Si fallan muchos a la vez, usa mejor «Probar otro control»."),
    Topic("Usar el infrarrojo", "Igual que el control original", Icons.Outlined.SettingsRemote, listOf(
        "Apunta al televisor con el **borde de arriba** del celular.",
        "Quédate a menos de **cinco metros**, sin nada en medio.",
        "Mantén presionado el **volumen** o una flecha para avanzar más rápido.",
        "No necesitas Wi-Fi ni internet.",
    ), note = "El televisor recibe la señal pero no contesta: la app no puede saber si obedeció ni mostrar el volumen. Por infrarrojo no hay mouse, teclado ni voz."),
    Topic("Algo no funciona", "Soluciones rápidas", Icons.Outlined.Build, listOf(
        "**No obedece:** acércate y apunta a la parte de abajo del televisor. Quita la funda si tapa el borde del celular.",
        "**Falla solo un botón:** toca «Arreglar un botón», aquí en Ayuda. Los demás no cambian.",
        "**Falta un botón:** búscalo también en «Arreglar un botón».",
        "**Tienes otro celular:** toca «Compartir este control», envíate el archivo y ábrelo allá con «Abrir un archivo .ir». No hay que buscar de nuevo.",
        "**Responden dos televisores:** son de la misma marca. Apunta más de cerca o tapa el sensor de uno.",
    )),
)

private val bluetoothTopics = listOf(
    Topic("Conectar mi televisor", "Solo la primera vez", Icons.Outlined.Bluetooth, listOf(
        "Enciende el televisor y quédate a menos de **cinco metros**.",
        "En la lista de televisores, toca **Agregar por Bluetooth** y permite los dispositivos cercanos.",
        "Toca el nombre de tu televisor y acepta **Emparejar** en el celular.",
        "Si la tele también pregunta, acepta ahí con sus **botones**, con un **mouse USB** o con esta app por **Wi-Fi**.",
        "¡Listo! La próxima vez se conecta solo.",
    ), note = "Muchos televisores solo aparecen mientras están buscando un control nuevo. Si no sale en la lista, usa «Que la tele busque mi celular»."),
    Topic("Que la tele busque mi celular", "Si no aparece en la lista", Icons.Outlined.Search, listOf(
        "En la app, toca **Que la tele busque mi celular** y acepta que sea visible.",
        "En el televisor: **Configuración → Controles remotos y accesorios → Vincular accesorio**.",
        "Elige el **nombre de tu celular** y acepta en los dos.",
    ), note = "Los nombres del menú cambian un poco de una marca a otra."),
    topics[4],
    Topic("Mouse y Deslizar", "Gestos en movimiento", Icons.Outlined.TouchApp, listOf(
        "En la pestaña **Táctil**, elige arriba **Mouse** o **Deslizar**.",
        "**Mouse** mueve la flecha del televisor. No hay que activar nada.",
        "**Deslizar** salta de una opción a otra.",
    ), Gesture.entries, note = "Algunas apps y menús no obedecen a la flecha. Ahí usa Deslizar o los botones."),
    Topic("Escribir y dictar", "Búsquedas sin sufrir con las flechas", Icons.Outlined.Keyboard, listOf(
        "En el televisor, entra donde quieres **escribir**.",
        "En la pestaña **Teclado**, escribe o toca el **micrófono** para dictar.",
        "Toca **Escribir en el TV** y después **Aceptar**.",
    ), note = "Por Bluetooth se escribe sin tildes ni ñ. La búsqueda funciona igual."),
    Topic("Algo no funciona", "Soluciones rápidas", Icons.Outlined.Build, listOf(
        "**Dice «Sin respuesta»:** revisa que el televisor esté encendido y el Bluetooth del celular también.",
        "**No enciende el televisor:** apagado, muchos no escuchan al celular. Usa el botón que trae en el borde o por detrás.",
        "**No se conecta más:** borra el televisor en los ajustes de Bluetooth del celular y agrégalo de nuevo en la app.",
        "**Otra app de control:** ciérrala. El celular solo puede ser control en una app a la vez.",
    ), note = "Por Bluetooth no se ve el número del volumen ni se abren apps con un toque. Si puedes, usa el Wi-Fi: hace más cosas."),
)

/** Lo que cambia en LG, Samsung y VIDAA; lo demás se comparte. */
private fun topicsFor(brand: Brand): List<Topic> {
    if (brand == Brand.ANDROID) return topics
    if (brand == Brand.INFRARED) return infraredTopics
    if (brand == Brand.BLUETOOTH) return bluetoothTopics
    val mouse = Feature.MOUSE in brand.features
    val vidaa = brand == Brand.VIDAA
    return listOf(
        Topic("Conectar mi televisor", "Solo la primera vez", Icons.Outlined.Wifi, listOf(
            "Enciende el televisor y conecta el celular a la **misma red**.",
            "Abre la app y toca tu televisor en la lista.",
            if (vidaa) "Se conecta solo, **sin código ni avisos**." else "En el televisor sale un **aviso**. Acéptalo con su control original.",
            "¡Listo! La próxima vez se conecta solo.",
        ), note = if (brand == Brand.SAMSUNG) "¿Pregunta cada vez? En el televisor, busca el administrador de conexión de dispositivos y pon la notificación de acceso en «Solo la primera vez»." else if (vidaa) "Los modelos más nuevos con VIDAA piden un código que la app todavía no maneja." else null),
        topics[1].let { Topic(it.title, it.detail, it.icon, it.steps, note = if (vidaa) "Apagado, este televisor no escucha al celular: enciéndelo con su control original." else "Para encenderlo desde el celular, activa en los ajustes del televisor el encendido por Wi-Fi o por red. Si no lo tiene, enciéndelo con su control original.") },
        topics[3].let { Topic(it.title, it.detail, it.icon, it.steps, note = "La app tiene que estar instalada en el televisor.") },
        topics[4],
        if (mouse) Topic("Mouse y Deslizar", "Gestos en movimiento", Icons.Outlined.TouchApp, listOf(
            "En la pestaña **Táctil**, elige arriba **Mouse** o **Deslizar**.",
            "**Mouse** mueve la flecha del televisor. No hay que activar nada.",
            "**Deslizar** salta de una opción a otra.",
        ), Gesture.entries, note = "Algunas apps y menús no obedecen a la flecha. Ahí usa Deslizar o los botones.")
        else Topic("Deslizar", "Gestos en movimiento", Icons.Outlined.TouchApp, listOf("En la pestaña **Táctil**, desliza el dedo para moverte y toca una vez para OK."), listOf(Gesture.SWIPE)),
        Topic("Escribir y dictar", "Búsquedas sin sufrir con las flechas", Icons.Outlined.Keyboard, listOf(
            "En el televisor, entra donde quieres **escribir**, hasta que salga su teclado.",
            "En la pestaña **Teclado**, escribe o toca el **micrófono** para dictar.",
            "Toca **Escribir en el TV** y después **Aceptar**.",
        ), note = (if (vidaa) "Muchos televisores VIDAA no aceptan texto del celular. " else "") + "Las apps con teclado propio, como YouTube, pueden no aceptar texto del celular. Ahí " + (if (mouse) "toca las letras con el mouse" else "elige las letras con las flechas") + " o usa el micrófono del control original."),
        Topic("Algo no funciona", "Soluciones rápidas", Icons.Outlined.Build, listOf(
            "**Dice «Sin respuesta»:** revisa que el televisor esté encendido y en la misma red. La red de invitados no sirve.",
            if (vidaa) "**Se corta un momento cada pocos minutos:** es normal en estos televisores. Vuelve solo en unos 20 segundos." else "**Pide permiso otra vez:** acepta el aviso en el televisor.",
            "**El texto no aparece:** abre primero el teclado del televisor.",
            "**El volumen no cambia:** si usas barra de sonido, quizá solo obedece a su propio control.",
            "**Nada de lo anterior:** olvida el televisor en la lista y vincúlalo de nuevo.",
        )),
    )
}

/** Manual de la app. [onSetup] abre la guía del mouse; es null si todavía no hay un televisor conectado. */
@Composable fun Manual(onSetup: (() -> Unit)?, brand: Brand = Brand.ANDROID, onClose: (() -> Unit)? = null, onRetry: (() -> Unit)? = null, onFix: (() -> Unit)? = null, onShare: (() -> Unit)? = null, onComplete: (() -> Unit)? = null) {
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val topics = remember(brand) { topicsFor(brand).let { it.take(1) + basics + it.drop(1) } }
    val topic = chosen?.let(topics::getOrNull)
    BackHandler(topic != null || onClose != null) { if (topic != null) chosen = null else onClose?.invoke() }
    // Cada página empieza arriba.
    key(chosen) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (topic == null) {
                Header("Cómo funciona", "Manual", onClose)
                if (onComplete != null) SoftButton("Buscar los botones que faltan", Icons.Outlined.AutoAwesome, onClick = onComplete)
                if (onFix != null) SoftButton("Arreglar un botón", Icons.Outlined.Build, onClick = onFix)
                if (onRetry != null) SoftButton("Probar otro control", Icons.Outlined.Autorenew, onClick = onRetry)
                if (onShare != null) SoftButton("Compartir este control", Icons.Outlined.Share, onClick = onShare)
                topics.forEachIndexed { i, it -> TopicRow(it) { chosen = i } }
            } else {
                Header(topic.title, topic.detail) { chosen = null }
                topic.steps.forEachIndexed { i, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(30.dp).background(Turquoise, CircleShape), contentAlignment = Alignment.Center) { Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = OnTurquoise) }
                        Text(highlighted(step), Modifier.weight(1f).padding(top = 3.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                topic.gestures.forEach { GestureCard(it) }
                topic.note?.let { SoftCard { Text(it, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) } }
                if (topic.guide) {
                    if (onSetup != null) MainButton("Abrir la guía", Icons.Outlined.Mouse, onClick = onSetup)
                    else SoftCard { Text("Primero conecta un televisor. Después entra en Táctil y toca Mouse.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable private fun TopicRow(topic: Topic, onClick: () -> Unit) =
    Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.White, border = Hairline) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(Mist, CircleShape), contentAlignment = Alignment.Center) { Icon(topic.icon, null, tint = Deep) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(topic.title, style = MaterialTheme.typography.titleMedium)
                Text(topic.detail, style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Deep)
        }
    }

@Composable private fun GestureCard(gesture: Gesture) = SoftCard(color = Color.White, border = Hairline) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Demo(gesture)
        Text(gesture.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
        Text(highlighted(gesture.text), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable private fun Demo(gesture: Gesture) {
    val time by rememberInfiniteTransition(label = "gesto").animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "gesto")
    Canvas(Modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = "Animación: ${gesture.title}" }) { fit(300f, 120f) { demo(gesture, time) } }
}

/** Avance suave de 0 a 1 entre dos momentos. */
private fun between(time: Float, from: Float, to: Float) = ((time - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

private fun DrawScope.demo(gesture: Gesture, t: Float) {
    val go = between(t, 0.2f, 0.65f)
    val touching = t in 0.08f..0.85f
    // Celular
    drawRoundRect(OnTurquoise, Offset(8f, 4f), Size(66f, 112f), CornerRadius(12f))
    drawRoundRect(Mist, Offset(13f, 13f), Size(56f, 94f), CornerRadius(6f))
    // Televisor
    drawRoundRect(Color(0xFF1F2933), Offset(98f, 8f), Size(194f, 98f), CornerRadius(8f))
    drawRect(OnTurquoise, Offset(172f, 106f), Size(46f, 5f))

    fun finger(x: Float, y: Float, down: Boolean = touching) {
        if (down) drawCircle(Turquoise.copy(alpha = 0.3f), 13f, Offset(x, y))
        drawCircle(if (down) Turquoise else Silver, 7f, Offset(x, y))
    }
    fun tile(x: Float, y: Float, on: Boolean) {
        drawRoundRect(if (on) Turquoise else Color.White.copy(alpha = 0.16f), Offset(x, y), Size(46f, 30f), CornerRadius(5f))
        if (on) drawRoundRect(Color.White, Offset(x, y), Size(46f, 30f), CornerRadius(5f), Stroke(2f))
    }
    fun arrow(x: Float, y: Float) = drawPath(Path().apply {
        moveTo(x, y); lineTo(x, y + 17f); lineTo(x + 4.5f, y + 13f); lineTo(x + 8f, y + 20f); lineTo(x + 11f, y + 18.5f); lineTo(x + 7.5f, y + 12f); lineTo(x + 13f, y + 12f); close()
    }, Color.White)

    when (gesture) {
        Gesture.POINT -> {
            repeat(3) { tile(113f + it * 58f, 20f, false); tile(113f + it * 58f, 62f, false) }
            finger(27f + 28f * go, 80f - 44f * go)
            arrow(120f + 130f * go, 78f - 50f * go)
        }
        Gesture.CLICK -> {
            val tap = t in 0.35f..0.5f
            repeat(3) { tile(113f + it * 58f, 41f, it == 1 && t > 0.42f && t < 0.9f) }
            finger(41f, 60f, tap)
            arrow(190f, 52f)
            if (tap) drawCircle(Color.White, 6f + 90f * (t - 0.35f), Offset(190f, 52f), style = Stroke(2f))
        }
        Gesture.SCROLL -> {
            finger(31f, 84f - 48f * go); finger(51f, 84f - 48f * go)
            // Las filas suben dentro de la pantalla: se dibujan solo las que caben.
            repeat(5) { row ->
                val y = 18f + row * 42f - 84f * go
                if (y in 9f..75f) repeat(3) { tile(113f + it * 58f, y, false) }
            }
        }
        Gesture.DRAG -> {
            val held = t > 0.2f
            val move = between(t, 0.38f, 0.75f)
            finger(27f + 28f * move, 60f)
            if (held && t < 0.38f) drawCircle(Deep, 17f, Offset(27f, 60f), style = Stroke(2f))
            tile(113f + 116f * move, 41f, held && touching)
            arrow(134f + 116f * move, 54f)
        }
        Gesture.SWIPE -> {
            val first = between(t, 0.12f, 0.3f)
            val second = between(t, 0.5f, 0.68f)
            val chosen = (if (t > 0.27f) 1 else 0) + (if (t > 0.65f) 1 else 0)
            repeat(3) { tile(113f + it * 58f, 41f, it == chosen) }
            finger(if (t < 0.4f) 24f + 34f * first else 24f + 34f * second, 60f, t in 0.08f..0.33f || t in 0.46f..0.72f)
        }
    }
}
