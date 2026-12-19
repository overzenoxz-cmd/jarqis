package com.jarvis.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/** Suara Jarvis memakai Text-to-Speech bawaan Android (bahasa Indonesia, nada lebih berat). */
class TtsManager(context: Context) : TextToSpeech.OnInitListener {

    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = INDONESIAN
            tts.setPitch(0.8f)
            tts.setSpeechRate(0.95f)
            ready = true
        }
    }

    /** [onDone] dipanggil dari thread lain setelah selesai bicara (atau langsung jika TTS belum siap). */
    fun speak(text: String, locale: Locale = INDONESIAN, onDone: (() -> Unit)? = null) {
        if (!ready || text.isBlank()) {
            onDone?.invoke()
            return
        }
        tts.setLanguage(locale)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                onDone?.invoke()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                onDone?.invoke()
            }
        })
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }

    companion object {
        val INDONESIAN: Locale = Locale("id", "ID")
    }
}
