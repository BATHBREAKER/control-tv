package com.controltv.core

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Prueba manual contra un televisor real: `LiveTv <carpeta> <ip> pair|remote|open <enlace>|voice <audio>|mouse [scrcpy-server]`. No la ejecuta Gradle. */
object LiveTv {
    private val start = System.nanoTime()
    private fun log(text: String) = println("%.1fs %s".format((System.nanoTime() - start) / 1e9, text))

    @JvmStatic fun main(args: Array<String>) {
        val folder = File(args[0])
        val host = args[1]
        val identity = Identity.loadOrCreate(folder)
        val pinFile = File(folder, "pin")
        if (args[2] == "pair") {
            log("${TvTls.identify(host, identity)}")
            Pairing.start(host, identity, "Control TV (${folder.name})").use { pairing ->
                log("código en pantalla")
                val codeFile = File(folder, "code")
                repeat(4500) { if (!codeFile.exists()) Thread.sleep(200) }
                val code = codeFile.readText().trim()
                val wrong = (if (code[0] == '0') "1" else "0") + code.drop(1)
                log("código errado rechazado: " + (runCatching { pairing.finish(wrong) }.exceptionOrNull() is WrongCode))
                pinFile.writeText(pairing.finish(code))
                log("vinculado")
            }
            return
        }
        val ready = CountDownLatch(1)
        val remote = Remote.connect(host, identity, pinFile.readText(), object : Remote.Listener {
            override fun onReady() { log("control listo"); ready.countDown() }
            override fun onVolume(level: Int, max: Int, muted: Boolean) = log("volumen $level/$max silencio=$muted")
            override fun onPower(on: Boolean) = log("encendido=$on")
            override fun onClosed(error: Exception) = log("cerrado: $error")
        })
        check(ready.await(8, TimeUnit.SECONDS)) { "sin respuesta" }
        log("acepta voz: ${remote.canTalk}")
        if (args[2] == "look") return remote.close()
        log("certificado ajeno rechazado: " + runCatching { TvTls.connect(host, TvTls.REMOTE_PORT, identity, "00") }.isFailure)
        if (args[2] == "remote") {
            for (key in listOf(Key.VOLUME_DOWN, Key.VOLUME_UP)) { remote.press(key); Thread.sleep(1200) }
            args.getOrNull(3)?.let { log("campo de texto=${remote.hasTextField} texto=" + Typing.send(it, remote, null)) }
            Thread.sleep(1500)
        } else if (args[2] == "open") {
            remote.launch(args[3]); Thread.sleep(3000)
        } else if (args[2] == "voice") {
            val audio = File(args[3]).readBytes()   // PCM de 16 bits, mono, 8000 Hz
            val voice = remote.startVoice()
            log("el TV escucha")
            for (from in audio.indices step 1600) {
                if (voice.ended) { log("el TV dejó de escuchar"); break }
                audio.copyOfRange(from, minOf(from + 1600, audio.size)).let { voice.write(it, it.size) }
                Thread.sleep(100)
            }
            voice.end(); log("voz enviada"); Thread.sleep(6000)
        } else {
            val adb = Adb.connect(host, identity, "ControlTV@prueba") { log("EL TV PREGUNTA: aceptar en pantalla") }
            log("adb: " + adb.shell("getprop ro.product.model").trim())
            val pointer = Pointer.start(adb, File(args[3]).readBytes()) { log("mouse cerrado") }
            log("mouse listo")
            repeat(80) { pointer.move(-20, -20); Thread.sleep(8) }
            val before = System.nanoTime()
            repeat(300) { pointer.move(2, 1); Thread.sleep(5) }
            log("300 movimientos en ${(System.nanoTime() - before) / 1_000_000} ms")
            args.getOrNull(4)?.let { log("campo de texto=${remote.hasTextField} texto=" + Typing.send(it, remote, pointer)) }
            Thread.sleep(1500)
            pointer.close()
        }
        remote.close()
        log("fin")
    }
}
