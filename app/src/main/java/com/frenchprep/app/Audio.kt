package com.frenchprep.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// ======================= Player bar =======================

/**
 * Player for a dialogue or a text cut into sentences: play / pause, previous / next line, repeat one line,
 * speed, and (optionally) the transcript with the line being spoken highlighted. Tap a line to play from it.
 */
@Composable
fun ScriptPlayer(lines: List<String>, transcript: Boolean = true) {
    val app = LocalApp.current
    val speech = app.speech
    val store = app.store
    store.version.intValue
    val mine = speech.owner.value === lines
    val playing = mine && speech.speaking.value
    var pos by remember(lines) { mutableIntStateOf(0) }
    var loop by remember(lines) { mutableStateOf(false) }
    if (mine && speech.line.intValue >= 0) pos = speech.line.intValue
    fun play(from: Int = pos) { pos = from.coerceIn(0, lines.lastIndex); speech.sayLines(lines, from = pos, loop = loop) }
    DisposableEffect(lines) { onDispose { if (speech.owner.value === lines) speech.stop() } }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton(onClick = { play(pos - 1) }, enabled = pos > 0, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("⏮") }
            Button(onClick = { if (playing) speech.stop() else play() }, Modifier.weight(1f)) {
                Text(if (playing) "⏸ Pause" else if (pos > 0) "▶ Resume" else "▶ Play")
            }
            FilledTonalButton(onClick = { play(pos + 1) }, enabled = pos < lines.lastIndex, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("⏭") }
            FilterChip(selected = loop, onClick = { loop = !loop; if (playing) play() }, label = { Text("🔁 Line") })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Speed ×${"%.1f".format(store.speechRate)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(76.dp))
            Slider(value = store.speechRate, onValueChange = { store.speechRate = (it * 10).toInt() / 10f },
                valueRange = 0.5f..1.5f, steps = 9, modifier = Modifier.weight(1f))
        }
        Text("Line ${pos + 1} of ${lines.size}" + if (loop) " · repeating this line" else "",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (transcript) lines.forEachIndexed { i, l ->
            val on = mine && speech.line.intValue == i && speech.speaking.value
            Text(l, style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.fillMaxWidth()
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f), RoundedCornerShape(6.dp))
                    .clickable { play(i) }.padding(horizontal = 6.dp, vertical = 3.dp))
        }
    }
}

// ======================= Voices & audio settings =======================

@Composable
fun VoicesScreen() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val store = app.store
    val speech = app.speech
    store.version.intValue
    val scope = rememberCoroutineScope()
    // Coming back from Android's voice settings: pick up newly installed voices.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) speech.loadVoices() }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }
    fun open(i: Intent) = try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) {
        Toast.makeText(ctx, "Open Settings → System → Languages → Text-to-speech on your phone.", Toast.LENGTH_LONG).show()
    }
    val sample = remember { listOf("A: Bonjour, je vous appelle au sujet de l'appartement. Est-ce qu'il est toujours disponible ?",
        "B: Oui, tout à fait. Il coûte mille deux cents dollars par mois, chauffage compris.") }

    Page("Voices & audio") { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { speech.sayLines(sample) }, Modifier.fillMaxWidth()) { Text("▶ Hear a sample dialogue") }

            SectionTitle("Natural voices (recorded)")
            Text("About 4,000 sentences recorded with neural voices that sound close to real people: every listening dialogue, mock recording, dictation sentence and flashcard. One download, then it works offline.")
            Text("Accent: France French. TEF and TCF recordings use France French speakers too. Verb forms, random numbers and anything not recorded still use the phone's voice.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val prog = VoicePack.progress.floatValue
            when {
                prog >= 0f -> {
                    LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth())
                    Text("Downloading… ${(prog * 100).toInt()}%")
                }
                VoicePack.installed.value -> {
                    Text("✅ Installed (${VoicePack.sizeMb()} MB)", fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = { VoicePack.remove() }) { Text("Remove to free space") }
                }
                else -> Button(onClick = { scope.launch(Dispatchers.IO) { VoicePack.download() } }, Modifier.fillMaxWidth()) {
                    Text("⬇ Download natural voices (${VoicePack.SIZE_MB} MB)")
                }
            }
            VoicePack.error.value?.let { Text(it, color = Bad) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use the recorded voices", fontWeight = FontWeight.SemiBold)
                    Text("Turn off to hear the phone's voice instead (e.g. its Canadian accent)", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = store.useRecorded, onCheckedChange = { store.useRecorded = it })
            }

            SectionTitle("Phone voice (Canadian accent)")
            val ca = speech.hasCanadianVoice()
            Text(if (ca) "✅ A French (Canada) voice is installed." else "⚠️ No French (Canada) voice installed. Install it for a Québec accent:",
                fontWeight = FontWeight.SemiBold)
            Text("1. Tap the button below.\n2. Choose Google's text-to-speech engine → Install voice data → Français (Canada).\n3. Download the high-quality voice, then come back.",
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }, Modifier.fillMaxWidth()) { Text("Install French (Canada) voice") }
            OutlinedButton(onClick = { open(Intent("com.android.settings.TTS_SETTINGS")) }, Modifier.fillMaxWidth()) { Text("Open text-to-speech settings") }
            Text("If Google's engine is missing, install \"Speech Services by Google\" from the Play Store.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Allow online Google voices", fontWeight = FontWeight.SemiBold)
                    Text("More natural, but need internet each time", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = store.onlineVoices, onCheckedChange = { store.onlineVoices = it; speech.loadVoices() })
            }
            val list = speech.allFrench.value
            if (list.isNotEmpty()) {
                Text("French voices on this phone:", style = MaterialTheme.typography.labelLarge)
                list.take(12).forEach { v ->
                    val notInstalled = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in v.features.orEmpty()
                    Text("• ${v.locale.displayCountry} · ${v.name}" + when {
                        notInstalled -> " (not downloaded)"
                        v.isNetworkConnectionRequired -> " (online)"
                        else -> ""
                    }, style = MaterialTheme.typography.bodySmall)
                }
            }

            SectionTitle("Credits")
            Text("Recorded voices made with Piper (github.com/rhasspy/piper). Voice \"siwis\": SIWIS French Speech Synthesis Database, University of Edinburgh, CC BY 4.0. " +
                "Voices \"Pierre\" and \"Jessica\": UPMC / MaryTTS, CC BY-SA 4.0. The recordings are shared under CC BY-SA 4.0.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
