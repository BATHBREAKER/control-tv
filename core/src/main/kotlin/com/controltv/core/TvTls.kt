package com.controltv.core

import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.Principal
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/** Quién es un televisor según su propio certificado. [id] no cambia aunque cambie la IP. */
data class TvInfo(val id: String, val name: String, val host: String, val brand: Brand = Brand.ANDROID)

class TvIdentityChanged : CertificateException("El televisor cambió de identidad")

object TvTls {
    const val REMOTE_PORT = 6466
    const val PAIRING_PORT = 6467

    /** Con [pin] solo se acepta ese certificado exacto; sin él (al vincular) se acepta el que presente el TV. */
    fun connect(host: String, port: Int, identity: Identity, pin: String?, timeoutMs: Int = 5000, onCertificate: () -> Unit = {}): SSLSocket {
        val keys = object : X509ExtendedKeyManager() {
            override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = arrayOf("tv")
            override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, s: Socket?) = "tv"
            override fun getServerAliases(type: String?, issuers: Array<out Principal>?): Array<String>? = null
            override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, s: Socket?): String? = null
            override fun getCertificateChain(alias: String?) = arrayOf(identity.certificate)
            override fun getPrivateKey(alias: String?) = identity.privateKey
        }
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, type: String?) = throw CertificateException()
            override fun checkServerTrusted(chain: Array<out X509Certificate>, type: String?) {
                onCertificate()
                if (pin != null && fingerprint(chain[0]) != pin) throw TvIdentityChanged()
            }
        }
        val context = SSLContext.getInstance("TLS").apply { init(arrayOf(keys), arrayOf(trust), null) }
        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(host, port), timeoutMs)
            plain.soTimeout = timeoutMs
            plain.tcpNoDelay = true
            return (context.socketFactory.createSocket(plain, host, port, true) as SSLSocket).apply { startHandshake() }
        } catch (e: Exception) {
            plain.close()
            throw e
        }
    }

    fun fingerprint(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }

    /** Pregunta a [host] si es un Android TV y cómo se llama. */
    fun identify(host: String, identity: Identity, timeoutMs: Int = 4000): TvInfo =
        connect(host, PAIRING_PORT, identity, null, timeoutMs).use { socket ->
            describe(host, socket.session.peerCertificates[0] as X509Certificate)
        }.let { it.copy(name = friendlyName(host) ?: it.name) }

    /** El nombre que el dueño le dio al TV ("Sala"), según su servicio de Chromecast; null si no lo publica. */
    private fun friendlyName(host: String): String? = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, 8008), 1000)
            socket.soTimeout = 1500
            socket.getOutputStream().write("GET /setup/eureka_info?options=detail HTTP/1.1\r\nHost: $host\r\n\r\n".toByteArray())
            val answer = ByteArray(16 * 1024)
            var size = 0
            // El TV no cierra la conexión al terminar: se lee solo hasta encontrar el nombre.
            while (size < answer.size) {
                val n = socket.getInputStream().read(answer, size, answer.size - size)
                if (n < 0) break
                size += n
                nameIn(String(answer, 0, size, Charsets.UTF_8))?.let { return@runCatching it }
            }
            null
        }
    }.getOrNull()

    internal fun nameIn(answer: String): String? =
        Regex("\"name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(answer)?.groupValues?.get(1)
            ?.replace(Regex("\\\\u([0-9a-fA-F]{4})")) { it.groupValues[1].toInt(16).toChar().toString() }
            ?.replace(Regex("\\\\(.)"), "$1")?.trim()?.take(60)?.takeIf { it.isNotEmpty() }

    fun describe(host: String, cert: X509Certificate): TvInfo {
        val subject = cert.subjectX500Principal.getName("RFC1779", mapOf("2.5.4.46" to "DNQ"))
        fun part(key: String) = Regex("(?:^|,\\s*)$key=(\"[^\"]*\"|[^,]*)").find(subject)?.groupValues?.get(1)?.trim('"')?.trim()
        val model = part("DNQ")?.substringAfterLast('/')?.takeIf { it.isNotBlank() && !it.startsWith("#") }
        val mac = part("CN")?.substringAfter('/', "")?.takeIf { it.isNotBlank() }
        return TvInfo(mac?.lowercase() ?: fingerprint(cert), model ?: "Android TV", host)
    }
}
