package com.controltv.core

/** Averigua por qué un televisor no aparece. Las pruebas de red las hace [examine]; la conclusión, [conclude]. */
object Doctor {
    /** Puertas que delatan a cada televisor. */
    val PORTS = linkedMapOf(
        TvTls.REMOTE_PORT to "Android TV", 3001 to "LG", 3000 to "LG", 8002 to "Samsung", 8001 to "Samsung", VidaaTv.PORT to "VIDAA",
        8080 to "LG hasta 2013", 55000 to "Samsung hasta 2015", 8060 to "Roku", 1925 to "Philips", 8008 to "Chromecast", 7000 to "AirPlay",
    )

    enum class Kind {
        /** La app lo puede manejar. */
        READY,
        /** Es LG, pero no abre la conexión para el control. */
        LG_CLOSED,
        /** LG de 2012 o 2013 (NetCast). */
        LG_OLD,
        /** Tiene la puerta de LG abierta y no completa el saludo. */
        LG_STUCK,
        SAMSUNG_CLOSED, SAMSUNG_OLD, SAMSUNG_STUCK, ROKU, ANDROID_STUCK,
        /** Responde y no parece un televisor que la app conozca. */
        OTHER,
        SILENT,
    }

    /** Lo que se supo de un equipo. [why]: el fallo técnico al saludarlo. */
    data class Host(val ip: String, val kind: Kind, val doors: Map<Int, Door>, val ping: Boolean, val card: Ssdp.Card? = null, val tv: TvInfo? = null, val why: String? = null) {
        val open get() = doors.filterValues { it == Door.OPEN }.keys
        val alive get() = ping || kind == Kind.READY || card != null || doors.values.any { it != Door.SILENT }
        val label get() = tv?.name ?: card?.run { listOf(maker, model.ifEmpty { name }).filter { it.isNotEmpty() }.distinct().joinToString(" ") } ?: open.firstNotNullOfOrNull { PORTS[it] }?.let { "Parece $it" } ?: "Equipo sin nombre"
    }

    /** La red del celular. [ip] null: no está en una. [router] null: no se sabe cuál es; [routerAnswers] null: no se probó. */
    data class Net(val ip: String?, val prefix: Int = 24, val router: String? = null, val routerAnswers: Boolean? = null, val vpn: Boolean = false, val hotspot: Boolean = false, val internet: Boolean = true)

    /** [use]: el televisor que ya se puede usar. */
    data class Conclusion(val title: String, val steps: List<String>, val good: Boolean = false, val use: TvInfo? = null)

    fun examine(ip: String, card: Ssdp.Card?, ping: Boolean, identity: Identity, timeoutMs: Int = 1500, knock: (Int) -> Door = { knock(ip, it, timeoutMs) }, identify: (Brand) -> TvInfo?): Host {
        val doors = PORTS.keys.toList().parallelStream().map { it to knock(it) }.toList().toMap().toSortedMap()
        fun open(vararg ports: Int) = ports.any { doors[it] == Door.OPEN }
        val tries = listOfNotNull(Brand.ANDROID.takeIf { open(TvTls.REMOTE_PORT) }, Brand.LG.takeIf { open(3000, 3001) }, Brand.SAMSUNG.takeIf { open(8001) }, Brand.VIDAA.takeIf { open(VidaaTv.PORT) })
        val tv = tries.firstNotNullOfOrNull(identify)
        val maker = card?.maker.orEmpty()
        val lg = Regex("\\bLG\\b|LG Electronics", RegexOption.IGNORE_CASE).containsMatchIn(maker)
        val samsung = maker.contains("samsung", true)
        val kind = when {
            tv != null -> Kind.READY
            open(TvTls.REMOTE_PORT) -> Kind.ANDROID_STUCK
            open(3000, 3001) && (lg || open(3001)) -> Kind.LG_STUCK
            lg && open(8080) -> Kind.LG_OLD
            lg -> Kind.LG_CLOSED
            open(8001, 8002) -> Kind.SAMSUNG_STUCK
            open(55000) -> Kind.SAMSUNG_OLD
            samsung -> Kind.SAMSUNG_CLOSED
            open(8060) -> Kind.ROKU
            ping || card != null || doors.values.any { it != Door.SILENT } -> Kind.OTHER
            else -> Kind.SILENT
        }
        val why = if (kind == Kind.LG_STUCK) listOf(3001, 3000).filter { open(it) }.joinToString("; ") { "$it: " + reason(ip, it, identity) } else null
        return Host(ip, kind, doors, ping, card, tv, why)
    }

    private fun reason(ip: String, port: Int, identity: Identity) = try {
        WebSocket.connect(ip, port, "/", port == 3001, identity, null, 2500, 4000).close()
        "abre, pero no dice ser webOS"
    } catch (e: Exception) { "${e.javaClass.simpleName} ${e.message.orEmpty()}".take(120) }

    /** [target]: el televisor que la persona señaló por su IP. [others]: los demás equipos que respondieron, sin el router. */
    fun conclude(net: Net, target: Host?, others: List<Host>): Conclusion {
        val ip = net.ip ?: return Conclusion(
            "El celular no está en ninguna red Wi-Fi",
            listOf("En el celular: Ajustes → Wi-Fi. Enciéndelo y elige la red de tu casa, la misma que usa el televisor.", "Con los datos móviles no alcanza: el celular y el televisor tienen que estar en el mismo Wi-Fi.", "Regresa aquí y toca «Revisar de nuevo»."),
        )
        val vpn = if (net.vpn) listOf("Apaga la VPN del celular (una app que cambia tu conexión): puede esconder el televisor.") else emptyList()
        val tv = target ?: others.firstOrNull { it.kind in PROBLEMS }
        if (tv != null && tv.kind == Kind.READY) return Conclusion("Encontré el televisor", listOf("${tv.label} responde bien. Ya puedes usarlo."), true, tv.tv)
        if (tv != null && tv.alive) return about(tv).let { it.copy(steps = vpn + it.steps) }
        if (tv != null) {
            if (!Lan.together(ip, tv.ip, net.prefix)) return Conclusion(
                "El celular y el televisor están en redes distintas",
                vpn + listOf(
                    "Es como si estuvieran en casas distintas: el celular tiene la dirección $ip y el televisor, ${tv.ip}. En la misma red, el comienzo sería igual.",
                    "Mira el nombre del Wi-Fi en el celular y en el televisor, en los ajustes de red de cada uno. Conecta los dos al mismo.",
                    "Suele pasar con dos routers, un repetidor o la red de invitados.",
                    "Si el televisor va por cable a otro router, pásalo al Wi-Fi del celular.",
                ),
            )
            if (net.routerAnswers != false && others.none { it.alive }) return isolated(vpn)
            return Conclusion(
                "Esa dirección no responde",
                vpn + listOf(
                    "El celular sí ve otros equipos, así que tu Wi-Fi funciona.",
                    "Enciende el televisor y deja la pantalla prendida: apagado, casi siempre se desconecta del Wi-Fi.",
                    "Mira otra vez la IP en los ajustes de red del televisor. Son cuatro números separados por puntos, y pueden cambiar de un día a otro.",
                    "Si la IP es correcta, desconecta de la corriente el televisor y el router (el aparato que da el Wi-Fi), espera un minuto y conéctalos.",
                ),
            )
        }
        val ready = others.filter { it.kind == Kind.READY }
        if (others.none { it.alive }) return if (net.routerAnswers == false) Conclusion(
            "El Wi-Fi no responde", vpn + listOf("El celular está conectado, pero ni el router (el aparato que da el Wi-Fi) contesta.", "Apaga el Wi-Fi del celular, espera unos segundos y enciéndelo.", "Si sigue igual, desconecta el router de la corriente un minuto y conéctalo. Tarda unos minutos en volver."),
        ) else isolated(vpn)
        return Conclusion(
            if (ready.isEmpty()) "Tu Wi-Fi funciona, pero no veo un televisor compatible" else "Veo ${ready.size} ${if (ready.size == 1) "televisor" else "televisores"}. ¿Falta otro?",
            vpn + listOf(
                "Enciende el televisor que falta y deja la pantalla prendida.",
                "En los ajustes de red del televisor, revisa que esté conectado al mismo Wi-Fi que el celular.",
                "Ahí mismo sale su IP: cuatro números separados por puntos. Escríbela abajo y reviso ese televisor directamente.",
                "Si no tiene IP, todavía no está conectado al Wi-Fi.",
                "Si el televisor no tiene Wi-Fi, esta parte no le sirve: $IR.",
            ),
            good = ready.isNotEmpty(),
        )
    }

    private fun isolated(vpn: List<String>) = Conclusion(
        "Parece que el router no deja que los equipos se vean",
        vpn + listOf(
            "El celular tiene Wi-Fi, pero no ve ningún otro equipo de la casa. Si no hay otro encendido, enciende el televisor y revisa de nuevo.",
            "Si es la red de invitados, cambia los dos a la red principal.",
            "Si no, llama a tu proveedor de internet y pide: «Desactiven el aislamiento de clientes del Wi-Fi». En inglés se llama «AP isolation».",
            "La app no puede cambiar eso: solo se hace desde el router.",
        ),
    )

    private fun about(tv: Host): Conclusion = when (tv.kind) {
        Kind.LG_CLOSED -> Conclusion(
            "Es un LG, pero no deja conectarse a los celulares",
            listOf(
                "En el televisor: Ajustes → Todos los ajustes → Red → LG Connect Apps → Activado. En los modelos nuevos puede no estar.",
                RESTART,
                "Actualiza el televisor: Ajustes → Soporte → Actualización de software.",
            ),
        )
        Kind.LG_OLD -> Conclusion(
            "Es un LG de 2013 o anterior",
            listOf("Usa un sistema viejo (NetCast) que la app todavía no maneja por Wi-Fi.", "Mientras tanto, $IR.", "Comparte el informe: ayuda a agregarlo más adelante."),
        )
        Kind.LG_STUCK -> Conclusion(
            "Encontré el LG, pero no completa la conexión",
            listOf(
                RESTART,
                "Si está la opción, en Ajustes → Red → LG Connect Apps, elige desconectar todos los dispositivos.",
                "Si sigue igual, comparte el informe: dice en qué paso se detuvo.",
            ),
        )
        Kind.SAMSUNG_CLOSED, Kind.SAMSUNG_STUCK -> Conclusion(
            "Es un Samsung, pero no deja conectarse",
            listOf(
                "En el televisor: Ajustes → General → Administrador de dispositivos externos → Administrador de conexión de dispositivos.",
                "En «Notificación de acceso» elige «Solo la primera vez». En «Lista de dispositivos», borra este celular si aparece bloqueado.",
                RESTART,
                "Los nombres de estos menús cambian según el año. Los Samsung anteriores a 2016 no funcionan por Wi-Fi.",
            ),
        )
        Kind.SAMSUNG_OLD -> Conclusion(
            "Es un Samsung anterior a 2016", listOf("Usa un sistema viejo que la app todavía no maneja por Wi-Fi.", "Mientras tanto, $IR.", "Comparte el informe: ayuda a agregarlo más adelante."),
        )
        Kind.ROKU -> Conclusion("Es un televisor con Roku", listOf("La app todavía no maneja Roku por Wi-Fi.", "Mientras tanto, $IR."))
        Kind.ANDROID_STUCK -> Conclusion(
            "Es un Android TV, pero no contesta bien", listOf("Reinícialo desde sus ajustes.", "Actualiza en él la app «Android TV Remote Service» desde Google Play.", "Vuelve a revisar."),
        )
        else -> Conclusion(
            "Ese equipo responde, pero no como un televisor compatible",
            listOf(
                "Comprueba que la IP sea la del televisor y no la de otro equipo.",
                "Si es un LG: Ajustes → Red → LG Connect Apps → Activado, si aparece.",
                "Si es un Samsung de 2016 o posterior, revisa que el permiso para dispositivos externos no esté bloqueado.",
                "Puede que ese televisor no acepte celulares por Wi-Fi: no todos pueden. En ese caso, $IR.",
            ),
        )
    }

    private const val RESTART = "Apaga el televisor, desconéctalo de la corriente un minuto y vuelve a encenderlo."
    private const val IR = "úsalo por infrarrojo, si tu celular tiene emisor"

    private val PROBLEMS = setOf(Kind.LG_CLOSED, Kind.LG_OLD, Kind.LG_STUCK, Kind.SAMSUNG_CLOSED, Kind.SAMSUNG_OLD, Kind.SAMSUNG_STUCK, Kind.ANDROID_STUCK)

    /** Para compartir: solo direcciones internas de la casa, marca y modelo. */
    fun report(version: String, net: Net, target: Host?, others: List<Host>, path: List<String>, end: Conclusion) = buildString {
        fun line(h: Host) = "${h.ip} · ${h.label} · ${h.kind} · ping ${if (h.ping) "sí" else "no"} · abiertas ${h.open.joinToString().ifEmpty { "ninguna" }} · rechazadas ${h.doors.count { it.value == Door.CLOSED }}" + h.why?.let { "\n   $it" }.orEmpty()
        appendLine("Control TV $version · informe de red")
        appendLine("Conclusión: ${end.title}")
        appendLine("Celular: ${net.ip ?: "sin red"}/${net.prefix} · router ${net.router ?: "?"} ${when (net.routerAnswers) { true -> "responde"; false -> "no responde"; null -> "sin probar" }} · VPN ${if (net.vpn) "sí" else "no"} · zona Wi-Fi ${if (net.hotspot) "sí" else "no"} · internet ${if (net.internet) "sí" else "no"}")
        target?.let { appendLine("Televisor señalado: ${line(it)}") }
        if (path.isNotEmpty()) appendLine("Camino: " + path.joinToString(" → "))
        appendLine("Equipos que responden: ${others.size}")
        others.forEach { appendLine(line(it)) }
    }.trim()
}
