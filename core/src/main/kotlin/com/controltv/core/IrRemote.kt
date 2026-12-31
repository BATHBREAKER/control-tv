package com.controltv.core

/**
 * Los botones de un control infrarrojo, por nombre: los de [Key], las cifras «0» a «9», las apps de [StreamApp] y,
 * cuando van separados, «PLAY» y «PAUSE».
 */
class IrRemote(val buttons: Map<String, IrSignal>) {
    /** Lo que se puede pulsar en pantalla. */
    val available: Set<String> = buttons.keys + (if ("PLAY" in buttons || "PAUSE" in buttons) setOf(Key.PLAY_PAUSE.name) else emptySet())

    fun with(button: String, signal: IrSignal) = IrRemote(buttons + (button to signal))
    fun save() = buttons.entries.joinToString(";") { "${it.key}=${it.value}" }

    /** Como archivo `.ir` de Flipper Zero, para pasarlo a otro celular. Se vuelve a leer con [fromFile]. */
    fun toFile(): String = buildString {
        append("Filetype: IR signals file\nVersion: 1\n")
        for ((name, signal) in buttons) {
            val parts = signal.text.split(' ')
            append("#\nname: ${name.lowercase()}\n")
            if (parts[0] == "RAW") append("type: raw\nfrequency: ${parts[1]}\nduty_cycle: 0.330000\ndata: ${parts.drop(2).joinToString(" ")}\n")
            else append("type: parsed\nprotocol: ${parts[0]}\naddress: ${bytes(parts[1])}\ncommand: ${bytes(parts[2])}\n")
        }
    }

    /** «404» es 04 04 00 00: cuatro bytes, el menor primero. */
    private fun bytes(number: String) = number.uppercase().padStart(8, '0').chunked(2).reversed().joinToString(" ")

    companion object {
        fun load(text: String) = IrRemote(
            text.split(';').mapNotNull { part -> IrSignal.parse(part.substringAfter('='))?.let { part.substringBefore('=') to it } }.toMap(),
        )

        /** Lee un archivo `.ir` de Flipper Zero; null si no trae ningún botón útil. */
        fun fromFile(text: String): IrRemote? {
            val found = HashMap<String, Pair<Int, IrSignal>>()
            val fields = HashMap<String, String>()
            fun finish() {
                val (button, rank) = names[plain(fields["name"].orEmpty())] ?: return
                val signal = signal(fields) ?: return
                if (found[button]?.let { it.first <= rank } != true) found[button] = rank to signal
            }
            for (line in text.lineSequence()) {
                if (line.startsWith('#') || ':' !in line) continue
                val name = line.substringBefore(':').trim()
                if (name == "name") { finish(); fields.clear() }
                fields[name] = line.substringAfter(':').trim()
            }
            finish()
            return found.takeIf { it.isNotEmpty() }?.let { all -> IrRemote(all.mapValues { it.value.second }.toSortedMap()) }
        }

        private fun signal(fields: Map<String, String>): IrSignal? = runCatching {
            // Los bytes vienen al revés: «04 01 00 00» es 0x0104.
            fun number(name: String) = fields.getValue(name).split(' ').reversed().joinToString("").toLong(16)
            if (fields["type"] == "raw") IrSignal.raw(fields.getValue("frequency").toInt(), fields.getValue("data").trim().split(Regex("\\s+")).map(String::toInt))
            else IrSignal.of(fields.getValue("protocol"), number("address"), number("command"))
        }.getOrNull()

        private fun plain(name: String) = name.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '+' || it == '-' }

        /** Cómo llama la gente a cada botón, del nombre más seguro al más dudoso. */
        private val names: Map<String, Pair<String, Int>> = buildMap {
            fun add(button: String, vararg known: String) = known.forEachIndexed { rank, name -> put(name, button to rank) }
            add("POWER", "power", "powertoggle", "poweronoff", "onoff", "pwr", "standby", "tvpower", "powertv", "poweron")
            add("VOLUME_UP", "vol+", "volup", "volumeup", "volume+", "v+", "volu", "vup")
            add("VOLUME_DOWN", "vol-", "voldn", "voldown", "volumedown", "volume-", "v-", "vold", "vdown")
            add("MUTE", "mute", "muting", "silence")
            add("CHANNEL_UP", "ch+", "chnext", "chup", "channelup", "channel+", "channelnext", "p+", "program+", "prog+", "chanup")
            add("CHANNEL_DOWN", "ch-", "chprev", "chdn", "chdown", "channeldown", "channel-", "channelprev", "p-", "program-", "prog-", "chandown")
            add("UP", "up", "arrowup", "uparrow", "cursorup", "navup", "navigateup")
            add("DOWN", "down", "arrowdown", "downarrow", "cursordown", "navdown", "navigatedown")
            add("LEFT", "left", "arrowleft", "leftarrow", "cursorleft", "navleft", "navigateleft")
            add("RIGHT", "right", "arrowright", "rightarrow", "cursorright", "navright", "navigateright")
            add("OK", "ok", "enter", "select", "center", "okenter", "enterok", "cursorenter")
            add("HOME", "home", "smarthub", "smart", "apps", "hub")
            add("MENU", "menu", "settings", "setup", "setupmenu", "tvmenu")
            add("BACK", "back", "return", "exit", "backreturn", "returnback")
            add("INPUT", "source", "input", "tvav", "vinput", "inputselect", "tvvideo", "inputs", "sources", "avtv", "av", "tvinput")
            add("GUIDE", "guide", "epg", "program-guide", "programguide", "tvguide")
            add("PLAY_PAUSE", "playpause", "pauseplay")
            add("PLAY", "play")
            add("PAUSE", "pause")
            add("REWIND", "rew", "rewind", "fastrewind", "backward", "fastba", "rw")
            add("FORWARD", "ff", "fastforward", "forward", "fastfwd", "fwd", "fastfo")
            add("NETFLIX", "netflix")
            add("YOUTUBE", "youtube")
            add("PRIME", "primevideo", "prime", "amazonprime", "amazonprimevideo", "amazon")
            add("DISNEY", "disney+", "disney", "disneyplus")
            for (n in 0..9) add("$n", "$n", "num$n", "number$n", "digit$n", "key$n")
        }
    }
}

/** Un televisor que se maneja con el emisor del celular. Nunca contesta: no hay forma de saber si obedeció. [emit] espera a que la señal termine de salir. */
class IrTv(private val remote: IrRemote, private val emit: (Wave) -> Unit) : SmartTv {
    override val credentials = Credentials(remote.save(), null, false)
    private var toggle = false
    private var playing = true

    private fun send(button: String): Boolean {
        val signal = remote.buttons[button] ?: return false
        toggle = !toggle
        emit(signal.wave(toggle))
        return true
    }

    override fun press(key: Key) {
        when (key) {
            Key.PLAY_PAUSE -> if (!send(key.name)) {
                val (first, second) = if (playing) "PAUSE" to "PLAY" else "PLAY" to "PAUSE"
                playing = !playing
                if (!send(first)) send(second)
            }
            Key.ENTER -> send("OK")
            else -> send(key.name)
        }
    }

    override fun digit(number: Int) { send("$number") }
    override fun type(text: String) = false
    override fun open(app: StreamApp) = send(app.name)
    override fun close() {}
}
