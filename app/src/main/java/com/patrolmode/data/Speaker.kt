package com.patrolmode.data

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Spoken alerts in Arabic or English using the phone's text-to-speech engine. */
class Speaker(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false

    override fun onInit(status: Int) { ready = status == TextToSpeech.SUCCESS }

    fun say(text: String, arabic: Boolean) {
        if (!ready) return
        val locale = if (arabic) Locale("ar", "AE") else Locale.US
        if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) tts.language = locale
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, text.hashCode().toString())
    }

    fun shutdown() = tts.shutdown()
}
