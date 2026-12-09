package com.frenchprep.app

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import java.io.File
import java.util.Locale

/**
 * Plays French aloud. Uses the recorded neural voice pack when it has the line (and the learner wants it),
 * otherwise the phone's text-to-speech in Canadian French (falls back to France French).
 */
class Speech(ctx: Context, private val store: Store) {
    val ready = mutableStateOf(false)
    val speaking = mutableStateOf(false)
    val missingVoice = mutableStateOf(false)

    /** What is playing: the list passed to sayLines and the index of the line being spoken (-1 = none). */
    val owner = mutableStateOf<List<String>?>(null)
    val line = mutableIntStateOf(-1)

    private var tts: TextToSpeech? = null

    /** French voices chosen for speakers (Canadian first). Different speakers get different voices when there are several. */
    private var voices: List<Voice> = emptyList()

    /** Every French voice the phone knows about, for the settings screen. */
    val allFrench = mutableStateOf<List<Voice>>(emptyList())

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
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) = finished(id)
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) = finished(id)
                })
                loadVoices()
                ready.value = true
            } else missingVoice.value = true
        }
    }

    /** Re-reads the phone's voices, e.g. after installing one or switching online voices on. */
    fun loadVoices() {
        val t = tts ?: return
        runCatching {
            val fr = t.voices.orEmpty().filter { it.locale.language == "fr" }
            allFrench.value = fr.sortedWith(compareBy({ it.locale.country != "CA" }, { it.name }))
            val usable = fr.filter {
                (store.onlineVoices || !it.isNetworkConnectionRequired) &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }
            // When online voices are allowed they come first: they sound more natural.
            fun pick(c: String) = usable.filter { it.locale.country == c }
                .sortedWith(compareBy({ store.onlineVoices && !it.isNetworkConnectionRequired }, { it.name }))
            voices = pick("CA").ifEmpty { pick("FR") }
        }
    }

    fun hasCanadianVoice() = allFrench.value.any {
        it.locale.country == "CA" && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
    }

    /** Speak one text. */
    fun say(text: String, rate: Float? = null) = sayLines(listOf(text), rate)

    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var run = 0 // bumped by stop() so an old queue never continues

    /**
     * Speak lines one after another from [from]. Lines may start with "A:", "B:", "C:" (one voice per speaker).
     * With [loop] the line at [from] repeats until stopped.
     */
    fun sayLines(lines: List<String>, rate: Float? = null, from: Int = 0, loop: Boolean = false) {
        stop()
        if (lines.isEmpty()) return
        val my = ++run
        val r = rate ?: store.speechRate
        owner.value = lines
        fun next(i: Int) {
            if (my != run) return
            if (i >= lines.size) { speaking.value = false; line.intValue = -1; return }
            val (speaker, text) = VoicePack.parse(lines[i])
            if (text.isBlank()) return next(i + 1)
            speaking.value = true; line.intValue = i
            val nextIndex = if (loop) i else i + 1
            val after = { main.postDelayed({ next(nextIndex) }, if (loop) 900L else if (i == lines.lastIndex) 0L else 400L); Unit }
            val f = if (store.useRecorded) VoicePack.file(speaker, text) else null
            if (f != null && playFile(f, r, my) { main.post { after() } }) return
            speakTts(speaker, text, r) { main.post { after() } }
        }
        next(from.coerceIn(0, lines.size - 1))
    }

    private fun playFile(f: File, rate: Float, my: Int, done: () -> Unit): Boolean = runCatching {
        val mp = MediaPlayer()
        mp.setDataSource(f.absolutePath)
        mp.prepare()
        if (rate != 1f) runCatching { mp.playbackParams = PlaybackParams().setSpeed(rate) }
        val end = { p: MediaPlayer -> p.release(); if (player === p) player = null; if (my == run) done() }
        mp.setOnCompletionListener { end(it) }
        mp.setOnErrorListener { p, _, _ -> end(p); true }
        player = mp
        mp.start()
        true
    }.getOrDefault(false)

    private val ttsDone = HashMap<String, () -> Unit>()

    private fun speakTts(speaker: String?, text: String, rate: Float, done: () -> Unit) {
        val t = tts ?: return done()
        t.setSpeechRate(rate)
        val n = when (speaker) { "B" -> 1; "C" -> 2; else -> 0 }
        if (voices.size >= 2) {
            runCatching { t.voice = voices[n % voices.size] }
            // Only two voices: the third speaker still needs to sound different.
            t.setPitch(if (n >= voices.size) 0.85f else 1.0f)
        } else {
            voices.firstOrNull()?.let { v -> runCatching { t.voice = v } }
            t.setPitch(when (speaker) { "B" -> 0.8f; "C" -> 1.2f; else -> 1.0f })
        }
        val id = "u${System.nanoTime()}"
        synchronized(ttsDone) { ttsDone[id] = done }
        t.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
    }

    private fun finished(id: String?) { val d = synchronized(ttsDone) { ttsDone.remove(id ?: "") }; d?.invoke() }

    fun stop() {
        run++
        main.removeCallbacksAndMessages(null)
        synchronized(ttsDone) { ttsDone.clear() }
        tts?.stop()
        player?.let { runCatching { it.stop() }; it.release() }; player = null
        speaking.value = false
    }

    fun shutdown() { stop(); tts?.shutdown(); tts = null }
}
