package com.frenchprep.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ======================= Speech recognition helpers =======================

/** Opens the phone's speech recognizer in Canadian French and returns everything it thinks it heard. */
@Composable
fun rememberSpeechInput(onHeard: (List<String>) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val cb by rememberUpdatedState(onHeard)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK)
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let(cb)
    }
    return {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-CA")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Parlez en français…")
        try { launcher.launch(i) } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "No speech recognizer on this phone. Install or update the Google app.", Toast.LENGTH_LONG).show()
        }
    }
}

/** Ways of saying a card: hints in brackets dropped, "qqn" spelled out, and each "a / b" alternative. */
fun spokenTargets(fr: String): List<String> {
    val clean = fr.replace(Regex("""\([^)]*\)"""), " ").replace("…", " ").replace("qqn", "quelqu'un")
        .replace(Regex("""\s+"""), " ").trim()
    val parts = clean.split(" / ").map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.size < 2) return listOf(clean)
    val out = parts.toMutableList()
    // "un / une collègue" → also "un collègue"
    val last = parts.last().split(" ")
    if (last.size >= 2) parts.dropLast(1).filter { ' ' !in it }.forEach { out += it + " " + last.drop(1).joinToString(" ") }
    return out.distinct()
}

/**
 * Compares what the phone heard with the sentence. Accents don't count (you can't hear a missing accent),
 * extra words lower the score. Several guesses from the recognizer and several ways of saying it: the best match wins.
 */
fun speechCheck(target: String, heard: List<String>): Pair<List<DictWord>, Int> =
    spokenTargets(target).flatMap { t -> heard.map { h ->
        val (words, _) = dictationCheck(t, h)
        val fixed = words.map { if (it.kind == 1) it.copy(kind = 0) else it }
        val n = maxOf(fixed.size, dictTokens(h).size).coerceAtLeast(1)
        fixed to fixed.count { it.kind == 0 } * 100 / n
    } }.maxByOrNull { it.second } ?: (emptyList<DictWord>() to 0)

/** Mic button + result: each word green (recognised) or red (not recognised). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SayIt(target: String, onScore: (Int) -> Unit = {}) {
    var result by remember(target) { mutableStateOf<Pair<List<DictWord>, Int>?>(null) }
    var heard by remember(target) { mutableStateOf("") }
    var best by remember(target) { mutableIntStateOf(-1) }
    val listen = rememberSpeechInput { alts ->
        val r = speechCheck(target, alts)
        result = r; heard = alts.first()
        if (r.second > best) { best = r.second; onScore(r.second) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(onClick = listen, Modifier.fillMaxWidth()) { Text(if (result == null) "🎤 Say it" else "🎤 Try again") }
        result?.let { (words, score) ->
            Text("$score%" + if (best > score) "  (best $best%)" else "", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = if (score >= 80) Good else if (score >= 50) Warn else Bad)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                words.forEach { w -> Text(w.word, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = if (w.kind == 0) Good else Bad) }
            }
            Text("The phone heard: « $heard »", style = MaterialTheme.typography.bodySmall)
            if (score < 80) Text("Red words weren't recognised. Listen again, slow it down, and copy the sounds.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ======================= Repeat after me =======================

@Composable
fun RepeatScreen() {
    val app = LocalApp.current
    val oral = remember { app.content.cards.filter { it.deck.startsWith("Oral: ") }.map { "Oral" to it.fr } }
    val all = remember { app.content.dictation + oral }
    val levels = all.map { it.first }.distinct().sortedBy { if (it == "Oral") 98 else Content.levelRank(it) }
    var level by remember { mutableStateOf<String?>(null) }
    var session by remember { mutableStateOf<List<String>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    val best = remember { mutableStateMapOf<Int, Int>() }

    fun goTo(i: Int) {
        if (i < 0) return
        if (i >= session.size && index < session.size) app.store.bumpToday("actSpeak")
        index = i.coerceAtMost(session.size)
    }

    Page("Repeat after me") { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (session.isEmpty()) {
                Text("Listen to a sentence, then say it. The phone writes down what it understood: green words were recognised, red words weren't. Aim for 80% or more.")
                Note("Tip: play the sentence slowly first, repeat it in your head, then speak at a normal pace. Numbers may come out as digits, which can show a word in red even if you said it right.")
                Text("Choose a level (\"Oral\" = phrases for the speaking exam):", style = MaterialTheme.typography.bodySmall)
                LevelFilter(levels, level) { level = it }
                val pool = all.filter { level == null || it.first == level }
                Button(onClick = { session = pool.shuffled().take(10).map { it.second }; index = 0; best.clear() },
                    enabled = pool.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Start 10 sentences") }
            } else if (index >= session.size) {
                val avg = if (best.isEmpty()) 0 else best.values.sum() / session.size
                Text(if (avg >= 80) "🎉" else if (avg >= 50) "👍" else "💪", fontSize = 48.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("Average: $avg%", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("${best.size} of ${session.size} sentences attempted", modifier = Modifier.align(Alignment.CenterHorizontally))
                Button(onClick = { session = emptyList() }, Modifier.fillMaxWidth()) { Text("Another round") }
                OutlinedButton(onClick = { app.back() }, Modifier.fillMaxWidth()) { Text("Done") }
            } else {
                val s = session[index]
                LinearProgressIndicator(progress = { index / session.size.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text("Sentence ${index + 1} of ${session.size} · swipe to move", style = MaterialTheme.typography.labelLarge)
                LaunchedEffect(index) { app.speech.say(s) }
                Column(Modifier.swipe(onLeft = { goTo(index + 1) }, onRight = { goTo(index - 1) }), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Text(s, Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { app.speech.say(s) }, Modifier.weight(1f)) { Text("▶ Listen") }
                        OutlinedButton(onClick = { app.speech.say(s, 0.6f) }, Modifier.weight(1f)) { Text("🐢 Slow") }
                    }
                    SayIt(s) { score -> best[index] = maxOf(best[index] ?: 0, score) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { goTo(index - 1) }, enabled = index > 0, modifier = Modifier.weight(1f)) { Text("◀ Previous") }
                        Button(onClick = { goTo(index + 1) }, Modifier.weight(1f)) {
                            Text(if (index == session.lastIndex) "See results" else if (best[index] != null) "Next ▶" else "Skip ▶")
                        }
                    }
                }
            }
        }
    }
}

// ======================= Shadowing =======================

/** The lines to shadow: dialogue lines as they are, or a text cut into sentences. */
fun shadowLines(p: Passage): List<String> =
    p.script ?: p.text.orEmpty().split('\n').flatMap { it.split(Regex("""(?<=[.!?])\s+""")) }
        .map { it.trim() }.filter { it.split(' ').size >= 3 }

@Composable
fun ShadowListScreen() {
    val app = LocalApp.current
    Page("Shadowing") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Shadowing: hear one line, then repeat it right away, copying the speed, rhythm and melody. It's one of the fastest ways to speak more fluently.",
                    style = MaterialTheme.typography.bodyMedium)
            }
            item { SectionTitle("Dialogues") }
            items(app.content.listening) { p ->
                ListRow(p.title, "${shadowLines(p).size} lines", p.level) { app.go(Screen.Shadow(p)) }
            }
            item { SectionTitle("Texts, sentence by sentence") }
            items(app.content.reading) { p ->
                ListRow(p.title, "${shadowLines(p).size} sentences", p.level) { app.go(Screen.Shadow(p)) }
            }
        }
    }
}

@Composable
fun ShadowScreen(p: Passage) {
    val app = LocalApp.current
    val lines = remember(p.id) { shadowLines(p) }
    var index by remember { mutableIntStateOf(0) }
    var showText by remember { mutableStateOf(true) }
    val best = remember { mutableStateMapOf<Int, Int>() }
    fun goTo(i: Int) {
        if (i < 0) return
        if (i >= lines.size && index < lines.size) app.store.bumpToday("actSpeak")
        index = i.coerceAtMost(lines.size)
    }
    Page(p.title) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (lines.isEmpty()) { Text("Nothing to shadow here."); return@Column }
            if (index >= lines.size) {
                val avg = if (best.isEmpty()) 0 else best.values.sum() / lines.size
                Text("Average: $avg%", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                Button(onClick = { index = 0; best.clear() }, Modifier.fillMaxWidth()) { Text("Again from the start") }
                OutlinedButton(onClick = { app.back() }, Modifier.fillMaxWidth()) { Text("Done") }
                return@Column
            }
            val line = lines[index]
            val spoken = line.replace(Regex("""^[A-Z]:\s*"""), "")
            LinearProgressIndicator(progress = { index / lines.size.toFloat() }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Line ${index + 1} of ${lines.size}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { showText = !showText }) { Text(if (showText) "Hide text" else "Show text") }
            }
            LaunchedEffect(index) { app.speech.sayLines(listOf(line)) }
            Column(Modifier.swipe(onLeft = { goTo(index + 1) }, onRight = { goTo(index - 1) }), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ElevatedCard(Modifier.fillMaxWidth().clickable { app.speech.sayLines(listOf(line)) }) {
                    Text(if (showText) line else "🔊 Tap to hear the line again", Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { app.speech.sayLines(listOf(line)) }, Modifier.weight(1f)) { Text("▶ Listen") }
                    OutlinedButton(onClick = { app.speech.sayLines(listOf(line), 0.6f) }, Modifier.weight(1f)) { Text("🐢 Slow") }
                }
                SayIt(spoken) { score -> best[index] = maxOf(best[index] ?: 0, score) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { goTo(index - 1) }, enabled = index > 0, modifier = Modifier.weight(1f)) { Text("◀ Previous") }
                    Button(onClick = { goTo(index + 1) }, Modifier.weight(1f)) {
                        Text(if (index == lines.lastIndex) "Finish" else if (best[index] != null) "Next ▶" else "Skip ▶")
                    }
                }
            }
        }
    }
}

// ======================= Oral phrase bank =======================

@Composable
fun PhraseBankScreen() {
    val app = LocalApp.current
    val decks = app.content.cards.filter { it.deck.startsWith("Oral: ") }.groupBy { it.deck }
    Page("Oral phrase bank") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Text("Ready-made phrases for the speaking exam. Tap a phrase to hear it. Practise each group by saying the phrases from the English, or as MCQ.",
                    style = MaterialTheme.typography.bodyMedium)
            }
            decks.forEach { (deck, cards) ->
                item { SectionTitle(deck.removePrefix("Oral: ")) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { app.go(Screen.Review(deck, mode = 2, all = true)) }) { Text("🎤 Practise saying") }
                        OutlinedButton(onClick = { app.go(Screen.Review(deck, mode = 1, all = true)) }) { Text("MCQ") }
                    }
                }
                items(cards) { c ->
                    Column(Modifier.fillMaxWidth().clickable { app.speech.say(c.fr) }.padding(vertical = 4.dp)) {
                        Text("🔊 ${c.fr}", style = MaterialTheme.typography.bodyLarge)
                        Text(c.en, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
