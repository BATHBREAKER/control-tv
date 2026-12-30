# LG y Samsung por Wi-Fi: plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Controlar televisores LG webOS y Samsung Tizen (2016+) desde la misma app y la misma lista.

**Architecture:** `core/` gana un WebSocket mínimo y un cliente por marca, ambos detrás de la interfaz `SmartTv`. `AppModel` usa `SmartTv` para LG y Samsung y conserva `Remote` + `Pointer` para Android TV. La interfaz muestra u oculta controles según `Feature`.

**Tech Stack:** Kotlin, Jetpack Compose, JUnit 4, `org.json` (el de Android en la app; artefacto solo para compilar y probar `core`).

**Spec:** `docs/superpowers/specs/2026-12-30-lg-samsung-design.md`

## Global Constraints

- Android 8+ (`minSdk 26`), JVM 17. Ninguna dependencia nueva dentro del APK.
- Textos en español, tuteando, sin términos técnicos.
- Android TV se comporta igual que antes; los televisores ya guardados siguen funcionando.
- No copiar ni traducir código de `samsung-tv-ws-api` (LGPL).
- Un TV vinculado por `wss` nunca se conecta por `ws`.
- No anunciar compatibilidad en README, Google Play ni Manual hasta completar la Tarea 8.

## Review Focus

- El TV se apaga con la app abierta: vuelve a «Reintentando», sin cerrarse (Tarea 6).
- La persona rechaza o ignora el aviso: mensaje claro y opción de repetir (Tareas 3, 4 y 6).
- Texto con ñ, tildes, comillas y emojis: llega idéntico (Tareas 3 y 4).
- Un equipo que no es TV responde en el puerto 3000 u 8001: no aparece en la lista (Tarea 5).
- El TV parte un mensaje largo o intercala un ping: no se corta la conexión (Tarea 1).

## Archivos

| Archivo (`core` = `core/src/main/kotlin/com/controltv/core`) | Responsabilidad |
|---|---|
| Crear `core/WebSocket.kt` | Cliente RFC 6455 sobre `Socket` o `SSLSocket` |
| Crear `core/SmartTv.kt` | `Brand`, `Feature`, `SmartTv`, `Credentials`, errores y `wakeOnLan` |
| Crear `core/LgTv.kt`, `core/SamsungTv.kt` | Un protocolo cada uno |
| Crear en pruebas `FakeWs.kt`, `WebSocketTest.kt`, `LgTvTest.kt`, `SamsungTvTest.kt` | Servidor simulado y pruebas |
| Modificar `TvTls.kt`, `Finder.kt`, `SavedTvs.kt`, `AppModel.kt`, `ui/*` | Búsqueda, guardado, conexión e interfaz |

---

### Task 1: WebSocket mínimo

**Files:** Create `WebSocket.kt`; Test `FakeWs.kt`, `WebSocketTest.kt`

**Interfaces — Produces:**
```kotlin
class WebSocket private constructor(...) : Closeable {
    val peer: X509Certificate?            // null en ws
    fun send(text: String)                // seguro entre hilos
    fun receive(): String                 // bloquea; EOFException al cerrarse
    var timeoutMs: Int                    // 0 = sin límite
    companion object {
        fun connect(host: String, port: Int, path: String, tls: Boolean, identity: Identity, pin: String?, timeoutMs: Int = 5000): WebSocket
    }
}
```
`FakeWs(tls: Boolean, talk: (Connection) -> Unit)`, con `port`, `Connection.path`, `send`, `sendFragmented`, `ping`, `receive`.

- [x] Pruebas que fallan: `echoesText` (`"ñandú 😀 \"x\""` ida y vuelta); `readsLongMessages` (125, 126, 65 535 y 65 536 bytes); `joinsFragmentsAroundPing` (fragmento, ping, fragmento → un mensaje y un pong enviado); `clientFramesAreMasked`; `rejectsBadHandshake` (respuesta 403 o `Sec-WebSocket-Accept` incorrecto → `IOException`); `rejectsHugeMessage` (más de 8 MiB → `IOException`); `wrongPinFails` (`TvIdentityChanged` en la cadena de causas).
- [x] `./gradlew :core:test --tests '*WebSocketTest'` → falla por no compilar.
- [x] Implementar. Con `tls`, usar `TvTls.connect`.
- [x] Repetir la prueba → pasa. Commit: `Agrega un cliente WebSocket mínimo`.

### Task 2: Contrato común y encendido

**Files:** Create `SmartTv.kt`, `SmartTvTest.kt`; Modify `core/build.gradle.kts` (`compileOnly` y `testImplementation` de `org.json:json:20240303`)

**Interfaces — Produces:**
```kotlin
enum class Brand { ANDROID, LG, SAMSUNG }
enum class Feature { VOLUME_LEVEL, MOUSE, DELETE }
enum class StreamApp { YOUTUBE, NETFLIX, PRIME, DISNEY }
/** [secret]: client-key de LG o token de Samsung. */
data class Credentials(val secret: String?, val pin: String?, val secure: Boolean, val mac: String?)
class NotAllowed : Exception("No se aceptó el permiso en el televisor")

interface SmartTv : Closeable {
    val features: Set<Feature>
    val credentials: Credentials
    fun press(key: Key)
    fun digit(number: Int)
    fun type(text: String)
    fun open(app: StreamApp): Boolean     // false: no está instalada
    fun move(dx: Int, dy: Int) {}
    fun click() {}
    fun hold(down: Boolean) {}
    fun scroll(steps: Int) {}
    interface Listener {
        fun onVolume(level: Int, muted: Boolean) {}
        fun onClosed(error: Exception) {}
    }
}
fun magicPacket(mac: String): ByteArray   // IllegalArgumentException si la MAC no es válida
fun wakeOnLan(mac: String)                // 3 envíos UDP a 255.255.255.255:9
```

- [x] Prueba `magicPacket("AA:bb:cc:dd:ee:ff")`: 102 bytes, seis `0xFF` y 16 veces la MAC; acepta `-` como separador; `"x"` lanza el error.
- [x] Ejecutarla → falla; implementar; ejecutarla → pasa. Commit: `Define el contrato para otras marcas`.

### Task 3: Cliente LG

**Files:** Create `LgTv.kt`, `LgTvTest.kt`; Modify `docs/LICENCIAS.md`

**Interfaces — Consumes:** Tareas 1 y 2. **Produces:**
```kotlin
object LgTv {
    fun identify(host: String, identity: Identity, securePort: Int = 3001, plainPort: Int = 3000): TvInfo?
    /** Bloquea hasta 60 s si el TV debe mostrar el aviso ([saved] == null). */
    fun connect(host: String, identity: Identity, saved: Credentials?, listener: SmartTv.Listener, securePort: Int = 3001, plainPort: Int = 3000): SmartTv
}
```

Protocolo:
- `identify`: enviar `{"id":"hello","type":"hello","payload":{}}`; el `id` es `payload.deviceUUID`. El nombre es `modelName` de `ssap://system/getSystemInfo`, o «LG».
- Registro, en este orden: `hello`, `getSystemInfo`, `register`. Primero sin firma: `appId` `com.controltv.app`, nombre «Control TV» y permisos unidos. Si responde `error`, repetir con el firmado de `aiowebostv/handshake.py`, con atribución. `pairingType: PROMPT` → esperar `registered` y guardar `client-key`.
- Peticiones: `{"id","type":"request","uri":"ssap://…","payload"}`; las respuestas se emparejan por `id`, con 5 s de límite.
- Volumen: `subscribe` a `audio/getVolume`; aceptar `volume`/`muted` en la raíz o dentro de `volumeStatus` (`muteStatus`).
- Entrada: pedir `com.webos.service.networkinput/getPointerInputSocket` y abrir `socketPath`, exigiendo que su host sea el del TV. Mensajes: `type:button\nname:HOME\n\n`, `type:move\ndx:1\ndy:2\ndown:0\n\n`, `type:click\n\n`, `type:scroll\ndx:0\ndy:1\n\n`. `hold(true)` hace que `move` use `down:1`.
- Texto: `com.webos.service.ime/insertText` `{"text","replace":0}`; `DELETE` → `deleteCharacters` `{"count":1}`; `ENTER` → `sendEnterKey`.
- `POWER` → `system/turnOff`. `PLAY_PAUSE` alterna `PAUSE` y `PLAY`, empezando por `PAUSE`.
- Teclas: `OK→ENTER, INPUT→INPUT_HUB, FORWARD→FASTFORWARD, REWIND, VOLUME_UP→VOLUMEUP, VOLUME_DOWN→VOLUMEDOWN, CHANNEL_UP→CHANNELUP, CHANNEL_DOWN→CHANNELDOWN, GUIDE, MUTE, MENU, HOME, BACK`, flechas y dígitos con su nombre.
- Apps (`com.webos.applicationManager/launch`): `youtube.leanback.v4`, `netflix`, `amazon`, `com.disney.disneyplus-prod`. **Por confirmar en un TV real.**
- MAC: `com.webos.service.connectionmanager/getinfo`; si falla, `null`.

- [x] Pruebas contra `FakeWs`: `pairsAndReturnsKey`; `reusesSavedKey`; `fallsBackToSignedManifest`; `rejectedPromptThrowsNotAllowed`; `usesPlainOnlyWhenSecureFailsAndNoSavedSecure`; `neverDowngrades` (guardado `secure=true` y solo hay `ws` → error, sin conexiones a `ws`); `volumeInBothShapes`; `everyKeyIsMappedOrIgnored` (recorre `Key.entries` sin excepción y compara la tabla); `typesUnicode`; `mouseMessages`; `foreignInputSocketIsRefused`; `missingAppReturnsFalse`; `closedByTvNotifiesOnce`.
- [x] Ejecutar `--tests '*LgTvTest'` → falla; implementar; ejecutar → pasa.
- [x] Añadir `aiowebostv` (Apache 2.0) y `lgtv2` (MIT) a `LICENCIAS.md`. Commit: `Controla televisores LG`.

### Task 4: Cliente Samsung

**Files:** Create `SamsungTv.kt`, `SamsungTvTest.kt`

**Interfaces — Produces:** `object SamsungTv` con `identify(host, restPort = 8001): TvInfo?` y `connect(host, identity, saved, listener, securePort = 8002, plainPort = 8001): SmartTv`, con los mismos tipos que `LgTv`.

Protocolo:
- `identify`: `GET http://TV:8001/api/v2/`, 2 s y 64 KiB como máximo. Es un TV si `device.type` es `Samsung SmartTV`. `id` = `device.id`, nombre = `device.name`, MAC = `device.wifiMac`.
- `device.TokenAuthSupport == "true"` → `wss` 8002; si no, `ws` 8001.
- Ruta: `/api/v2/channels/samsung.remote.control?name=<base64 URL-encoded de "Control TV">`, más `&token=` si hay uno.
- `ms.channel.connect` = listo; guardar `data.token` si viene, también en reconexiones. `ms.channel.unauthorized` o `ms.channel.timeOut` → `NotAllowed`. Espera: 60 s sin token guardado, 8 s con él.
- Tecla: `{"method":"ms.remote.control","params":{"Cmd":"Click","DataOfCmd":"KEY_HOME","Option":"false","TypeOfRemote":"SendRemoteKey"}}`.
- Texto: `Cmd` = base64 UTF-8, `DataOfCmd` = `base64`, `TypeOfRemote` = `SendInputString`.
- App: `ms.channel.emit` con `event: ed.apps.launch`, `to: host`, `data: {action_type: DEEP_LINK, appId, metaTag: ""}`. `open` devuelve `true`: el TV no avisa.
- Teclas: `OK y ENTER→KEY_ENTER, BACK→KEY_RETURN, HOME, MENU, POWER, MUTE, GUIDE→KEY_*, VOLUME_UP→KEY_VOLUP, VOLUME_DOWN→KEY_VOLDOWN, CHANNEL_UP→KEY_CHUP, CHANNEL_DOWN→KEY_CHDOWN, INPUT→KEY_SOURCE, REWIND→KEY_REWIND, FORWARD→KEY_FF`, dígitos `KEY_0…9`; `PLAY_PAUSE` alterna `KEY_PAUSE` y `KEY_PLAY`; `DELETE` y `SEARCH` se ignoran.
- Apps: YouTube `111299001912`, Netflix `3201907018807`, Prime Video `3201910019365`, Disney+ `3201901017640`. **Por confirmar en un TV real.**
- `features` vacío.

- [x] Pruebas: `identifiesTv`; `ignoresOtherDevices`; `savesToken`; `sendsSavedToken`; `replacesToken`; `deniedThrowsNotAllowed`; `usesPlainWithoutTokenSupport`; `neverDowngrades`; `everyKeyIsMappedOrIgnored`; `typesUnicode`; `closedByTvNotifiesOnce`.
- [x] Ejecutar `--tests '*SamsungTvTest'` → falla; implementar; ejecutar → pasa. Commit: `Controla televisores Samsung`.

### Task 5: Encontrar y guardar

**Files:** Modify `TvTls.kt` (`TvInfo`), `Finder.kt`, `SavedTvs.kt`, `AppModel.addByIp`; Test `CoreTest.kt`

**Interfaces — Produces:** `TvInfo(id, name, host, brand: Brand = Brand.ANDROID)`; `Tv(..., brand: Brand = Brand.ANDROID, credentials: Credentials? = null)`; `Finder.identify(host): TvInfo?`, que prueba Android TV, LG y Samsung en ese orden y lo usa también `addByIp`.

- [x] En `core`, probar que `LgTv.identify` y `SamsungTv.identify` devuelven `null` ante un servidor HTTP ajeno, uno mudo y un puerto cerrado, en menos de 5 s.
- [x] `Finder.neighbours`: comprobar 6467, 3001, 3000 y 8001 dentro del `Semaphore(48)` actual e identificar solo donde responda alguno. El anuncio mDNS queda igual.
- [x] `SavedTvs`: leer los campos nuevos con `opt…`; una lista guardada por la 1.1.1 carga como `ANDROID`.
- [x] `./gradlew :core:test :app:assembleDebug` → pasa. Commit: `Encuentra y guarda televisores LG y Samsung`.

### Task 6: Vincular, conectar y encender

**Files:** Modify `AppModel.kt`

**Interfaces — Produces:** `PairStep.APPROVE`; `UiState.features: Set<Feature>`; `TvApp.stream: StreamApp`; `private var smart: SmartTv?`.

- [x] `startPairing`: con LG o Samsung, paso `APPROVE` y `connect(saved = null)` en `io`; al terminar, guardar las `Credentials` y abrir. `NotAllowed` → «No se aceptó el permiso. Toca «Intentar de nuevo» y elige «Permitir» en el televisor.» Volver atrás cierra la conexión pendiente.
- [x] `link`: bucle propio `linkSmart(tv)` con la misma espera entre intentos y la misma búsqueda de IP nueva. Guardar las credenciales si cambian. `NotAllowed` → `startPairing`; `TvIdentityChanged` → como hoy.
- [x] Con `Feature.MOUSE`, `pointer = PointerState.Ready`; `movePointer`, `click`, `holdClick`, `scroll`, `press`, `digit`, `open` y `type` van a `smart` cuando exista. El mouse no puede escribir en la red desde el hilo principal: usar una cola que sume los movimientos pendientes.
- [x] `press(Key.POWER)` sin conexión y con MAC → `wakeOnLan` y el aviso «Intentando encender el televisor. Si no enciende, activa en sus ajustes el encendido por Wi-Fi.»
- [x] `unlink` cierra `smart`.
- [x] Comprobar en el emulador con `FakeWs` en modo LG y Samsung: vincular, rechazar, botones, apagar el simulado (→ «Reintentando») y encenderlo (→ «Conectado»). Repetir con `FakeTv` para Android TV. Commit: `Conecta televisores LG y Samsung desde la app`.

### Task 7: Interfaz

**Files:** Modify `ui/App.kt`, `ui/ControlScreen.kt`, `ui/TouchTab.kt`, `ui/TypeTab.kt`, `ui/Manual.kt`, `ui/About.kt`

- [x] `PairScreen` en `APPROVE`: «Acepta el aviso que aparece en el televisor», indicador de espera y botón «Intentar de nuevo»; sin casillas de código ni teclado.
- [x] LG y Samsung: ocultar `TalkButton`, las invitaciones a activar el mouse y la guía de depuración. Sin `MOUSE`, `TouchTab` queda en «Deslizar» y sin selector. Sin `DELETE`, ocultar «Borrar».
- [x] La marca se ve en cada fila de la lista: «LG · 192.168.1.50». Al olvidar un LG o Samsung: «Para volver a usarlo tendrás que aceptar otra vez el aviso en el televisor.»
- [x] Añadir las licencias nuevas a `About.kt`.
- [x] Capturas en el emulador de las tres marcas; Android TV debe verse igual que antes. Commit: `Adapta el control a cada marca`.

### Task 8: Televisores reales y anuncio

**Necesita un LG y un Samsung. Sin ellos, el trabajo se queda en la Tarea 7 y no se publica como compatible.**

- [ ] En cada TV, anotar modelo y año, y comprobar: aparece en la lista; aviso y vínculo; reconexión sin volver a preguntar; cada botón; texto con ñ y tildes en YouTube y en el navegador; las cuatro apps; apagar y encender. En LG, además: mouse, dirección del desplazamiento, arrastre, volumen y qué registro aceptó.
- [ ] Escribir: en un campo normal, en YouTube, dos textos seguidos (¿Samsung reemplaza el primero?), y «Aceptar» con el teclado abierto y cerrado.
- [ ] Mouse de LG: 5 minutos sin tocarlo y volver a usarlo; velocidad; menú de ajustes, Netflix y YouTube; un modelo sin Magic Remote.
- [ ] Encendido: a los 10 segundos, a los 10 minutos y al día siguiente de apagarlo; por cable y por Wi-Fi.
- [ ] Dos celulares vinculados al mismo TV, usados por turnos y a la vez.
- [ ] Corregir teclas e identificadores de apps, con su prueba.
- [ ] Por cada marca comprobada, actualizar `README.md`, `ui/Guide.kt:227`, `ui/Manual.kt:53`, `ui/App.kt:81` y `:116`, el manual en PDF y `docs/play/`.
- [ ] Commit: `Anuncia la compatibilidad comprobada`.
