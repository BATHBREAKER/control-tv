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
 * Televisor simulado para probar la app sin un TV: `FakeTv <carpeta> [novoz]`. Si existe `<carpeta>/olvido`, rechaza al celular. Escribe en pantalla cada botón, enlace y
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
