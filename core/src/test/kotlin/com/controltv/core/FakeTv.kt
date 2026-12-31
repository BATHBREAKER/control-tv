package com.controltv.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Socket
import java.security.MessageDigest
import java.security.Principal
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.SSLEngine
import kotlin.concurrent.thread

/**
 * Televisor simulado para probar la app sin un TV: `FakeTv <carpeta> [novoz]`. Si existe `<carpeta>/depuracion`, acepta el mouse después de recibir un OK; con `<carpeta>/conocido`, sin preguntar. Si existe `<carpeta>/olvido`, rechaza al celular. Escribe en pantalla cada botón, enlace y
 * audio que recibe, y guarda la voz en `voz.pcm`. No la ejecuta Gradle.
 */
object FakeTv {
    private val names = Key.entries.associate { it.code to it.name }
    private fun log(text: String) = println(text).also { System.out.flush() }

    @JvmStatic fun main(args: Array<String>) {
        val folder = File(args[0])
        val voice = args.getOrNull(1) != "novoz"
        val identity = Identity.loadOrCreate(folder)
        thread { serve(TvTls.PAIRING_PORT, identity) { pair(it, identity) } }
        thread { debugging(folder) }
        serve(TvTls.REMOTE_PORT, identity) { control(it, voice, File(folder, "voz.pcm")) }
    }

    private fun serve(port: Int, identity: Identity, talk: (SSLSocket) -> Unit) {
        val keys = object : X509ExtendedKeyManager() {
            override fun getClientAliases(type: String?, issuers: Array<out Principal>?): Array<String>? = null
            override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, s: Socket?): String? = null
            override fun getServerAliases(type: String?, issuers: Array<out Principal>?) = arrayOf("tv")
            override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, s: Socket?) = "tv"
            override fun getCertificateChain(alias: String?) = arrayOf(identity.certificate)
            override fun getPrivateKey(alias: String?) = identity.privateKey
        }
        val trust = object : X509ExtendedTrustManager() {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(c: Array<out X509Certificate>?, t: String?) {}
            override fun checkClientTrusted(c: Array<out X509Certificate>?, t: String?, s: Socket?) {}
            override fun checkClientTrusted(c: Array<out X509Certificate>?, t: String?, e: SSLEngine?) {}
            override fun checkServerTrusted(c: Array<out X509Certificate>?, t: String?) {}
            override fun checkServerTrusted(c: Array<out X509Certificate>?, t: String?, s: Socket?) {}
            override fun checkServerTrusted(c: Array<out X509Certificate>?, t: String?, e: SSLEngine?) {}
        }
        val server = SSLContext.getInstance("TLS").apply { init(arrayOf(keys), arrayOf(trust), null) }
            .serverSocketFactory.createServerSocket(port) as SSLServerSocket
        server.needClientAuth = true
        log("escuchando en $port")
        while (true) {
            val socket = server.accept() as SSLSocket
            thread { runCatching { socket.use(talk) } }
        }
    }

    @Volatile private var okays = 0

    /** Lo justo de ADB para que la app crea que tiene mouse: contesta que sí a todo. */
    private fun debugging(folder: File) {
        var server: java.net.ServerSocket? = null
        thread { while (true) { val on = File(folder, "depuracion").exists(); if (!on) { server?.close(); server = null } else if (server == null) server = java.net.ServerSocket(Adb.PORT); Thread.sleep(200) } }
        while (true) {
            val socket = runCatching { server?.accept() }.getOrNull() ?: run { Thread.sleep(200); null } ?: continue
            thread { runCatching { socket.use { adb(it, folder) } } }
        }
    }

    internal fun adb(socket: Socket, folder: File) {
        val input = java.io.DataInputStream(socket.getInputStream())
        fun word(text: String) = java.nio.ByteBuffer.wrap(text.toByteArray()).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
        fun send(command: String, a: Int, b: Int, data: ByteArray = ByteArray(0)) = socket.getOutputStream().write(
            java.nio.ByteBuffer.allocate(24 + data.size).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(word(command)).putInt(a).putInt(b).putInt(data.size)
                .putInt(data.sumOf { it.toInt() and 0xff }).putInt(word(command).inv()).put(data).array(),
        )
        fun tail(file: File, id: Int) {
            file.writeText("")
            thread {
                var at = 0
                runCatching { while (!socket.isClosed) { val all = file.readBytes(); if (all.size > at) { send("WRTE", id, id, all.copyOfRange(at, all.size)); at = all.size }; Thread.sleep(20) } }
            }
        }
        while (true) {
            val head = java.nio.ByteBuffer.wrap(ByteArray(24).also(input::readFully)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val from = head.getInt(4)
            val data = ByteArray(head.getInt(12)).also(input::readFully)
            when (head.getInt(0)) {
                word("CNXN") -> send("AUTH", 1, 0, ByteArray(20))
                word("AUTH") -> if (from == 3) {
                    log("mouse: esperando OK")
                    val before = okays
                    while (okays == before) Thread.sleep(50)
                    log("mouse: permitido")
                    send("CNXN", 0x01000000, 4096)
                } else if (File(folder, "conocido").exists()) send("CNXN", 0x01000000, 4096) else send("AUTH", 1, 0, ByteArray(20))
                word("OPEN") -> {
                    send("OKAY", from, from)
                    val service = data.toString(Charsets.UTF_8)
                    // Los nombres de las teclas y, después, las teclas que se escriban en `<carpeta>/teclas`, con el formato de getevent.
                    if (service.startsWith("shell:getevent -i")) { send("WRTE", from, from, "  name:     \"IR_KTCIR\"\n".toByteArray()); send("CLSE", from, from) }
                    if (service.startsWith("shell:cat")) { send("WRTE", from, from, "key 115 VOLUME_UP\n".toByteArray()); send("CLSE", from, from) }
                    if (service == "shell:getevent\u0000") tail(File(folder, "teclas"), from)
                    if (service.startsWith("shell:date")) {
                        val now = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss:SSS"))
                        send("WRTE", from, from, "$now\n".toByteArray()); send("CLSE", from, from)
                    }
                    if (service.startsWith("shell:dumpsys audio")) { File(folder, "volumen").readBytes().takeIf { it.isNotEmpty() }?.let { send("WRTE", from, from, it) }; send("CLSE", from, from) }
                    // Lo mismo con el historial del volumen, en `<carpeta>/volumen`.
                    if (service.startsWith("shell:last()")) tail(File(folder, "volumen"), from)
                    if (service.startsWith("shell:wc")) { send("WRTE", from, from, "0".toByteArray()); send("CLSE", from, from) }
                    if (service.startsWith("localabstract:")) send("WRTE", from, from, ByteArray(1))
                }
                word("WRTE") -> {
                    send("OKAY", head.getInt(8), from)
                    if (data.size >= 8 && String(data, 0, 4) == "DONE") send("WRTE", head.getInt(8), from, "OKAY".toByteArray() + ByteArray(4))
                }
            }
        }
    }

    private fun SSLSocket.reply(message: ByteArray) = synchronized(this) { outputStream.write(Wire.frame(message)); outputStream.flush() }

    private fun pair(socket: SSLSocket, identity: Identity) {
        fun answer(field: Int, body: ByteArray = ByteArray(0)) = socket.reply(Wire.message(Wire.int(1, 2), Wire.int(2, 200), Wire.bytes(field, body)))
        while (true) {
            val got = Wire.parse(Wire.readFrame(socket.inputStream))
            when {
                got.has(10) -> answer(11)
                got.has(20) -> answer(20)
                got.has(30) -> {
                    val phone = (socket.session.peerCertificates[0] as X509Certificate).publicKey as RSAPublicKey
                    val hash = MessageDigest.getInstance("SHA-256").digest(
                        phone.modulus.unsigned() + phone.publicExponent.unsigned() + identity.publicKey.modulus.unsigned() +
                            identity.publicKey.publicExponent.unsigned() + byteArrayOf(0x12, 0x34),
                    )
                    log("código %02X1234".format(hash[0]))
                    answer(31)
                }
                got.has(40) -> { log("vinculado"); answer(41) }
            }
        }
    }

    private fun control(socket: SSLSocket, voice: Boolean, file: File) {
        if (File(file.parentFile, "olvido").exists()) return log("rechazado")
        socket.reply(Wire.bytes(1, Wire.int(1, if (voice) 639 else 631)))
        val heard = ByteArrayOutputStream()
        while (true) {
            val got = Wire.parse(Wire.readFrame(socket.inputStream))
            when {
                got.has(1) -> socket.reply(Wire.bytes(2, Wire.int(1, 0)))
                got.has(2) -> {
                    log("conectado, funciones ${got.nested(2).int(1)}")
                    socket.reply(Wire.bytes(40, Wire.int(1, 1)))
                    socket.reply(Wire.bytes(50, Wire.message(Wire.int(6, 100), Wire.int(7, 20))))
                    // Crear `<carpeta>/escucha` imita a YouTube al abrir su micrófono; borrarlo, al cerrarlo.
                    thread { runCatching {
                        val file2 = File(file.parentFile, "escucha")
                        var open = false
                        while (true) {
                            Thread.sleep(200)
                            if (file2.exists() == open) continue
                            open = !open
                            socket.reply(if (open) Wire.bytes(30, Wire.int(1, 9)) else Wire.bytes(31, Wire.int(1, 9)))
                        }
                    } }
                    thread { runCatching { while (true) { Thread.sleep(5000); socket.reply(Wire.bytes(8, Wire.int(1, 1))) } } }
                }
                got.has(10) -> {
                    val code = got.nested(10).int(1)
                    log("tecla ${names[code] ?: code}")
                    if (code == Key.OK.code) okays++
                    if (code == Key.SEARCH.code) { Thread.sleep(700); heard.reset(); socket.reply(Wire.bytes(30, Wire.message(Wire.int(1, 5), Wire.string(2, "asistente")))) }
                }
                got.has(30) -> log("voz: empieza ${got.nested(30).int(1)}")
                got.has(31) -> heard.write(got.last { it.number == 31 }.bytes!!)
                got.has(32) -> { file.writeBytes(heard.toByteArray()); log("voz: termina, ${heard.size() / 16} ms") }
                got.has(90) -> log("abrir ${got.nested(90).text(1)}")
            }
        }
    }
}
