package com.controltv.core

import java.io.File
import java.util.zip.GZIPOutputStream

/**
 * Arma `app/src/main/assets/ir-codes.bin`: `BuildIrCodes <destino> <carpeta de TV>…`, donde cada carpeta tiene una subcarpeta por marca con archivos `.ir`.
 * Se usó con `TVs` de Flipper-IRDB (CC0) y `database/categories/TVs` de flipperdevices/IRDB (MIT). No la ejecuta Gradle.
 */
object BuildIrCodes {
    @JvmStatic fun main(args: Array<String>) {
        val remotes = HashMap<String, MutableList<IrRemote>>()
        val names = HashMap<String, MutableMap<String, Int>>()
        var skipped = 0
        for (root in args.drop(1)) for (folder in File(root).listFiles().orEmpty().filter { it.isDirectory }.sorted()) {
            val name = folder.name.replace('_', ' ').trim()
            val id = name.lowercase().filter(Char::isLetterOrDigit).ifEmpty { continue }
            for (file in folder.walk().filter { it.extension == "ir" }.sorted()) {
                val remote = IrRemote.fromFile(file.readText())
                if (remote == null || STEPS.none { it in remote.buttons }) { skipped++; continue }
                remotes.getOrPut(id) { mutableListOf() } += remote
                names.getOrPut(id) { HashMap() }.merge(name, 1, Int::plus)
            }
        }
        val text = IrBook.write(remotes.entries.associate { (id, list) -> names.getValue(id).maxBy { it.value }.key to list })
        val target = File(args[0])
        GZIPOutputStream(target.outputStream()).use { it.write(text.toByteArray()) }
        val book = IrBook.read(target.inputStream())
        println("${remotes.size} marcas, ${remotes.values.sumOf { it.size }} controles (${book.size} distintos), $skipped sin botones útiles, ${text.length} caracteres, ${target.length()} bytes")
        println("sin volumen: " + remotes.filterValues { l -> l.none { "VOLUME_UP" in it.buttons } }.size)
        for (brand in listOf("Samsung", "LG", "Sony", "RCA", "Hisense", "Hyundai", "Riviera", "Indurama", "Diggio", null)) IrFinder(book.candidates(brand)).let { println("$brand: ${it.options.size} intentos de ${it.button}") }
    }
    private val STEPS = listOf("VOLUME_UP", "MUTE", "MENU", "DOWN", "POWER")
}
