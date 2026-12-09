package com.frenchprep.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Good = Color(0xFF16A34A)
val Bad = Color(0xFFDC2626)

@Composable
fun QuizzesScreen() {
    val app = LocalApp.current
    app.store.version.intValue
    Page("Quizzes & worksheets") { pad ->
        FilteredList(app.content.quizzes.sortedBy { Content.levelRank(it.level) }, { it.level }, pad = pad, row = { q ->
            val best = app.store.best(q.id)
            ListRow(q.title, "${q.questions.size} questions${q.src?.let { " · $it" } ?: ""}",
                if (best >= 0) "Best $best%" else q.level) { app.go(quizScreen(q)) }
        })
    }
}

@Composable
fun PassageListScreen(listening: Boolean) {
    val app = LocalApp.current
    app.store.version.intValue
    val list = if (listening) app.content.listening else app.content.reading
    Page(if (listening) "Listening" else "Reading") { pad ->
        FilteredList(list, { it.level }, pad = pad, header = {
            Text(if (listening) "Press ▶ to hear the recording (up to 2 times, like the exam), then answer. You can see the transcript after you finish."
                 else "Read the text, then answer. In the real exam you have about 1.5 minutes per question.",
                style = MaterialTheme.typography.bodyMedium)
        }, row = { p ->
            val best = app.store.best(p.id)
            ListRow(p.title, "${p.questions.size} questions${p.src?.let { " · $it" } ?: ""}",
                if (best >= 0) "Best $best%" else p.level) { app.go(Screen.QuizRun(p.title, p.id, p)) }
        })
    }
}

/** Runs any question list; shows the reading text or plays the listening script above it. */
@Composable
fun QuizScreen(title: String, id: String, passage: Passage, keys: List<String>? = null) {
    val app = LocalApp.current
    val qs = passage.questions
    var index by remember { mutableIntStateOf(0) }
    val results = remember { mutableStateListOf<Boolean?>().apply { repeat(qs.size) { add(null) } } }
    var plays by remember { mutableIntStateOf(0) }
    var showText by remember { mutableStateOf(true) }
    val finished = index >= qs.size

    fun goTo(i: Int) {
        if (i < 0 || finished) return
        if (i >= qs.size) {
            index = qs.size
            app.store.saveScore(id, results.count { it == true } * 100 / qs.size)
        } else index = i
    }

    Page(title) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            passage.script?.let { script ->
                Card {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { plays++; app.speech.sayLines(script) }, enabled = finished || plays < 2) {
                                Text(if (app.speech.speaking.value) "▶ Playing…" else "▶ Play (${(2 - plays).coerceAtLeast(0)} left)")
                            }
                            Spacer(Modifier.width(8.dp))
                            SpeedPicker()
                        }
                        if (finished) {
                            Spacer(Modifier.height(8.dp))
                            Text("Practise with the transcript: tap a line to play it, 🔁 to repeat it.", fontWeight = FontWeight.Bold)
                            ScriptPlayer(script)
                        }
                    }
                }
            }
            passage.text?.let { text ->
                Card {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Text", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { showText = !showText }) { Text(if (showText) "Hide" else "Show") }
                        }
                        if (showText) Text(text, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        Text("Listen sentence by sentence:", style = MaterialTheme.typography.labelLarge)
                        val sentences = remember(passage.id) { shadowLines(passage) }
                        if (sentences.isNotEmpty()) ScriptPlayer(sentences, transcript = false)
                    }
                }
            }

            if (!finished) {
                val answered = results.count { it != null }
                LinearProgressIndicator(progress = { index / qs.size.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text("Question ${index + 1} of ${qs.size} · $answered answered", style = MaterialTheme.typography.labelLarge)
                Text("Swipe left for the next question, right for the previous one", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Keeps each question's answer when you come back to it.
                val holder = rememberSaveableStateHolder()
                Column(Modifier.fillMaxWidth().swipe(onLeft = { goTo(index + 1) }, onRight = { goTo(index - 1) }),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    holder.SaveableStateProvider(index) {
                        val i = index
                        QuestionCard(qs[i]) { ok ->
                            results[i] = ok
                            val k = keys?.getOrNull(i) ?: "$id#$i"
                            app.store.recordAnswer(k, app.content.topicOf(k, qs[i]), ok)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { goTo(index - 1) }, enabled = index > 0, modifier = Modifier.weight(1f)) { Text("◀ Previous") }
                        val label = when {
                            index == qs.lastIndex -> "See results"
                            results[index] != null -> "Next ▶"
                            else -> "Skip ▶"
                        }
                        if (results[index] != null || index == qs.lastIndex)
                            Button(onClick = { goTo(index + 1) }, Modifier.weight(1f)) { Text(label) }
                        else OutlinedButton(onClick = { goTo(index + 1) }, Modifier.weight(1f)) { Text(label) }
                    }
                }
            } else {
                val right = results.count { it == true }
                val pct = right * 100 / qs.size
                Text(if (pct >= 80) "🎉" else if (pct >= 50) "👍" else "💪", fontSize = 48.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("$right / ${qs.size} correct ($pct%)", style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
                val skipped = results.count { it == null }
                if (skipped > 0) Text("$skipped skipped", modifier = Modifier.align(Alignment.CenterHorizontally))
                val missed = qs.indices.filter { results[it] != true }
                if (missed.isNotEmpty()) {
                    SectionTitle("Review your mistakes")
                    missed.forEach { i ->
                        val q = qs[i]
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(q.prompt, fontWeight = FontWeight.SemiBold)
                                if (results[i] == null) Text("(skipped)", style = MaterialTheme.typography.bodySmall)
                                Text("✔ " + correctText(q), color = Good)
                                q.explain?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        index = 0; plays = 0
                        for (i in results.indices) results[i] = null
                    }, Modifier.weight(1f)) { Text("Try again") }
                    Button(onClick = { app.back() }, Modifier.weight(1f)) { Text("Done") }
                }
            }
        }
    }
}

fun correctText(q: Question) = when {
    q.options != null -> q.options[q.answer]
    q.typed != null -> q.typed.first()
    else -> q.self ?: ""
}

@Composable
fun SpeedPicker() {
    val store = LocalApp.current.store
    store.version.intValue
    val speeds = listOf(0.7f, 0.9f, 1.0f)
    TextButton(onClick = {
        val i = speeds.indexOfFirst { kotlin.math.abs(it - store.speechRate) < 0.01f }
        store.speechRate = speeds[(i + 1) % speeds.size]
    }) { Text("Speed ×${"%.1f".format(store.speechRate)}") }
}

/** One question of any type. Calls onResult once the learner has answered. */
@Composable
fun QuestionCard(q: Question, onResult: (Boolean) -> Unit) {
    var picked by rememberSaveable { mutableIntStateOf(-1) }
    var typed by rememberSaveable { mutableStateOf("") }
    var checked by rememberSaveable { mutableStateOf<String?>(null) } // feedback text
    var ok by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var revealed by rememberSaveable { mutableStateOf(false) }

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(q.prompt, style = MaterialTheme.typography.titleMedium)
            when {
                q.options != null -> q.options.forEachIndexed { i, opt ->
                    val border = when {
                        picked < 0 -> null
                        i == q.answer -> BorderStroke(2.dp, Good)
                        i == picked -> BorderStroke(2.dp, Bad)
                        else -> null
                    }
                    OutlinedButton(onClick = {
                        if (picked < 0) { picked = i; ok = i == q.answer; onResult(i == q.answer) }
                    }, border = border ?: ButtonDefaults.outlinedButtonBorder(true), modifier = Modifier.fillMaxWidth()) {
                        Text(opt, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
                    }
                }
                q.typed != null -> {
                    fun check() {
                        if (ok != null || typed.isBlank()) return
                        val t = normalize(typed)
                        val answers = q.typed.map { normalize(it) }
                        when {
                            t in answers -> { ok = true; checked = "Correct!" }
                            stripAccents(t) in answers.map { stripAccents(it) } -> { ok = true; checked = "Correct, but watch the accents: ${q.typed.first()}" }
                            else -> { ok = false; checked = "Answer: ${q.typed.first()}" }
                        }
                        onResult(ok!!)
                    }
                    OutlinedTextField(typed, { if (ok == null) typed = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Your answer") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { check() }))
                    AccentBar { typed += it }
                    if (ok == null) Button(onClick = { check() }, enabled = typed.isNotBlank()) { Text("Check") }
                }
                else -> {
                    if (!revealed) OutlinedButton(onClick = { revealed = true }) { Text("Say/write your answer, then show the model") }
                    else {
                        Text(q.self ?: "", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        if (ok == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { ok = true; onResult(true) }) { Text("I got it ✔") }
                            OutlinedButton(onClick = { ok = false; onResult(false) }) { Text("I missed it ✘") }
                        }
                    }
                }
            }
            if (ok != null) {
                checked?.let { Text(it, color = if (ok == true) Good else Bad, fontWeight = FontWeight.SemiBold) }
                if (q.options != null) Text(if (ok == true) "Correct!" else "Not quite.", color = if (ok == true) Good else Bad, fontWeight = FontWeight.SemiBold)
                q.explain?.let { Text("💡 $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** Quick buttons for French characters that are hard to type on an English keyboard. */
@Composable
fun AccentBar(onChar: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf("é", "è", "ê", "à", "â", "ç", "ù", "û", "ô", "î", "ë", "œ").forEach { c ->
            Surface(onClick = { onChar(c) }, shape = MaterialTheme.shapes.small, tonalElevation = 3.dp, modifier = Modifier.weight(1f)) {
                Text(c, Modifier.padding(vertical = 8.dp), textAlign = TextAlign.Center)
            }
        }
    }
}
