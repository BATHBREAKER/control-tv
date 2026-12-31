package com.controltv.core

import java.net.InetSocketAddress
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI

/** Cuentas con direcciones IPv4 de la red de la casa. */
object Lan {
    fun number(ip: String): Int? = ip.split('.').map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }.takeIf { it.size == 4 && null !in it }?.fold(0) { sum, n -> (sum shl 8) or n!! }

    private fun text(n: Int) = "${n ushr 24}.${n ushr 16 and 255}.${n ushr 8 and 255}.${n and 255}"

    private fun mask(prefix: Int) = if (prefix <= 0) 0 else -1 shl (32 - prefix.coerceAtMost(32))

    /** true si [a] y [b] se hablan directo, sin pasar por el router. */
    fun together(a: String, b: String, prefix: Int): Boolean {
        val (one, two) = (number(a) ?: return false) to (number(b) ?: return false)
        return one and mask(prefix) == two and mask(prefix)
    }

    /** Las demás direcciones de la red, empezando por las más cercanas a [own]. En redes enormes, solo un bloque de 1024. */
    fun neighbours(own: String, prefix: Int): List<String> {
        val me = number(own) ?: return emptyList()
        val size = prefix.coerceIn(22, 30)
        val base = me and mask(size)
        return (1 until (1 shl (32 - size)) - 1).map { base + it }.filter { it != me }.sortedBy { if (it ushr 8 == me ushr 8) 0 else 1 }.map(::text)
    }
}

/** Una puerta de un equipo. CLOSED: contestó que no; el equipo está vivo. SILENT: no contestó nada. */
enum class Door { OPEN, CLOSED, SILENT }

fun knock(host: String, port: Int, timeoutMs: Int): Door = try {
    Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
    Door.OPEN
} catch (e: ConnectException) {
    // «Rechazada» viene del propio equipo; «sin ruta» o «agotada», no.
    if (e.message.orEmpty().contains("refused", true)) Door.CLOSED else Door.SILENT
} catch (_: Exception) { Door.SILENT }

/** El anuncio con el que televisores y otros equipos dicen que están en la red (SSDP, de UPnP). */
object Ssdp {
    /** [kinds]: lo que dice ser. [location]: dónde describe su marca y modelo. */
    data class Reply(val host: String, val server: String, val location: String, val kinds: Set<String>)
    data class Card(val name: String, val maker: String, val model: String)

    private const val LG = "urn:lge-com:service:webos-second-screen:1"
    private val ASK = listOf(LG, "urn:samsung.com:device:RemoteControlReceiver:1", "urn:schemas-upnp-org:device:MediaRenderer:1", "ssdp:all")

    /** Pregunta a toda la red y entrega cada respuesta. [from]: la dirección del celular, para salir por el Wi-Fi. */
    fun search(from: String, waitMs: Long, to: InetSocketAddress = InetSocketAddress("239.255.255.250", 1900), active: () -> Boolean = { true }, onReply: (Reply) -> Unit) {
        DatagramSocket(InetSocketAddress(InetAddress.getByName(from), 0)).use { socket ->
            socket.soTimeout = 250
            val end = System.nanoTime() + waitMs * 1_000_000
            var asked = 0
            val buffer = ByteArray(4096)
            while (System.nanoTime() < end && active()) {
                // Los avisos se pierden con facilidad en Wi-Fi: se pregunta tres veces.
                if (asked < 3 && System.nanoTime() > end - waitMs * 1_000_000 * (3 - asked) / 3) {
                    asked++
                    for (kind in ASK) {
                        val text = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $kind\r\n\r\n".toByteArray()
                        runCatching { socket.send(DatagramPacket(text, text.size, to)) }
                    }
                }
                val packet = DatagramPacket(buffer, buffer.size)
                try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
                read(String(buffer, 0, packet.length, Charsets.UTF_8), packet.address.hostAddress.orEmpty())?.let(onReply)
            }
        }
    }

    internal fun read(text: String, host: String): Reply? {
        if (!text.startsWith("HTTP/1.1 200")) return null
        val fields = text.lines().filter { ':' in it }.associate { it.substringBefore(':').trim().uppercase() to it.substringAfter(':').trim() }
        return Reply(host, fields["SERVER"].orEmpty().take(120), fields["LOCATION"].orEmpty().take(300), setOfNotNull(fields["ST"]?.take(120)))
    }

    /** Marca y modelo de quien contestó. Solo se le pregunta al mismo equipo, aunque su aviso señale a otro. */
    fun card(reply: Reply): Card? = runCatching {
        val uri = URI(reply.location)
        if (uri.scheme != "http" || uri.host != reply.host) return null
        val path = uri.rawPath.orEmpty().ifEmpty { "/" } + uri.rawQuery?.let { "?$it" }.orEmpty()
        card(fetch(reply.host, if (uri.port > 0) uri.port else 80, path))
    }.getOrNull()

    internal fun card(xml: String): Card? {
        fun field(name: String) = Regex("<$name>\\s*(.*?)\\s*</$name>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.let(::plain)?.take(60).orEmpty()
        return Card(field("friendlyName"), field("manufacturer"), listOf(field("modelName"), field("modelNumber")).filter { it.isNotEmpty() }.distinct().joinToString(" ")).takeIf { it.name.isNotEmpty() || it.maker.isNotEmpty() }
    }

    private fun plain(text: String) = text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&").filter { !it.isISOControl() }

    private fun fetch(host: String, port: Int, path: String): String = Socket().use { socket ->
        socket.connect(InetSocketAddress(host, port), 1500)
        socket.getOutputStream().write("GET $path HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n".toByteArray())
        val answer = ByteArray(64 * 1024)
        var size = 0
        val end = System.nanoTime() + 2_500_000_000
        while (size < answer.size) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            socket.soTimeout = left.toInt()
            val n = try { socket.getInputStream().read(answer, size, answer.size - size) } catch (_: SocketTimeoutException) { break }
            if (n < 0) break
            size += n
            if ("</device>" in String(answer, maxOf(0, size - n - 16), minOf(size, n + 16), Charsets.UTF_8)) break
        }
        String(answer, 0, size, Charsets.UTF_8)
    }
}
