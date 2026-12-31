package com.controltv.core

import org.junit.Assert.*
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory

class DoctorTest {
    private val identity = Identity.loadOrCreate(createTempDirectory("doctor").toFile())
    private val home = Doctor.Net("192.168.1.20", 24, "192.168.1.1", true)
    private val lg = Ssdp.Card("[LG] webOS TV", "LG Electronics.", "42LB5800")
    private fun look(card: Ssdp.Card? = null, ping: Boolean = true, open: Set<Int> = emptySet(), other: Door = Door.CLOSED, ip: String = "192.168.1.50", tv: TvInfo? = null) =
        Doctor.examine(ip, card, ping, identity, knock = { if (it in open) Door.OPEN else other }) { tv }
    private fun silent(ip: String) = look(ping = false, other = Door.SILENT, ip = ip)

    @Test fun neighboursFollowTheSizeOfTheNetwork() {
        assertEquals(253, Lan.neighbours("192.168.1.20", 24).size)
        val big = Lan.neighbours("192.168.5.20", 22)
        assertEquals(1021, big.size)
        assertTrue(big.take(254).all { it.startsWith("192.168.5.") })   // primero las cercanas
        assertTrue("192.168.4.1" in big && "192.168.7.254" in big && "192.168.5.20" !in big)
        assertEquals(1021, Lan.neighbours("10.0.0.5", 8).size)
        assertEquals(emptyList<String>(), Lan.neighbours("nada", 24))
    }

    @Test fun knowsWhenTwoAddressesAreInTheSameNetwork() {
        assertTrue(Lan.together("192.168.1.20", "192.168.1.200", 24))
        assertFalse(Lan.together("192.168.1.20", "192.168.0.200", 24))
        assertTrue(Lan.together("192.168.1.20", "192.168.0.200", 22))
        assertFalse(Lan.together("192.168.1.20", "256.1.1.1", 24))
    }

    @Test fun readsTheAnnouncementAndTheCard() {
        val reply = Ssdp.read("HTTP/1.1 200 OK\r\nLOCATION: http://192.168.1.50:1862/\r\nServer: WebOS/4.1.0 UPnP/1.0\r\nST: urn:lge-com:service:webos-second-screen:1\r\n\r\n", "192.168.1.50")!!
        assertEquals("http://192.168.1.50:1862/", reply.location)
        assertEquals("WebOS/4.1.0 UPnP/1.0", reply.server)
        assertNull(Ssdp.read("NOTIFY * HTTP/1.1\r\n", "x"))
        assertEquals(Ssdp.Card("Sala & Cocina", "LG Electronics", "LG Smart TV"), Ssdp.card("<device><friendlyName>Sala &amp; Cocina</friendlyName><manufacturer>LG Electronics</manufacturer><modelName>LG Smart TV</modelName></device>"))
        assertNull(Ssdp.card("<html></html>"))
    }

    @Test fun asksAndListensToTheWholeNetwork() {
        val local = InetAddress.getLoopbackAddress()
        val web = ServerSocket(0, 5, local)
        thread(isDaemon = true) { runCatching { while (true) web.accept().use { s ->
            s.getInputStream().read(ByteArray(2000))
            s.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n<root><device><friendlyName>Tele</friendlyName><manufacturer>LG Electronics</manufacturer></device></root>".toByteArray())
        } } }
        DatagramSocket(InetSocketAddress(local, 0)).use { tv ->
            thread(isDaemon = true) { runCatching { while (true) {
                val got = DatagramPacket(ByteArray(2000), 2000).also(tv::receive)
                val text = "HTTP/1.1 200 OK\r\nLOCATION: http://127.0.0.1:${web.localPort}/d.xml\r\nST: a\r\n\r\n".toByteArray()
                tv.send(DatagramPacket(text, text.size, got.socketAddress))
            } } }
            val got = mutableListOf<Ssdp.Reply>()
            Ssdp.search("127.0.0.1", 700, InetSocketAddress(local, tv.localPort)) { got += it }
            assertTrue(got.isNotEmpty())
            assertEquals("Tele", Ssdp.card(got.first())?.name)
            // Un aviso no puede hacer que el celular llame a otro equipo.
            assertNull(Ssdp.card(got.first().copy(host = "127.0.0.2")))
        }
        web.close()
    }

    @Test fun knocksTellClosedFromOpen() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { assertEquals(Door.OPEN, knock("127.0.0.1", it.localPort, 1000)) }
        val free = ServerSocket(0).use { it.localPort }
        assertNotEquals(Door.OPEN, knock("127.0.0.1", free, 3000))
    }

    @Test fun eachTelevisionGetsItsKind() {
        val tv = TvInfo("a", "LG C1", "192.168.1.50", Brand.LG)
        assertEquals(Doctor.Kind.READY, look(lg, open = setOf(3001), tv = tv).kind)
        assertEquals(Doctor.Kind.LG_CLOSED, look(lg).kind)
        assertEquals(Doctor.Kind.LG_OLD, look(lg, open = setOf(8080)).kind)
        assertEquals(Doctor.Kind.SAMSUNG_OLD, look(open = setOf(55000)).kind)
        assertEquals(Doctor.Kind.SAMSUNG_STUCK, look(open = setOf(8001)).kind)
        assertEquals(Doctor.Kind.SAMSUNG_CLOSED, look(Ssdp.Card("TV", "Samsung Electronics", "UE40")).kind)
        assertEquals(Doctor.Kind.ROKU, look(open = setOf(8060)).kind)
        assertEquals(Doctor.Kind.OTHER, look().kind)
        assertEquals(Doctor.Kind.OTHER, look(ping = false).kind)   // rechaza: está vivo aunque no conteste el ping
        assertEquals(Doctor.Kind.OTHER, look(open = setOf(3000)).kind)   // muchos equipos usan el 3000
        assertEquals(Doctor.Kind.SILENT, silent("192.168.1.50").kind)
    }

    @Test fun aStuckLgSaysWhere() {
        ServerSocket(0).use {
            val got = Doctor.examine("127.0.0.1", lg, true, identity, knock = { p -> if (p == 3001) Door.OPEN else Door.CLOSED }) { null }
            assertEquals(Doctor.Kind.LG_STUCK, got.kind)
            assertTrue(got.why, got.why!!.startsWith("3001: "))
        }
    }

    private fun title(net: Doctor.Net, target: Doctor.Host?, vararg others: Doctor.Host) = Doctor.conclude(net, target, others.toList()).title

    @Test fun theConclusionNamesTheRealProblem() {
        val other = look(ip = "192.168.1.9")
        assertEquals("El celular no está en ninguna red Wi-Fi", title(Doctor.Net(null), null))
        assertEquals("El celular y el televisor están en redes distintas", title(home, silent("192.168.0.50"), other))
        assertEquals("Esa dirección no responde", title(home, silent("192.168.1.50"), other))
        assertEquals("Parece que el router no deja que los equipos se vean", title(home, silent("192.168.1.50")))
        assertEquals("Parece que el router no deja que los equipos se vean", title(home, null))
        assertEquals("El Wi-Fi no responde", title(home.copy(routerAnswers = false), null))
        assertEquals("Es un LG, pero no deja conectarse a los celulares", title(home, null, other, look(lg)))   // sin que escriban la IP
        assertEquals("Tu Wi-Fi funciona, pero no veo un televisor compatible", title(home, null, other))
        // En otra red, pero alcanzable: importa lo que contestó.
        assertEquals("Es un LG, pero no deja conectarse a los celulares", title(home, look(lg, ip = "192.168.0.50"), other))
        val tv = TvInfo("a", "LG C1", "192.168.1.50", Brand.LG)
        val good = Doctor.conclude(home, look(lg, open = setOf(3001), tv = tv), emptyList())
        assertTrue(good.good); assertEquals(tv, good.use)
        assertTrue(Doctor.conclude(home.copy(vpn = true), null, listOf(other)).steps.first().contains("VPN"))
    }

    @Test fun theReportHasWhatHelps() {
        val target = look(lg, open = setOf(8080))
        val text = Doctor.report("1.9.0", home, target, listOf(look(ip = "192.168.1.9")), listOf("192.168.1.1"), Doctor.conclude(home, target, emptyList()))
        for (part in listOf("42LB5800", "LG_OLD", "8080", "192.168.1.20/24", "Camino: 192.168.1.1")) assertTrue(part, part in text)
    }
}
