package com.controltv.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Televisores LG con webOS. El registro está adaptado de aiowebostv (Apache 2.0). */
object LgTv {
    private const val SECURE_PORT = 3001
    private const val PLAIN_PORT = 3000
    private const val ANSWER_MS = 5000
    private const val APPROVAL_MS = 60_000

    /** Aceptó el registro, pero no deja usar los botones. */
    private class NoButtons : IOException("El televisor no permitió los botones")

    fun identify(host: String, identity: Identity, securePort: Int = SECURE_PORT, plainPort: Int = PLAIN_PORT): TvInfo? {
        for (tls in listOf(true, false)) runCatching {
            WebSocket.connect(host, if (tls) securePort else plainPort, "/", tls, identity, null, 1500, 3000).use { socket ->
                val hello = ask(socket, "hello").optJSONObject("payload") ?: return@runCatching
                if (!hello.optString("deviceOS").equals("webOS", true)) return@runCatching
                val model = runCatching { ask(socket, "request", "system/getSystemInfo").getJSONObject("payload").getString("modelName") }.getOrNull()
                return TvInfo(hello.optString("deviceUUID").ifEmpty { "lg-$host" }, model?.let { "LG $it" } ?: "LG", host, Brand.LG)
            }
        }
        return null
    }

    /** Sin [saved] el TV muestra un aviso: espera hasta un minuto a que lo acepten. Cerrar lo que recibe [opened] cancela la espera. */
    fun connect(
        host: String, identity: Identity, saved: Credentials?, listener: SmartTv.Listener, securePort: Int = SECURE_PORT, plainPort: Int = PLAIN_PORT,
        opened: (Closeable) -> Unit = {},
    ): SmartTv {
        fun dial(tls: Boolean) = WebSocket.connect(host, if (tls) securePort else plainPort, "/", tls, identity, saved?.pin.takeIf { tls }, ANSWER_MS)
        fun start(signed: Boolean): SmartTv {
            var tls = true
            val socket = try { dial(true) } catch (e: Exception) {
                if (saved?.secure == true) throw e   // ya habló cifrado: nunca se baja
                tls = false
                dial(false)
            }
            try {
                opened(socket)
                val key = register(socket, saved?.secret, signed)
                val pin = socket.peer?.let(TvTls::fingerprint)
                val input = openInput(socket, host, if (tls) securePort else null, identity, pin)
                try {
                    val macs = runCatching { macsIn(ask(socket, "request", "com.webos.service.connectionmanager/getinfo").getJSONObject("payload")) }.getOrDefault(emptyList())
                    return Link(socket, input, Credentials(key, pin, tls, macs.ifEmpty { saved?.macs.orEmpty() }), listener)
                } catch (e: Exception) { input.close(); throw e }
            } catch (e: Exception) { socket.close(); throw e }
        }
        return try { start(false) } catch (_: NoButtons) { start(true) }
    }

    private fun openInput(socket: WebSocket, host: String, securePort: Int?, identity: Identity, pin: String?): WebSocket {
        val answer = ask(socket, "request", "com.webos.service.networkinput/getPointerInputSocket")
        val address = answer.optJSONObject("payload")?.optString("socketPath").orEmpty()
        if (address.isEmpty()) throw NoButtons()
        val uri = try { URI(address) } catch (_: Exception) { throw IOException("dirección inválida") }
        // Del TV solo se toma la ruta: siempre se llama al mismo equipo y con el mismo cifrado.
        val port = if (securePort != null && uri.scheme != "wss" || uri.port < 0) securePort ?: PLAIN_PORT else uri.port
        val path = uri.rawPath.ifEmpty { "/" } + (uri.rawQuery?.let { "?$it" } ?: "")
        return WebSocket.connect(host, port, path, securePort != null, identity, pin, ANSWER_MS)
    }

    /** Las dos: el TV solo despierta por la conexión que esté usando. */
    private fun macsIn(info: JSONObject) = listOf("wifiInfo", "wiredInfo").mapNotNull { info.optJSONObject(it)?.optString("macAddress")?.takeIf(::isMac) }

    /** Devuelve la clave con la que el TV reconocerá a este celular. */
    private fun register(socket: WebSocket, key: String?, signed: Boolean): String {
        ask(socket, "hello")
        ask(socket, "request", "system/getSystemInfo")   // webOS reciente lo exige antes de registrarse
        var answer = ask(socket, "register", payload = registration(key, signed))
        // Sin firma algunos TV lo rechazan de entrada; entonces se usa el registro firmado que publican los proyectos abiertos.
        if (answer.optString("type") == "error" && !signed) answer = ask(socket, "register", payload = registration(key, true))
        if (answer.optString("type") == "error" && key != null) throw IOException("El televisor aún no está listo")
        if (answer.optString("type") == "response") {
            if (key != null) throw NotAllowed()   // olvidó la clave: se vuelve a vincular, con explicación en pantalla
            socket.timeoutMs = APPROVAL_MS
            answer = try { JSONObject(socket.receive()) } catch (_: SocketTimeoutException) { throw NotAllowed() }
            socket.timeoutMs = ANSWER_MS
        }
        if (answer.optString("type") != "registered") throw NotAllowed()
        return answer.optJSONObject("payload")?.optString("client-key")?.takeIf(String::isNotEmpty) ?: key ?: throw NotAllowed()
    }

    private fun request(id: String, type: String, uri: String?, payload: JSONObject) =
        JSONObject().put("id", id).put("type", type).put("payload", payload).apply { if (uri != null) put("uri", "ssap://$uri") }.toString()

    /** Pregunta y espera la respuesta, antes de que haya un hilo escuchando. */
    private fun ask(socket: WebSocket, type: String, uri: String? = null, payload: JSONObject = JSONObject()): JSONObject {
        val id = uri ?: type
        socket.send(request(id, type, uri, payload))
        repeat(20) { JSONObject(socket.receive()).let { if (it.optString("id") == id) return it } }
        throw IOException("El televisor no respondió")
    }

    private class Link(private val socket: WebSocket, private val input: WebSocket, override val credentials: Credentials, private val listener: SmartTv.Listener) : SmartLink(listener) {
        private val answers = ConcurrentHashMap<String, CompletableFuture<JSONObject>>()
        private val ids = AtomicInteger()
        private val hand = Executors.newSingleThreadExecutor { Thread(it, "tv-mouse").apply { isDaemon = true } }
        private var playing = true
        private var dx = 0
        private var dy = 0
        private var held = false
        @Volatile private var typing = false
        @Volatile private var power = "Active"

        init {
            listen(socket, onMessage = ::handle)
            // El SDK de LG no exige respuesta al latido en esta conexión; si el TV se apaga, lo nota la otra.
            listen(input, beat = false) {}
            socket.send(request(VOLUME, "subscribe", "audio/getVolume", JSONObject()))
            socket.send(request(KEYBOARD, "subscribe", "com.webos.service.ime/registerRemoteKeyboard", JSONObject()))
            socket.send(request(POWER, "subscribe", "com.webos.service.tvpower/power/getPowerState", JSONObject()))
        }

        private fun handle(text: String) {
            val message = runCatching { JSONObject(text) }.getOrNull() ?: return
            val id = message.optString("id")
            val payload = message.optJSONObject("payload")
            when (id) {
                VOLUME -> volume(payload ?: return)
                KEYBOARD -> payload?.optJSONObject("currentWidget")?.let { typing = it.optBoolean("focus") }
                POWER -> payload?.optString("state")?.takeIf(String::isNotEmpty)?.let { power = it }
                else -> answers.remove(id)?.complete(message)
            }
        }

        private fun volume(payload: JSONObject) {
            val status = payload.optJSONObject("volumeStatus") ?: payload
            val level = status.optInt("volume", -1)
            if (level >= 0) listener.onVolume(level, status.optBoolean("muteStatus", status.optBoolean("muted", status.optBoolean("mute"))))
        }

        private fun order(uri: String, payload: JSONObject = JSONObject()) = socket.send(request("o${ids.incrementAndGet()}", "request", uri, payload))

        override fun press(key: Key) {
            when (key) {
                Key.POWER -> when (power) {
                    "Active Standby", "Suspend", "Power Off" -> { order("system/turnOn"); credentials.macs.forEach { runCatching { wakeOnLan(it) } } }
                    "Screen Off" -> order("com.webos.service.tvpower/power/turnOnScreen")
                    else -> order("system/turnOff")
                }
                Key.ENTER -> order("com.webos.service.ime/sendEnterKey")
                Key.DELETE -> order("com.webos.service.ime/deleteCharacters", JSONObject().put("count", 1))
                Key.PLAY_PAUSE -> { button(if (playing) "PAUSE" else "PLAY"); playing = !playing }
                Key.OK -> button("ENTER")
                Key.INPUT -> button("INPUT_HUB")
                Key.FORWARD -> button("FASTFORWARD")
                Key.VOLUME_UP, Key.VOLUME_DOWN, Key.CHANNEL_UP, Key.CHANNEL_DOWN -> button(key.name.replace("_", ""))
                Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT, Key.HOME, Key.BACK, Key.MENU, Key.MUTE, Key.REWIND, Key.GUIDE -> button(key.name)
                Key.SEARCH -> {}
            }
        }

        override fun digit(number: Int) = button("$number")

        override fun type(text: String): Boolean {
            order("com.webos.service.ime/insertText", JSONObject().put("text", text).put("replace", 0))
            return typing
        }

        override fun open(app: StreamApp): Boolean {
            val name = when (app) {
                StreamApp.YOUTUBE -> "youtube.leanback.v4"
                StreamApp.NETFLIX -> "netflix"
                StreamApp.PRIME -> "amazon"
                StreamApp.DISNEY -> "com.disney.disneyplus-prod"
            }
            val id = "a${ids.incrementAndGet()}"
            val answer = CompletableFuture<JSONObject>()
            answers[id] = answer
            try {
                socket.send(request(id, "request", "com.webos.applicationManager/launch", JSONObject().put("id", name)))
                val got = answer.get(ANSWER_MS.toLong(), TimeUnit.MILLISECONDS)
                return got.optString("type") != "error" && got.optJSONObject("payload")?.optBoolean("returnValue", true) != false
            } finally {
                answers.remove(id)
            }
        }

        private fun button(name: String) = write("type:button\nname:$name\n\n")
        override fun click() = write("type:click\n\n")
        override fun scroll(steps: Int) = write("type:scroll\ndx:0\ndy:$steps\n\n")

        /** Si la red va lenta, los movimientos se suman en vez de hacer fila. */
        override fun move(dx: Int, dy: Int) {
            val waiting = synchronized(hand) { (this.dx != 0 || this.dy != 0).also { this.dx += dx; this.dy += dy } }
            if (!waiting) later {
                val message = synchronized(hand) { moved(this.dx, this.dy).also { this.dx = 0; this.dy = 0 } }
                input.send(message)
            }
        }

        override fun hold(down: Boolean) {
            later { synchronized(hand) { held = down }; if (!down) input.send(moved(0, 0)) }
        }

        private fun moved(dx: Int, dy: Int) = "type:move\ndx:$dx\ndy:$dy\ndown:${if (held) 1 else 0}\n\n"
        private fun write(message: String) = later { input.send(message) }

        /** En orden y fuera de la pantalla. Si falla, quien escucha la conexión ya avisa. */
        private fun later(action: () -> Unit) {
            try { hand.execute { runCatching(action) } } catch (_: RejectedExecutionException) {}
        }

        override fun release() {
            hand.shutdownNow()
            runCatching { socket.close() }
            runCatching { input.close() }
        }
    }

    private const val VOLUME = "volumen"
    private const val KEYBOARD = "teclado"
    private const val POWER = "encendido"

    private val OPEN = listOf(
        "LAUNCH", "LAUNCH_WEBAPP", "APP_TO_APP", "CLOSE", "TEST_OPEN", "TEST_PROTECTED", "CONTROL_AUDIO", "CONTROL_DISPLAY", "CONTROL_INPUT_JOYSTICK",
        "CONTROL_INPUT_MEDIA_RECORDING", "CONTROL_INPUT_MEDIA_PLAYBACK", "CONTROL_INPUT_TV", "CONTROL_POWER", "CONTROL_TV_SCREEN", "READ_APP_STATUS",
        "READ_CURRENT_CHANNEL", "READ_INPUT_DEVICE_LIST", "READ_NETWORK_STATE", "READ_RUNNING_APPS", "READ_TV_CHANNEL_LIST", "WRITE_NOTIFICATION_TOAST",
        "READ_POWER_STATE", "READ_COUNTRY_INFO", "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD", "READ_INSTALLED_APPS", "READ_SETTINGS",
    )
    /** Van firmados: cambiar una letra invalida la firma. */
    private val SIGNED = listOf(
        "TEST_SECURE", "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD", "READ_INSTALLED_APPS", "READ_LGE_SDX", "READ_NOTIFICATIONS", "SEARCH", "WRITE_SETTINGS",
        "WRITE_NOTIFICATION_ALERT", "CONTROL_POWER", "READ_CURRENT_CHANNEL", "READ_RUNNING_APPS", "READ_UPDATE_INFO", "UPDATE_FROM_REMOTE_APP",
        "READ_LGE_TV_INPUT_EVENTS", "READ_TV_CURRENT_TIME",
    )
    private const val SIGNATURE =
        "eyJhbGdvcml0aG0iOiJSU0EtU0hBMjU2Iiwia2V5SWQiOiJ0ZXN0LXNpZ25pbmctY2VydCIsInNpZ25hdHVyZVZlcnNpb24iOjF9.hrVRgjCwXVvE2OOSpDZ58hR" +
            "+59aFNwYDyjQgKk3auukd7pcegmE2CzPCa0bJ0ZsRAcKkCTJrWo5iDzNhMBWRyaMOv5zWSrthlf7G128qvIlpMT0YNY+n/FaOHE73uLrS/g7swl3/qH/BGFG2Hu4" +
            "RlL48eb3lLKqTt2xKHdCs6Cd4RMfJPYnzgvI4BNrFUKsjkcu+WD4OO2A27Pq1n50cMchmcaXadJhGrOqH5YmHdOCj5NSHzJYrsW0HPlpuAx/ECMeIZYDh6RMqaFM" +
            "2DXzdKX9NmmyqzJ3o/0lkk/N97gfVRLW5hA29yeAwaCViZNCP8iC9aO0q9fQojoa7NQnAtw=="

    private fun registration(key: String?, signed: Boolean): JSONObject {
        val manifest = JSONObject().put("appVersion", "1.1").put("manifestVersion", 1)
        if (signed) {
            manifest.put("permissions", JSONArray(OPEN))
                .put("signatures", JSONArray().put(JSONObject().put("signature", SIGNATURE).put("signatureVersion", 1)))
                .put(
                    "signed",
                    JSONObject().put("appId", "com.lge.test").put("created", "20140509").put("vendorId", "com.lge").put("serial", "2f930e2d2cfe083771f68e4fe7bb07")
                        .put("localizedAppNames", JSONObject().put("", "LG Remote App").put("ko-KR", "리모컨 앱").put("zxx-XX", "ЛГ Rэмotэ AПП"))
                        .put("localizedVendorNames", JSONObject().put("", "LG Electronics")).put("permissions", JSONArray(SIGNED)),
                )
        } else manifest.put("permissions", JSONArray((OPEN + SIGNED).distinct().sorted()))
        return JSONObject().put("forcePairing", false).put("pairingType", "PROMPT").put("manifest", manifest).apply { if (key != null) put("client-key", key) }
    }
}
