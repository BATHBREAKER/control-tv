package com.controltv.core

import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.Base64

/** Televisores Samsung con Tizen, de 2016 en adelante. */
object SamsungTv {
    private const val SECURE_PORT = 8002
    private const val PLAIN_PORT = 8001
    private const val APPROVAL_MS = 60_000L
    /** Un TV ya vinculado puede tardar en arrancar, o volver a preguntar si está configurado así. */
    internal var knownMs = 30_000L

    fun identify(host: String, restPort: Int = PLAIN_PORT): TvInfo? = describe(host, restPort)?.let { tv ->
        TvInfo(tv.optString("id").ifEmpty { "samsung-$host" }, tv.optString("name").trim().take(60).ifEmpty { "Samsung" }, host, Brand.SAMSUNG)
    }

    /** Sin [saved] el TV muestra un aviso: espera hasta un minuto a que lo acepten. Cerrar lo que recibe [opened] cancela la espera. */
    fun connect(
        host: String, identity: Identity, saved: Credentials?, listener: SmartTv.Listener, securePort: Int = SECURE_PORT, plainPort: Int = PLAIN_PORT,
        opened: (Closeable) -> Unit = {},
    ): SmartTv {
        val tv = describe(host, plainPort)
        if (tv == null && saved == null) throw IOException("El televisor no respondió")
        val secure = saved?.secure == true || tv?.optString("TokenAuthSupport") == "true"
        val name = URLEncoder.encode(Base64.getEncoder().encodeToString("Control TV ${TvTls.fingerprint(identity.certificate).take(4).uppercase()}".toByteArray()), "UTF-8")
        val path = "/api/v2/channels/samsung.remote.control?name=$name" + (saved?.secret?.let { "&token=" + URLEncoder.encode(it, "UTF-8") } ?: "")
        val socket = WebSocket.connect(host, if (secure) securePort else plainPort, path, secure, identity, saved?.pin.takeIf { secure })
        try {
            opened(socket)
            val token = try { awaitAnswer(socket, if (saved == null) APPROVAL_MS else knownMs) } catch (e: SocketTimeoutException) {
                throw if (saved == null) NotAllowed() else e
            } ?: saved?.secret
            val macs = listOfNotNull(tv?.optString("wifiMac")?.takeIf(::isMac)).ifEmpty { saved?.macs.orEmpty() }
            return Link(host, plainPort, socket, Credentials(token, socket.peer?.let(TvTls::fingerprint), secure, macs), listener)
        } catch (e: Exception) {
            socket.close()
            throw e
        }
    }

    /** Devuelve la clave nueva, si el TV dio una. */
    private fun awaitAnswer(socket: WebSocket, limitMs: Long): String? {
        val end = System.nanoTime() + limitMs * 1_000_000
        while (true) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) throw SocketTimeoutException()
            socket.timeoutMs = left.toInt().coerceAtLeast(1)
            val message = JSONObject(socket.receive())
            when (message.optString("event")) {
                "ms.channel.connect" -> return message.optJSONObject("data")?.optString("token")?.takeIf(String::isNotEmpty)
                "ms.channel.unauthorized", "ms.channel.timeOut" -> throw NotAllowed()
            }
        }
    }

    /** Lo que el TV cuenta de sí mismo; null si no es un Samsung. */
    private fun describe(host: String, port: Int): JSONObject? = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 1500)
            socket.getOutputStream().write("GET /api/v2/ HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n".toByteArray())
            val answer = ByteArray(64 * 1024)
            var size = 0
            val end = System.nanoTime() + 2_000_000_000
            // No todos cierran al terminar: se lee hasta que el texto esté completo.
            while (size < answer.size) {
                socket.soTimeout = ((end - System.nanoTime()) / 1_000_000).toInt().coerceAtLeast(1)
                val n = socket.getInputStream().read(answer, size, answer.size - size)
                if (n < 0 || System.nanoTime() > end) break
                size += n
                runCatching { JSONObject(body(answer.copyOf(size))) }.getOrNull()?.let { all ->
                    return@runCatching all.optJSONObject("device")?.takeIf { it.optString("type") == "Samsung SmartTV" }
                }
            }
            null
        }
    }.getOrNull()

    /** 200 si la app está instalada, 404 si no; null si el TV no contestó. */
    private fun appStatus(host: String, port: Int, id: String): Int? = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 1000)
            socket.soTimeout = 1000
            socket.getOutputStream().write("GET /api/v2/applications/$id HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n".toByteArray())
            String(socket.getInputStream().readExactly(12)).substring(9).toInt()
        }
    }.getOrNull()

    private fun body(answer: ByteArray): String {
        val text = String(answer, Charsets.ISO_8859_1)   // un carácter por byte, para poder contar
        val head = text.substringBefore("\r\n\r\n", "")
        var rest = text.substring(head.length + 4)
        if (head.contains(Regex("(?i)transfer-encoding:\\s*chunked"))) {
            val whole = StringBuilder()
            while (true) {
                val length = rest.substringBefore("\r\n").substringBefore(';').trim().toInt(16)
                if (length == 0) break
                val from = rest.indexOf("\r\n") + 2
                whole.append(rest, from, from + length)
                rest = rest.substring(from + length + 2)
            }
            rest = whole.toString()
        }
        return String(rest.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
    }

    private class Link(private val host: String, private val restPort: Int, private val socket: WebSocket, override val credentials: Credentials, listener: SmartTv.Listener) : SmartLink(listener) {
        private var playing = true

        /** El TV tiene su teclado abierto. Si ya lo estaba al conectar, no avisa. */
        @Volatile private var typing = false

        init {
            listen(socket) { text ->
                when (runCatching { JSONObject(text).optString("event") }.getOrNull()) {
                    "ms.remote.imeStart" -> typing = true
                    "ms.remote.imeEnd" -> typing = false
                }
            }
        }

        private fun send(method: String, params: JSONObject) = socket.send(JSONObject().put("method", method).put("params", params).toString())
        private fun control(kind: String, command: String, data: String) =
            JSONObject().put("Cmd", command).put("DataOfCmd", data).put("TypeOfRemote", kind)
        private fun button(name: String) = send("ms.remote.control", control("SendRemoteKey", "Click", "KEY_$name").put("Option", "false"))

        override fun press(key: Key) {
            when (key) {
                Key.OK -> button("ENTER")
                // Con el teclado abierto, ENTER escribiría la letra resaltada.
                Key.ENTER -> if (typing) send("ms.remote.control", JSONObject().put("TypeOfRemote", "SendInputEnd")) else button("ENTER")
                Key.BACK -> button("RETURN")
                Key.VOLUME_UP -> button("VOLUP")
                Key.VOLUME_DOWN -> button("VOLDOWN")
                Key.CHANNEL_UP -> button("CHUP")
                Key.CHANNEL_DOWN -> button("CHDOWN")
                Key.INPUT -> button("SOURCE")
                Key.FORWARD -> button("FF")
                Key.PLAY_PAUSE -> { button(if (playing) "PAUSE" else "PLAY"); playing = !playing }
                Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT, Key.HOME, Key.MENU, Key.POWER, Key.MUTE, Key.GUIDE, Key.REWIND -> button(key.name)
                Key.DELETE, Key.SEARCH -> {}
            }
        }

        override fun digit(number: Int) = button("$number")

        override fun type(text: String): Boolean {
            send("ms.remote.control", control("SendInputString", Base64.getEncoder().encodeToString(text.toByteArray()), "base64"))
            return typing
        }

        /** El número de cada app cambia según el año del TV: se pregunta cuál tiene. Si no contesta, se prueba con el más reciente. */
        override fun open(app: StreamApp): Boolean {
            val ids = when (app) {
                StreamApp.YOUTUBE -> listOf("111299001912")
                StreamApp.NETFLIX -> listOf("3201907018807", "11101200001")
                StreamApp.PRIME -> listOf("3201910019365", "3201512006785")
                StreamApp.DISNEY -> listOf("3201901017640", "3202009021709", "3202204027038")
            }
            val answers = ids.map { appStatus(host, restPort, it) }
            if (answers.all { it == 404 }) return false
            val id = ids[answers.indexOf(200).coerceAtLeast(0)]
            val data = JSONObject().put("action_type", "DEEP_LINK").put("appId", id).put("metaTag", "")
            send("ms.channel.emit", JSONObject().put("event", "ed.apps.launch").put("to", "host").put("data", data))
            return true
        }

        override fun release() { runCatching { socket.close() } }
    }
}
