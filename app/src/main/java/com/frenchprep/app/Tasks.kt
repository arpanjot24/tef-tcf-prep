package com.frenchprep.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun TaskListScreen(speaking: Boolean) {
    val app = LocalApp.current
    val list = if (speaking) app.content.speaking else app.content.writing
    Page(if (speaking) "Speaking" else "Writing") { pad ->
        FilteredList(list, { it.exam }, pad = pad, header = {
            Text(if (speaking) "Read the task, start the timer and speak out loud. Use 🎤 to see what the phone understood (good pronunciation practice!), then compare with the model answer."
                 else "Write within the time limit. Watch the word count, then check yourself against the examiner checklist and the model answer.",
                style = MaterialTheme.typography.bodyMedium)
        }, row = { t ->
            ListRow(t.title, "${t.exam} · ${t.task} · ${t.minutes} min", null) {
                app.go(if (speaking) Screen.SpeakingTask(t) else Screen.WritingTask(t))
            }
        })
    }
}

@Composable
fun TimerBar(minutes: Int) {
    var left by remember { mutableIntStateOf(minutes * 60) }
    var running by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        while (running && left > 0) { delay(1000); left-- }
        if (left == 0) running = false
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("⏱ %d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.titleLarge,
            color = if (left < 60) Bad else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        TextButton(onClick = { running = !running }) { Text(if (running) "Pause" else if (left == minutes * 60) "Start" else "Resume") }
        TextButton(onClick = { running = false; left = minutes * 60 }) { Text("Reset") }
    }
}

private val checklist = listOf(
    "I did everything the task asked (format, every point, word count)",
    "Clear structure: intro, paragraphs, conclusion",
    "I used connectors (d'abord, de plus, cependant, donc…)",
    "Varied vocabulary: no word repeated again and again",
    "Agreements checked (adjectives, participles with être)",
    "Tenses checked (passé composé / imparfait, subjonctif after il faut que)",
    "Right register (tu vs vous, formal opening and closing)",
)

@Composable
private fun TaskHeader(t: Task) {
    Text("${t.exam} · ${t.task}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Card { Text(t.prompt, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyLarge) }
    SectionTitle("Tips")
    t.tips.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun ModelAnswer(model: String) {
    val app = LocalApp.current
    var show by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { show = !show }, Modifier.fillMaxWidth()) { Text(if (show) "Hide model answer" else "Show model answer") }
    if (show) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(12.dp)) {
            TextButton(onClick = { app.speech.say(model) }) { Text("▶ Listen to the model") }
            Text(model, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun WritingScreen(t: Task) {
    val app = LocalApp.current
    var text by remember { mutableStateOf(app.store.draft(t.id)) }
    val words = text.split(Regex("[\\s’']+")).count { it.any(Char::isLetter) }
    val checks = remember { mutableStateListOf<Boolean>().apply { repeat(checklist.size) { add(false) } } }
    Page(t.title) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskHeader(t)
            TimerBar(t.minutes)
            OutlinedTextField(text, { text = it; app.store.saveDraft(t.id, it) }, Modifier.fillMaxWidth().heightIn(min = 220.dp),
                label = { Text("Your text (saved automatically)") })
            AccentBar { text += it; app.store.saveDraft(t.id, text) }
            val color = when {
                t.minWords > 0 && words < t.minWords -> Bad
                t.maxWords > 0 && words > t.maxWords -> Bad
                else -> Good
            }
            Text("$words words" + (if (t.minWords > 0) " (target ${t.minWords}–${t.maxWords})" else ""), color = color, fontWeight = FontWeight.SemiBold)
            SectionTitle("Examiner checklist")
            checklist.forEachIndexed { i, c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checks[i], { checks[i] = it })
                    Text(c, style = MaterialTheme.typography.bodyMedium)
                }
            }
            ModelAnswer(t.model)
        }
    }
}

@Composable
fun SpeakingScreen(t: Task) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    var transcript by remember { mutableStateOf(app.store.draft(t.id)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!said.isNullOrBlank()) {
                transcript = (if (transcript.isBlank()) "" else "$transcript\n") + said
                app.store.saveDraft(t.id, transcript)
            }
        }
    }
    fun record() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-CA")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Parlez en français…")
        try { launcher.launch(i) } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "No speech recognizer on this phone. Install the Google app.", Toast.LENGTH_LONG).show()
        }
    }
    Page(t.title) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskHeader(t)
            TimerBar(t.minutes)
            Button(onClick = { record() }, Modifier.fillMaxWidth()) { Text("🎤 Speak (tap again for each new sentence)") }
            if (transcript.isNotBlank()) {
                Card {
                    Column(Modifier.padding(12.dp)) {
                        Text("What the phone heard:", fontWeight = FontWeight.Bold)
                        Text(transcript, style = MaterialTheme.typography.bodyLarge)
                        Text("If a word came out wrong, your pronunciation of it probably needs work.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { transcript = ""; app.store.saveDraft(t.id, "") }) { Text("Clear") }
                    }
                }
            }
            ModelAnswer(t.model)
        }
    }
}
