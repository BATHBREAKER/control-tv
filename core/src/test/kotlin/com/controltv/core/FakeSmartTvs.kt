package com.controltv.core

import org.json.JSONObject
import java.io.File

/**
 * Un LG, un Samsung y un VIDAA simulados para probar la app en el emulador: `FakeSmartTvs <carpeta>`. Escribe en pantalla lo que reciben.
 * Si existe `<carpeta>/rechazo`, niegan el permiso; con `<carpeta>/apagado`, cortan todo. Con `<carpeta>/mudo`, el LG acepta la conexión y no contesta; con `<carpeta>/nuevo`, el VIDAA rechaza como los que piden código. Aceptan a los 4 segundos. No la ejecuta Gradle.
 */
object FakeSmartTvs {
    private lateinit var folder: File
    private fun has(name: String) = File(folder, name).exists()
    private fun log(text: String) = println(text.trim().replace("\n", " ")).also { System.out.flush() }

    @JvmStatic fun main(args: Array<String>) {
        folder = File(args[0])
        val identity = Identity.loadOrCreate(folder)
        if (args.getOrNull(1) != "colgado") FakeWs(identity, 3001) { lg() }
        else java.net.ServerSocket(3001, 50, java.net.InetAddress.getLoopbackAddress())   // acepta y no contesta ni al cifrado
        FakeWs(identity, 8002) { samsung() }
        val info = """{"device":{"type":"Samsung SmartTV","id":"uuid:sam","name":"Samsung Cuarto","wifiMac":"aa:bb:cc:dd:ee:01","TokenAuthSupport":"true"}}"""
        FakeWs(port = 8001, answer = { if (has("apagado")) "" else "HTTP/1.1 200 OK\r\nContent-Length: ${info.length}\r\n\r\n$info" }) { }
        FakeVidaa(VidaaTv.PORT, { if (has("apagado")) null else if (has("nuevo")) 5 else 0 }, log = { topic, text -> log("VIDAA ${topic.substringAfterLast('/')} $text") }).also { tv ->
            Thread { while (true) { if (has("apagado") || has("nuevo")) tv.drop(); Thread.sleep(200) } }.apply { isDaemon = true }.start()
        }
        log("listos")
        Thread.currentThread().join()
    }

    private fun FakeWs.Connection.dieWhenOff() = Thread { while (!has("apagado")) Thread.sleep(200); end() }.apply { isDaemon = true }.start()

    private fun FakeWs.Connection.lg() {
        if (has("apagado")) return
        dieWhenOff()
        if (has("mudo")) { while (receive() != null) Unit; return }
        if (path == "/boton") { while (true) log("LG " + (receive() ?: return)) }
        while (true) {
            val got = JSONObject(receive() ?: return)
            val id = got.getString("id")
            fun reply(type: String, payload: String) = send("""{"id":"$id","type":"$type","payload":$payload}""")
            val uri = got.optString("uri").removePrefix("ssap://")
            when {
                got.getString("type") == "hello" -> reply("hello", """{"deviceOS":"webOS","deviceUUID":"uuid-lg"}""")
                got.getString("type") == "register" -> {
                    if (got.getJSONObject("payload").optString("client-key") != "clave") {
                        log("LG pide permiso")
                        reply("response", """{"pairingType":"PROMPT"}""")
                        Thread.sleep(4000)
                        if (has("rechazo")) { send("""{"id":"$id","type":"error","error":"403 User rejected"}"""); continue }
                    }
                    log("LG vinculado")
                    reply("registered", """{"client-key":"clave"}""")
                }
                uri == "system/getSystemInfo" -> reply("response", """{"modelName":"OLED55C1"}""")
                uri.endsWith("getPointerInputSocket") -> reply("response", """{"socketPath":"wss://127.0.0.1:3001/boton"}""")
                uri == "audio/getVolume" -> reply("response", """{"volume":12,"muted":false}""")
                uri.endsWith("getinfo") -> reply("response", """{"wifiInfo":{"macAddress":"aa:bb:cc:dd:ee:02"}}""")
                else -> { log("LG $uri ${got.optJSONObject("payload")}"); reply("response", """{"returnValue":true}""") }
            }
        }
    }

    private fun FakeWs.Connection.samsung() {
        if (has("apagado")) return
        dieWhenOff()
        if (!path.endsWith("token=77")) {
            log("SAMSUNG pide permiso")
            Thread.sleep(4000)
            if (has("rechazo")) { send("""{"event":"ms.channel.unauthorized"}"""); return }
        }
        log("SAMSUNG vinculado")
        send("""{"event":"ms.channel.connect","data":{"token":"77"}}""")
        while (true) log("SAMSUNG " + JSONObject(receive() ?: return).get("params"))
    }
}
