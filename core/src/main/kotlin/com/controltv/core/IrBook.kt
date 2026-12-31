package com.controltv.core

import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Todos los controles que trae la app, por marca. El archivo es texto comprimido: una señal por línea, una línea con «-»
 * y después un control por línea: marca, cuántas veces aparece y sus botones con el número de cada señal.
 */
class IrBook private constructor(private val brands: Map<String, List<Candidate>>) {
    /** Un control posible. Los de [tier] más bajo se prueban antes; entre iguales, los de más [weight]. */
    class Candidate(val remote: IrRemote, val weight: Int, val tier: Int = 0, val brand: String = "")

    /** Las que tienen códigos y las que se venden en Ecuador sin códigos publicados con su nombre. */
    val names: List<String> = (brands.keys + relatives.keys).sortedBy { it.lowercase() }
    val size get() = brands.values.sumOf { it.size }

    /** Controles para probar con [brand]; null, o una marca sin códigos propios, prueba también los más comunes de todas. */
    fun candidates(brand: String?): List<Candidate> {
        val near = relatives[brand].orEmpty()
        brands[brand]?.let { own ->
            return own + near.flatMapIndexed { i, name -> brands[name].orEmpty().map { Candidate(it.remote, it.weight, i + 1, name) } }
        }
        val seen = confirmed[brand]
        fun tier(from: Candidate, usual: Int) = if (seen != null && from.remote.buttons["VOLUME_UP"]?.text == seen) 0 else usual + 1
        return near.flatMapIndexed { i, name -> brands[name].orEmpty().map { Candidate(it.remote, it.weight, tier(it, i), name) } } +
            brands.filterKeys { it !in near }.values.flatten().map { Candidate(it.remote, it.weight, tier(it, near.size), it.brand) }
    }

    /**
     * Otras señales para un [button] que falla en [remote]: las de controles que coinciden con él en otros botones o que hablan
     * con el mismo aparato (protocolo y dirección). Primero las de los más parecidos; al final, las que [remote] ya usa para otra cosa.
     */
    fun alternatives(remote: IrRemote, button: String): List<IrSignal> {
        val now = remote.buttons[button]
        val others = remote.buttons.filterKeys { it != button }
        val used = others.values.toSet()
        val device = others.values.mapNotNull { it.device }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        class Found(val signal: IrSignal, val alike: Int, val from: Candidate)
        return brands.values.flatten().mapNotNull { from ->
            val signal = from.remote.buttons[button] ?: return@mapNotNull null
            val alike = others.count { (name, its) -> from.remote.buttons[name] == its }
            Found(signal, alike, from).takeIf { signal != now && (alike >= 2 || device != null && signal.device == device) }
        }.groupBy { it.signal }.entries.sortedWith(
            compareBy<Map.Entry<IrSignal, List<Found>>> { it.key in used }.thenByDescending { e -> e.value.maxOf { it.alike } }.thenByDescending { e -> e.value.sumOf { it.from.weight } },
        ).map { it.key }
    }

    /** Si [brand] no tiene códigos propios, las marcas por las que se empieza. */
    fun startsWith(brand: String): List<String>? = if (brand in brands) null else relatives[brand]

    companion object {
        /**
         * Marcas por las que seguir. Las de Ecuador no tienen códigos publicados: RCA, porque allá se vende un mismo control para RCA, Riviera, Indurama y Global;
         * Hisense, porque fabrica varios Riviera. Son pistas: hay que confirmarlas en televisores reales.
         * Blaupunkt sí tiene códigos, pero hay televisores suyos hechos por KTC (visto en uno con Google TV).
         */
        private val relatives = mapOf(
            "Riviera" to listOf("Hisense", "RCA"), "Indurama" to listOf("RCA"), "Global" to listOf("RCA"),
            "Diggio" to emptyList(), "Innova" to emptyList(), "Tekno" to emptyList(), "StarGold" to emptyList(),
            "Blaupunkt" to listOf("KTC"), "KTC" to listOf("Blaupunkt"),
        )

        /** La señal de subir volumen que ya obedeció un televisor real de esa marca. */
        private val confirmed = mapOf("Riviera" to "NEC 40 1a")

        fun read(input: InputStream): IrBook = GZIPInputStream(input).bufferedReader().useLines { lines ->
            val signals = ArrayList<IrSignal?>()
            val brands = LinkedHashMap<String, MutableList<Candidate>>()
            var listing = true
            for (line in lines) {
                if (line == "-") { listing = false; continue }
                if (listing) { signals += IrSignal.parse(line); continue }
                val (brand, weight, buttons) = line.split('\t')
                val remote = IrRemote(buttons.split(',').mapNotNull { b -> signals[b.substringAfter('=').toInt()]?.let { b.substringBefore('=') to it } }.toMap())
                brands.getOrPut(brand) { mutableListOf() } += Candidate(remote, weight.toInt(), 0, brand)
            }
            IrBook(brands)
        }

        fun write(remotes: Map<String, List<IrRemote>>): String {
            val number = LinkedHashMap<IrSignal, Int>()
            val lines = remotes.toSortedMap(String.CASE_INSENSITIVE_ORDER).flatMap { (brand, list) ->
                list.groupingBy { it.buttons }.eachCount().map { (buttons, count) ->
                    "$brand\t$count\t" + buttons.entries.joinToString(",") { "${it.key}=${number.getOrPut(it.value) { number.size }}" }
                }
            }
            return (number.keys.map { it.text } + "-" + lines).joinToString("\n")
        }
    }
}
