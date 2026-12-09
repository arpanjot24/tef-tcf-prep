package com.frenchprep.app

import android.content.Context
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Recorded neural voices (Québec French), downloaded once as a zip of mp3 files.
 * Each file is named after a hash of (speaker, text), so the app finds the recording for any line it speaks.
 * Lines without a recording (verb forms, random numbers…) still use the phone's voice.
 */
object VoicePack {
    const val VERSION = 1
    const val SIZE_MB = 40
    val URL_ZIP = "https://github.com/${BuildConfig.GITHUB_REPO}/releases/download/voices-v$VERSION/voices-v$VERSION.zip"

    /** Text as it is spoken: reading hints removed. Shared by the phone voice and the recordings. */
    fun clean(s: String) = s
        .replace(Regex("\\([^)]*\\)"), " ")
        .replace("‿", "")
        .replace(" / ", ", ")
        .replace("→", ", ")
        .replace("___", "blanc")
        .replace(Regex("\\s+"), " ").trim()

    /** "B: Bonjour" → ("B", "Bonjour"). Lines without a speaker get null. */
    fun parse(raw: String): Pair<String?, String> {
        val m = Regex("^([A-Z]):\\s*").find(raw)
        return m?.groupValues?.get(1) to clean(raw.removePrefix(m?.value ?: ""))
    }

    fun key(speaker: String?, text: String): String =
        MessageDigest.getInstance("SHA-1").digest("${speaker ?: "-"}|$text".toByteArray()).joinToString("") { "%02x".format(it) }.take(20)

    /** Every line worth recording, as (speaker, text). Listening material first, then flashcards. */
    fun inventory(c: Content): List<Pair<String?, String>> {
        val lines = mutableListOf<String>()
        c.listening.forEach { lines += it.script.orEmpty() }
        c.mocks.forEach { m -> m.listening.forEach { lines += it.script.orEmpty() } }
        c.reading.forEach { lines += shadowLines(it) }
        c.dictation.forEach { lines += it.second }
        c.cards.forEach { lines += it.fr }
        return lines.map { parse(it) }.filter { it.second.any { ch -> ch.isLetter() } }.distinct()
    }

    // ---- install state ----
    val installed = mutableStateOf(false)
    val progress = mutableFloatStateOf(-1f) // -1 = idle, 0..1 = downloading
    val error = mutableStateOf<String?>(null)
    private var dir: File? = null

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "voices")
        installed.value = File(dir, "v$VERSION.ok").exists()
    }

    fun file(speaker: String?, text: String): File? =
        if (!installed.value) null else File(dir, key(speaker, text) + ".mp3").takeIf { it.exists() }

    /** Downloads and unpacks the pack. Call off the main thread. */
    fun download() {
        val d = dir ?: return
        error.value = null; progress.floatValue = 0f
        try {
            val tmp = File(d.parentFile, "voices.zip")
            val c = URL(URL_ZIP).openConnection() as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 30000; c.instanceFollowRedirects = true
            if (c.responseCode != 200) throw Exception("The voice pack isn't available yet (error ${c.responseCode}).")
            val total = c.contentLengthLong.coerceAtLeast(1)
            c.inputStream.use { inp -> tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var got = 0L
                while (true) { val n = inp.read(buf); if (n < 0) break; out.write(buf, 0, n); got += n; progress.floatValue = (got.toFloat() / total).coerceAtMost(0.99f) }
            } }
            d.deleteRecursively(); d.mkdirs()
            ZipInputStream(tmp.inputStream().buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val name = File(e.name).name // never write outside the folder
                    if (!e.isDirectory && name.endsWith(".mp3")) File(d, name).outputStream().use { z.copyTo(it) }
                }
            }
            tmp.delete()
            File(d, "v$VERSION.ok").writeText("ok")
            installed.value = true
        } catch (e: Exception) {
            error.value = e.message ?: "Download failed. Check your internet connection."
        } finally { progress.floatValue = -1f }
    }

    fun remove() { dir?.deleteRecursively(); installed.value = false }

    fun sizeMb(): Int = ((dir?.listFiles()?.sumOf { it.length() } ?: 0L) / 1_000_000).toInt()
}
