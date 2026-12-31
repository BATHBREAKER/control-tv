package com.controltv.core

/**
 * Encuentra el control de un televisor preguntando: envía una señal y la persona dice si funcionó. Empieza por el volumen,
 * porque el encendido apagaría la tele a mitad de la prueba. Solo pregunta por un botón si los controles que quedan no coinciden en él.
 */
class IrFinder(candidates: List<IrBook.Candidate>) {
    private var left = candidates
    private val failed = HashSet<String>()
    private var steps = STEPS

    /** El botón que se está probando; null al terminar. */
    var button: String? = null; private set
    var options: List<IrSignal> = emptyList(); private set
    var index = 0; private set
    val signal get() = options.getOrNull(index)
    /** La persona ya confirmó al menos un botón. */
    var matched = false; private set
    val found get() = button == null && matched
    val exhausted get() = button == null && !matched

    init { advance() }

    private fun advance() {
        while (steps.isNotEmpty()) {
            val next = steps.first()
            steps = steps.drop(1)
            val different = ranked(next)
            if (different.size > 1 || (!matched && different.isNotEmpty())) {
                button = next
                options = different.take(if (matched) LATER_TRIES else FIRST_TRIES)
                index = 0
                return
            }
        }
        button = null
        options = emptyList()
        index = 0
    }

    /** Las señales distintas para [name], de la que más promete a la que menos. */
    private fun ranked(name: String): List<IrSignal> = left.filter { name in it.remote.buttons }.groupBy { it.remote.buttons.getValue(name) }.entries
        // Entre marcas, vale más la señal que usan muchas que la repetida en una sola.
        .sortedWith(compareBy<Map.Entry<IrSignal, List<IrBook.Candidate>>> { e -> e.value.minOf { it.tier } }.thenByDescending { e -> e.value.map { it.brand }.distinct().size }.thenByDescending { e -> e.value.sumOf { it.weight } })
        .map { it.key }

    fun yes() {
        val name = button ?: return
        val right = signal ?: return
        // Uno que no trae el botón sigue siendo posible, salvo al principio, cuando no hay nada más que lo respalde.
        left = left.filter { it.remote.buttons[name].let { s -> s == right || (s == null && matched) } }
        matched = true
        advance()
    }

    /** false si ya no hay más señales para este botón: se sigue con el siguiente, o termina sin éxito si era el primero. */
    fun no(): Boolean {
        if (index + 1 < options.size) { index++; return true }
        val name = button ?: return false
        if (matched) { failed += name; advance() } else { button = null }
        return false
    }

    fun previous() { if (index > 0) index-- }

    /** No se puede comprobar ahora: queda la señal más probable. */
    fun skip() { if (matched) advance() }

    /** El control más completo de los que quedan, con lo que le falte tomado de los demás. */
    fun result(): IrRemote {
        val order = left.sortedWith(compareBy<IrBook.Candidate> { it.tier }.thenByDescending { it.remote.buttons.size }.thenByDescending { it.weight })
        val buttons = LinkedHashMap<String, IrSignal>()
        for (candidate in order) for ((name, signal) in candidate.remote.buttons) if (name !in failed) buttons.putIfAbsent(name, signal)
        return IrRemote(buttons)
    }

    private companion object {
        val STEPS = listOf("VOLUME_UP", "MUTE", "MENU", "DOWN", "POWER")
        const val FIRST_TRIES = 150
        const val LATER_TRIES = 8
    }
}
