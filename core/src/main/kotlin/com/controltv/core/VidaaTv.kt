package com.controltv.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** El televisor es de una versión que la app todavía no sabe manejar. */
class NotSupported : IOException("Versión de VIDAA sin soporte")

/**
 * Televisores con VIDAA, el sistema de Hisense, que también usan varios Riviera. Solo los que atienden sin cifrado ni código.
 * El usuario y la clave son los mismos en todos: vienen de fábrica.
 */
object VidaaTv {
    const val PORT = 36669
    private const val USER = "hisenseservice"
    private const val PASSWORD = "multimqttservice"
    private const val CODE_WAIT_MS = 1500L
    private const val APPS_WAIT_MS = 3000L

    /** No se conoce un dato que lo distinga siempre: si el router le cambia la IP, para la app es otro televisor. */
    fun identify(host: String, identity: Identity, port: Int = PORT): TvInfo? {
        val found = try { enter(host, identity, port, 1500).close(); true } catch (_: NotSupported) { true } catch (_: Exception) { false }
        return if (found) TvInfo("vidaa-$host", "Hisense o Riviera", host, Brand.VIDAA) else null
    }

    fun connect(host: String, identity: Identity, listener: SmartTv.Listener, port: Int = PORT, opened: (Closeable) -> Unit = {}): SmartTv {
        val mqtt = enter(host, identity, port, 5000)
        try {
            opened(mqtt)
            val link = Link(mqtt, clientName(identity), listener)
            if (link.asksCode()) { link.close(); throw NotSupported() }
            return link
        } catch (e: Exception) {
            mqtt.close()
            throw e
        }
    }

    /** Con forma de MAC, como lo espera el TV, y distinto en cada celular: con uno repetido, el TV echa al anterior. */
    private fun clientName(identity: Identity) = TvTls.fingerprint(identity.certificate).take(12).uppercase().chunked(2).joinToString(":") + "\$normal"

    private fun enter(host: String, identity: Identity, port: Int, limitMs: Int): Mqtt = try {
        Mqtt.connect(host, port, clientName(identity), USER, PASSWORD, limitMs)
    } catch (e: Mqtt.Refused) {
        throw if (e.code == 3) e else NotSupported()   // 3: no disponible por ahora
    } catch (e: java.net.ConnectException) {
        throw e
    } catch (e: IOException) {
        throw if (isSecure(host, identity, port, limitMs)) NotSupported() else e
    }

    /** Los más nuevos solo aceptan conexiones cifradas: presentan su certificado aunque después rechacen el nuestro. */
    private fun isSecure(host: String, identity: Identity, port: Int, limitMs: Int): Boolean {
        var secure = false
        runCatching { TvTls.connect(host, port, identity, null, limitMs) { secure = true }.close() }
        return secure
    }

    private class Link(private val mqtt: Mqtt, private val client: String, listener: SmartTv.Listener) : SmartLink(listener) {
        override val credentials = Credentials(null, null, false)
        private var playing = true
        @Volatile private var apps: JSONArray? = null
        private val appsHere = CountDownLatch(1)
        /** Se abre con lo primero que el TV conteste a este celular. */
        private val answered = CountDownLatch(1)
        @Volatile private var code = false

        init {
            mqtt.subscribe("/remoteapp/mobile/broadcast/#")
            mqtt.subscribe("/remoteapp/mobile/$client/#")
            ask("ui_service", "applist")
            ask("platform_service", "getvolume")
            listen({ mqtt.timeoutMs = it }, mqtt::ping) {
                val message = mqtt.receive()
                runCatching { hear(message, listener) }   // un mensaje raro no corta la conexión
            }
        }

        private fun hear(message: Mqtt.Message, listener: SmartTv.Listener) {
            when (message.topic.substringAfterLast('/')) {
                "authentication" -> { code = true; answered.countDown() }
                "applist" -> { apps = JSONArray(message.text); appsHere.countDown(); answered.countDown() }
                "volumechange" -> JSONObject(message.text).let { if (it.optInt("volume_type") == 0) listener.onVolume(it.getInt("volume_value"), it.optInt("mute") == 1) }
            }
        }

        fun asksCode(): Boolean { answered.await(CODE_WAIT_MS, TimeUnit.MILLISECONDS); return code }

        private fun ask(service: String, action: String, content: String = "") = mqtt.publish("/remoteapp/tv/$service/$client/actions/$action", content)
        private fun button(name: String) = ask("remote_service", "sendkey", "KEY_$name")

        override fun press(key: Key) {
            when (key) {
                Key.ENTER -> button("OK")
                Key.BACK -> button("RETURNS")
                Key.REWIND -> button("BACK")   // aunque lo parezca, no es «Atrás»
                Key.FORWARD -> button("FORWARDS")
                Key.INPUT -> button("SOURCE")
                Key.PLAY_PAUSE -> { button(if (playing) "PAUSE" else "PLAY"); playing = !playing }
                Key.VOLUME_UP, Key.VOLUME_DOWN, Key.CHANNEL_UP, Key.CHANNEL_DOWN -> button(key.name.replace("_", ""))
                Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT, Key.OK, Key.HOME, Key.MENU, Key.POWER, Key.MUTE, Key.GUIDE -> button(key.name)
                Key.DELETE, Key.SEARCH -> {}
            }
        }

        override fun digit(number: Int) = button("$number")

        /** Muchos lo ignoran y ninguno avisa. */
        override fun type(text: String): Boolean {
            ask("ui_service", "sendtext", JSONObject().put("text", text).toString())
            return false
        }

        override fun open(app: StreamApp): Boolean {
            val names = when (app) {
                StreamApp.YOUTUBE -> listOf("youtube")
                StreamApp.NETFLIX -> listOf("netflix")
                StreamApp.PRIME -> listOf("prime video", "amazon prime video", "amazon", "amazon prime")
                StreamApp.DISNEY -> listOf("disney+", "disney plus")
            }
            if (apps == null) { ask("ui_service", "applist"); appsHere.await(APPS_WAIT_MS, TimeUnit.MILLISECONDS) }
            val list = apps ?: throw IOException("El televisor no dijo qué apps tiene")
            val found = (0 until list.length()).mapNotNull(list::optJSONObject).find { it.optString("name").trim().lowercase() in names && !it.optBoolean("isunInstalled") } ?: return false
            val order = JSONObject()
            for (field in listOf("appId", "name", "url", "urlType", "storeType")) if (found.has(field)) order.put(field, found.get(field))
            ask("ui_service", "launchapp", order.toString())
            return true
        }

        override fun release() { runCatching { mqtt.close() } }
    }
}
