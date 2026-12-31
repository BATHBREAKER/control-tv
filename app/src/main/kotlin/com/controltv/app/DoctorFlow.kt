package com.controltv.app

import android.content.Context
import android.content.Intent
import com.controltv.core.Doctor
import com.controltv.core.Door
import com.controltv.core.Identity
import com.controltv.core.Lan
import com.controltv.core.Ssdp
import com.controltv.core.knock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Revisa la red paso a paso y dice por qué no aparece un televisor. No cambia nada en ningún equipo. */
class DoctorFlow(
    private val context: Context, private val scope: CoroutineScope, private val state: MutableStateFlow<UiState>,
    private val finder: () -> Finder, private val identity: () -> Identity,
) {
    private var job: Job? = null
    private fun change(edit: (Screen.Doctor) -> Screen.Doctor) = state.update { s -> (s.screen as? Screen.Doctor)?.let { s.copy(screen = edit(it)) } ?: s }

    /** [target]: la IP del televisor, si la persona la escribió. */
    fun start(target: String? = null) {
        job?.cancel()
        state.update { it.copy(searching = false, screen = Screen.Doctor(target = target)) }
        job = scope.launch { withContext(Dispatchers.IO.limitedParallelism(PARALLEL)) { check(target) } }
    }

    fun stop() {
        job?.cancel()
        change { if (it.running) it.copy(running = false) else it }
    }

    private suspend fun check(target: String?) = coroutineScope {
        val finder = finder()
        finder.stayOnWifi()
        val spot = finder.spot()
        val base = Doctor.Net(spot?.ip, spot?.prefix ?: 24, spot?.router, vpn = finder.vpn(), hotspot = spot != null && spot.network == null, internet = spot != null && finder.internet(spot))
        if (spot == null) return@coroutineScope end(base, null, emptyList(), emptyList())
        change { it.copy(net = base) }
        val router = spot.router?.let { ping(it) || knock(it, 80, 1500) != Door.SILENT || knock(it, 53, 1500) != Door.SILENT }
        val net = base.copy(routerAnswers = router)
        change { it.copy(net = net) }

        // Quién se anuncia y quién contesta, a la vez.
        val cards = ConcurrentHashMap<String, Ssdp.Card>()
        val alive = ConcurrentHashMap<String, Boolean>()   // true: contestó el ping
        val skip = setOf(spot.ip, spot.router)
        val gate = Semaphore(SWEEP)
        val me = this
        val announced = async {
            val replies = LinkedHashMap<String, MutableMap<String, Ssdp.Reply>>()
            runCatching { Ssdp.search(spot.ip, 5000, active = { me.isActive }) { if (it.host !in skip) replies.getOrPut(it.host) { LinkedHashMap() }[it.location] = it } }
            replies.map { (host, all) -> async {
                alive.putIfAbsent(host, false)
                // Un mismo televisor se anuncia por partes: vale la que diga la marca.
                all.values.take(6).mapNotNull(Ssdp::card).let { found -> found.firstOrNull { it.maker.isNotEmpty() } ?: found.firstOrNull() }?.let { cards[host] = it }
            } }.awaitAll()
        }
        Lan.neighbours(spot.ip, spot.prefix).filter { it !in skip }.map { host -> async {
            gate.withPermit { if (ping(host)) alive[host] = true else if (QUICK.any { knock(host, it, 500) != Door.SILENT }) alive.putIfAbsent(host, false) }
            change { it.copy(answering = alive.size) }
        } }.awaitAll()
        announced.await()
        val look = Semaphore(8)
        suspend fun examine(host: String, pinged: Boolean) = look.withPermit { Doctor.examine(host, cards[host], pinged, identity()) { finder.identify(host, it) } }
        val others = (alive.keys - target.orEmpty()).map { async { examine(it, alive[it] == true) } }.awaitAll().sortedWith(compareBy({ it.kind == Doctor.Kind.OTHER }, { Lan.number(it.ip) }))
        val tv = target?.let { examine(it, alive[it] == true || ping(it)) }
        val path = if (tv != null && !Lan.together(spot.ip, tv.ip, spot.prefix)) path(tv.ip) else emptyList()
        end(net, tv, others, path)
    }

    private fun end(net: Doctor.Net, tv: Doctor.Host?, others: List<Doctor.Host>, path: List<String>) {
        val conclusion = Doctor.conclude(net, tv, others)
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        change { it.copy(running = false, net = net, answering = others.size, hosts = others, path = path, end = conclusion, report = Doctor.report(version, net, tv, others, path, conclusion)) }
    }

    fun share() {
        val text = (state.value.screen as? Screen.Doctor)?.report ?: return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        runCatching { context.startActivity(Intent.createChooser(send, "Compartir el informe").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun ping(host: String, hops: Int? = null): Boolean = runPing(host, hops)?.contains("bytes from") == true

    private fun runPing(host: String, hops: Int?): String? = runCatching {
        val order = listOf("/system/bin/ping", "-c", "1", "-W", "1") + (hops?.let { listOf("-t", "$it") } ?: emptyList()) + host
        val process = ProcessBuilder(order).redirectErrorStream(true).start()
        try {
            if (!process.waitFor(2500, TimeUnit.MILLISECONDS)) return null
            process.inputStream.bufferedReader().readText()
        } finally { process.destroy() }
    }.getOrNull()

    /** Por dónde pasa hasta llegar a [host], como traceroute: cada salto deja caducar el paquete un router más lejos. */
    private fun path(host: String): List<String> {
        val steps = mutableListOf<String>()
        for (hops in 1..MAX_HOPS) {
            val answer = runPing(host, hops).orEmpty()
            if ("bytes from" in answer) return steps + host
            steps += Regex("[Ff]rom (\\d+\\.\\d+\\.\\d+\\.\\d+)").find(answer)?.groupValues?.get(1) ?: "sin respuesta"
            if (steps.takeLast(2).size == 2 && steps.takeLast(2).all { it == "sin respuesta" }) break
        }
        return steps
    }

    private companion object {
        const val PARALLEL = 96
        const val SWEEP = 64
        const val MAX_HOPS = 6
        /** Para los que no contestan el ping. */
        val QUICK = listOf(3000, 8001, 6466, 80)
    }
}
