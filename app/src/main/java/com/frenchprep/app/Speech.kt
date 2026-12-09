package com.frenchprep.app

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.mutableStateOf
import java.util.Locale

/** Text-to-speech in Canadian French (falls back to France French). */
class Speech(ctx: Context, private val store: Store) {
    val ready = mutableStateOf(false)
    val speaking = mutableStateOf(false)
    val missingVoice = mutableStateOf(false)

    private var tts: TextToSpeech? = null

    /** Installed French voices (Canadian first). Different speakers get different voices when there are several. */
    private var voices: List<Voice> = emptyList()

    init {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val t = tts!!
                val r = t.setLanguage(Locale.CANADA_FRENCH)
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    val r2 = t.setLanguage(Locale.FRENCH)
                    missingVoice.value = r2 == TextToSpeech.LANG_MISSING_DATA || r2 == TextToSpeech.LANG_NOT_SUPPORTED
                }
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) { speaking.value = true }
                    override fun onDone(id: String?) { if (id == "last") speaking.value = false }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { speaking.value = false }
                })
                voices = runCatching {
                    val fr = t.voices.orEmpty().filter {
                        it.locale.language == "fr" && !it.isNetworkConnectionRequired &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                    }
                    val ca = fr.filter { it.locale.country == "CA" }.sortedBy { it.name }
                    ca.ifEmpty { fr.filter { it.locale.country == "FR" }.sortedBy { it.name } }
                }.getOrDefault(emptyList())
                ready.value = true
            } else missingVoice.value = true
        }
    }

    /** Speak one text. Strips the hints in brackets/parentheses that are for reading only. */
    fun say(text: String, rate: Float? = null) = sayLines(listOf(text), rate)

    /**
     * Speak a dialogue. Lines may start with "A:", "B:", "C:"; each speaker gets a different pitch
     * so the listener can tell voices apart.
     */
    fun sayLines(lines: List<String>, rate: Float? = null) {
        val t = tts ?: return
        t.stop()
        t.setSpeechRate(rate ?: store.speechRate)
        lines.forEachIndexed { i, raw ->
            val m = Regex("^([A-Z]):\\s*").find(raw)
            val speaker = m?.groupValues?.get(1)
            val text = clean(raw.removePrefix(m?.value ?: ""))
            val n = when (speaker) { "B" -> 1; "C" -> 2; else -> 0 }
            if (voices.size >= 2) {
                runCatching { t.voice = voices[n % voices.size] }
                // Only two voices: the third speaker still needs to sound different.
                t.setPitch(if (n >= voices.size) 0.85f else 1.0f)
            } else t.setPitch(when (speaker) { "B" -> 1.25f; "C" -> 0.8f; else -> 1.0f })
            val id = if (i == lines.lastIndex) "last" else "u$i"
            t.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), id)
            if (i != lines.lastIndex) t.playSilentUtterance(350, TextToSpeech.QUEUE_ADD, "s$i")
        }
    }

    fun stop() { tts?.stop(); speaking.value = false }

    fun shutdown() { tts?.shutdown(); tts = null }

    private fun clean(s: String) = s
        .replace(Regex("\\([^)]*\\)"), " ")
        .replace("‿", "")
        .replace(" / ", ", ")
        .replace("→", ", ")
        .replace("___", "blanc")
}
