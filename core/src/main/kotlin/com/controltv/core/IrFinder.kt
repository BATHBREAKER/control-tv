package com.controltv.core

/**
 * Encuentra el control de un televisor preguntando: envía una señal y la persona dice si funcionó. Empieza por el volumen,
 * porque el encendido apagaría la tele a mitad de la prueba. Solo pregunta por un botón si los controles que quedan no coinciden en él.
 */
class IrFinder(candidates: List<IrBook.Candidate>) {
    private var left = candidates
    private val failed = HashSet<String>()
    private var steps = STEPS
    private var all: List<IrSignal> = emptyList()
    /** Se acabaron las señales más probables del primer botón y quedan otras. */
    private var paused = false

    /** El botón que se está probando; null al terminar. */
    var button: String? = null; private set
    var options: List<IrSignal> = emptyList(); private set
    var index = 0; private set
    val signal get() = options.getOrNull(index)
    /** La persona ya confirmó al menos un botón. */
    var matched = false; private set
    val found get() = button == null && matched
    val exhausted get() = !matched && (button == null || paused)
    /** Las menos probables, que solo se prueban si la persona lo pide con [more]. */
    val untried get() = if (matched) 0 else all.size - options.size

    init { advance() }

    private fun advance() {
        while (steps.isNotEmpty()) {
            val next = steps.first()
            steps = steps.drop(1)
            val different = ranked(next)
            if (different.size > 1 || (!matched && different.isNotEmpty())) {
                button = next
                all = different
                options = different.take(if (matched) LATER_TRIES else FIRST_TRIES)
                index = 0
                return
            }
        }
        button = null
        all = emptyList()
        options = emptyList()
        index = 0
    }

    /** Las señales distintas para [name], de la que más promete a la que menos. */
    private fun ranked(name: String): List<IrSignal> = left.filter { name in it.remote.buttons }.groupBy { it.remote.buttons.getValue(name) }.entries
        // Entre marcas, vale más la señal que usan muchas que la repetida en una sola.
        .sortedWith(compareBy<Map.Entry<IrSignal, List<IrBook.Candidate>>> { e -> e.value.minOf { it.tier } }.thenByDescending { e -> e.value.map { it.brand }.distinct().size }.thenByDescending { e -> e.value.sumOf { it.weight } }
            // Las grabadas en crudo suelen ser copias imprecisas de otras: a igualdad, después.
            .thenBy { e -> e.key.text.startsWith("RAW") })
        .map { it.key }

    fun yes() {
        val name = button ?: return
        val right = signal ?: return
        // Uno que no trae el botón sigue siendo posible, salvo al principio, cuando no hay nada más que lo respalde.
        left = left.filter { it.remote.buttons[name].let { s -> s == right || (s == null && matched) } }
        matched = true
        advance()
    }

    /** false si ya no hay más señales para este botón: se sigue con el siguiente. Si nada ha funcionado, solo con los controles que no lo traen. */
    fun no(): Boolean {
        if (index + 1 < options.size) { index++; return true }
        val name = button ?: return false
        if (matched) failed += name
        else if (options.size < all.size) { paused = true; return false }
        else left = left.filter { name !in it.remote.buttons }
        advance()
        return false
    }

    /** Pasa a las señales que faltaban, aunque no se hayan probado todas las primeras. */
    fun more() {
        if (untried == 0) return
        paused = false
        index = options.size
        options = all
    }

    /** Salta a la señal [at] del primer botón. */
    fun goTo(at: Int) {
        if (matched || all.isEmpty()) return
        if (at >= options.size) more()
        index = at.coerceIn(options.indices)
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
        val STEPS = listOf("VOLUME_UP", "MUTE", "MENU", "DOWN", "OK", "POWER")
        const val FIRST_TRIES = 150
        const val LATER_TRIES = 8
    }
}
