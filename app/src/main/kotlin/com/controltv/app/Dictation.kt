package com.controltv.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** Convierte la voz en texto con el reconocimiento del propio celular. Usar solo desde el hilo principal. */
class Dictation(private val context: Context, private val listener: Listener) {
    interface Listener {
        fun onListening(active: Boolean)
        fun onText(text: String, final: Boolean)
        fun onProblem(message: String)
    }

    private var recognizer: SpeechRecognizer? = null

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onProblem("Este celular no tiene reconocimiento de voz. Instala o activa la app de Google.")
            return
        }
        stop()
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(events)
            it.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language())
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
            )
        }
        listener.onListening(true)
    }

    /** Termina de escuchar; lo ya dicho todavía llega como resultado final. */
    fun finish() { recognizer?.stopListening() }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
        listener.onListening(false)
    }

    private fun language() = Locale.getDefault().let { if (it.language == "es") it.toLanguageTag() else "es-US" }

    private val events = object : RecognitionListener {
        override fun onPartialResults(results: Bundle?) { text(results)?.let { listener.onText(it, false) } }
        override fun onResults(results: Bundle?) {
            stop()
            text(results)?.let { listener.onText(it, true) }
        }
        override fun onError(error: Int) {
            stop()
            listener.onProblem(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No te escuché. Toca el micrófono e inténtalo otra vez."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "El dictado necesita internet en este celular."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta el permiso del micrófono."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El micrófono está ocupado. Inténtalo en un momento."
                    else -> "No se pudo usar el dictado (error $error)."
                },
            )
        }
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(type: Int, params: Bundle?) {}
    }

    private fun text(results: Bundle?) =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
}
