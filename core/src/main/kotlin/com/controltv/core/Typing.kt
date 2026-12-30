package com.controltv.core

import java.text.Normalizer

/** Decide cómo enviar un texto según lo que admita la app abierta en el TV. */
object Typing {
    /** "ñandú" → "nandu". Quita también lo que no exista en un teclado inglés, como los emojis. */
    fun plain(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").filter { it in ' '..'~' }

    enum class Result {
        EXACT,
        /** Se escribió sin tildes ni ñ, porque la app usa su propio teclado. */
        SIMPLIFIED,
        /** No se escribió: el servicio de control del TV descarta las letras fuera de un campo normal. */
        NEEDS_POINTER,
    }

    fun send(text: String, remote: Remote, pointer: Pointer?): Result {
        if (remote.hasTextField) {
            remote.insertText(text)
            return Result.EXACT
        }
        if (pointer == null || !pointer.isOpen) return Result.NEEDS_POINTER
        val simple = plain(text)
        pointer.typeKeys(simple)
        return if (simple == text) Result.EXACT else Result.SIMPLIFIED
    }
}
