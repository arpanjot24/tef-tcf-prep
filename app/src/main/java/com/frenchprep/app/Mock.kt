package com.frenchprep.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.roundToInt

private val weights = mapOf("A1" to 1, "A2" to 2, "B1" to 3, "B2" to 4, "C1" to 5, "C2" to 6)

/** Weighted score -> TEF Canada scale -> NCLC (approximate). Harder questions count more, as in the real test. */
fun estimate(items: List<Passage>, answers: Map<Pair<Int, Int>, Int>, listening: Boolean): Triple<Int, Int, String> {
    var got = 0; var total = 0; var right = 0
    items.forEachIndexed { i, p -> p.questions.forEachIndexed { j, q ->
        val w = weights[q.level] ?: 2
        total += w
        if (answers[i to j] == q.answer) { got += w; right++ }
    } }
    val max = if (listening) 360 else 300
    val score = (got.toDouble() / total * max).roundToInt()
    val nclc = if (listening) when {
        score >= 316 -> "10+"; score >= 298 -> "9"; score >= 280 -> "8"; score >= 249 -> "7"
        score >= 217 -> "6"; score >= 181 -> "5"; score >= 145 -> "4"; else -> "below 4"
    } else when {
        score >= 263 -> "10+"; score >= 248 -> "9"; score >= 233 -> "8"; score >= 207 -> "7"
        score >= 181 -> "6"; score >= 151 -> "5"; score >= 121 -> "4"; else -> "below 4"
    }
    return Triple(right, score, nclc)
}

@Composable
fun MocksScreen() {
    val app = LocalApp.current
    Page("Mock exams") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Exam conditions: timed, no feedback until the end, each recording plays at most twice. Your score is converted to the TEF Canada scale and an estimated NCLC level. Treat it as a rough guide only.",
                    style = MaterialTheme.typography.bodyMedium)
            }
            items(app.content.mocks) { m ->
                ListRow(m.title, "${m.note}\nReading ${m.readMinutes} min · Listening ${m.listenMinutes} min", null) { app.go(Screen.MockRun(m)) }
            }
            item {
                Note("For writing and speaking under exam conditions, use the TEF/TCF tasks in Writing and Speaking with their timers.")
            }
        }
    }
}

@Composable
fun MockScreen(m: MockExam) {
    val app = LocalApp.current
    var stage by remember { mutableIntStateOf(0) } // 0 intro, 1 reading, 2 listening, 3 results
    val readAns = remember { mutableStateMapOf<Pair<Int, Int>, Int>() }
    val listenAns = remember { mutableStateMapOf<Pair<Int, Int>, Int>() }
    var saved by remember { mutableStateOf(false) }

    Page(m.title) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (stage) {
                0 -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(m.note)
                    Text("Part 1: Reading, ${m.reading.sumOf { it.questions.size }} questions, ${m.readMinutes} min")
                    Text("Part 2: Listening, ${m.listening.sumOf { it.questions.size }} questions, ${m.listenMinutes} min")
                    Text("The timer starts as soon as you begin. When time runs out, your answers are submitted automatically.")
                    Button(onClick = { stage = 1 }, Modifier.fillMaxWidth()) { Text("Start reading") }
                }
                1 -> MockSection(m.reading, m.readMinutes, readAns, listening = false) { stage = 2 }
                2 -> MockSection(m.listening, m.listenMinutes, listenAns, listening = true) { stage = 3; app.speech.stop() }
                else -> {
                    val r = estimate(m.reading, readAns, false)
                    val l = estimate(m.listening, listenAns, true)
                    if (!saved) {
                        saved = true
                        app.store.saveMock(JSONObject().put("id", m.id).put("title", m.title).put("date", LocalDate.now().toString())
                            .put("ce", r.second).put("ceN", r.third).put("co", l.second).put("coN", l.third))
                        listOf(Triple("R", m.reading, readAns), Triple("L", m.listening, listenAns)).forEach { (sec, items, ans) ->
                            items.forEachIndexed { i, p -> p.questions.forEachIndexed { j, q ->
                                val k = "${m.id}/$sec/$i#$j"
                                app.store.recordAnswer(k, app.content.topicOf(k, q), ans[i to j] == q.answer)
                            } }
                        }
                    }
                    MockResults(m, readAns, listenAns, r, l)
                }
            }
        }
    }
}

@Composable
private fun MockSection(items: List<Passage>, minutes: Int, answers: MutableMap<Pair<Int, Int>, Int>, listening: Boolean, onSubmit: () -> Unit) {
    val app = LocalApp.current
    var left by remember { mutableIntStateOf(minutes * 60) }
    val plays = remember { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(Unit) {
        while (left > 0) { delay(1000); left-- }
        onSubmit()
    }
    Column {
        Surface(tonalElevation = 3.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("⏱ %d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.titleLarge,
                    color = if (left < 120) Bad else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Text("${answers.size}/${items.sumOf { it.questions.size }} answered  ")
                Button(onClick = onSubmit) { Text("Submit") }
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(items) { i, p ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Document ${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        p.text?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                        p.script?.let { s ->
                            val used = plays[i] ?: 0
                            Button(onClick = { plays[i] = used + 1; app.speech.sayLines(s) }, enabled = used < 2) {
                                Text("▶ Play recording (${2 - used} left)")
                            }
                        }
                        p.questions.forEachIndexed { j, q ->
                            HorizontalDivider()
                            Text(q.prompt, fontWeight = FontWeight.SemiBold)
                            q.options!!.forEachIndexed { k, opt ->
                                Row(Modifier.fillMaxWidth().selectable(answers[i to j] == k) { answers[i to j] = k },
                                    verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(answers[i to j] == k, { answers[i to j] = k })
                                    Text(opt)
                                }
                            }
                        }
                    }
                }
            }
            item { Button(onClick = onSubmit, Modifier.fillMaxWidth()) { Text(if (listening) "Finish exam" else "Submit reading → go to listening") } }
        }
    }
}

@Composable
private fun MockResults(m: MockExam, ra: Map<Pair<Int, Int>, Int>, la: Map<Pair<Int, Int>, Int>,
                        r: Triple<Int, Int, String>, l: Triple<Int, Int, String>) {
    val app = LocalApp.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp).fillMaxWidth()) {
                    Text("Results", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Reading: ${r.first}/${m.reading.sumOf { it.questions.size }} · ≈ ${r.second}/300 · NCLC ${r.third}")
                    Text("Listening: ${l.first}/${m.listening.sumOf { it.questions.size }} · ≈ ${l.second}/360 · NCLC ${l.third}")
                    Text("Estimate only. NCLC 7 needs about 207/300 in reading and 249/360 in listening.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { SectionTitle("Answers") }
        listOf(m.reading to ra, m.listening to la).forEach { (items, ans) ->
            items.forEachIndexed { i, p -> p.questions.forEachIndexed { j, q ->
                item {
                    val mine = ans[i to j]
                    val ok = mine == q.answer
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text("${if (ok) "✔" else "✘"} [${q.level}] ${q.prompt}", color = if (ok) Good else Bad, fontWeight = FontWeight.SemiBold)
                            if (!ok) Text("Your answer: ${mine?.let { q.options!![it] } ?: "—"}")
                            Text("Correct: ${q.options!![q.answer]}")
                        }
                    }
                }
            } }
        }
        item {
            m.listening.forEach { p -> p.script?.let { s -> Text(s.joinToString("\n"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp)) } }
        }
        item { Button(onClick = { app.back() }, Modifier.fillMaxWidth()) { Text("Done") } }
    }
}

@Composable
fun ProgressScreen() {
    val app = LocalApp.current
    val store = app.store
    store.version.intValue
    val sets = app.content.quizzes.map { it.id to it.title } + (app.content.reading + app.content.listening).map { it.id to it.title }
    Page("Progress") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { MockChart(store.mockHistory()) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Triple("🔥", "${store.streak()}", "day streak"), Triple("🧠", "${store.learnedCount()}", "cards started"),
                        Triple("🏆", "${store.matureCount()}", "memorised")).forEach { (e, v, l) ->
                        Card(Modifier.weight(1f)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(e, fontSize = 20.sp)
                                Text(v, style = MaterialTheme.typography.headlineSmall)
                                Text(l, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
            item {
                val scope = rememberCoroutineScope()
                var msg by remember { mutableStateOf("") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("App version ${BuildConfig.VERSION_NAME}", Modifier.weight(1f))
                    TextButton(onClick = {
                        msg = "Checking…"
                        scope.launch {
                            val r = Updates.check()
                            Updates.latest = r; Updates.dismissed = false
                            msg = if (r == null) "You have the latest version (or no internet)." else ""
                        }
                    }) { Text("Check for updates") }
                }
                if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall)
            }
            item { SettingsSection() }
            item { SectionTitle("Mock exams") }
            val hist = store.mockHistory()
            if (hist.isEmpty()) item { Text("No mock exam yet.") }
            items(hist.reversed()) { h ->
                Text("${h.getString("date")} · ${h.getString("title")}: reading NCLC ${h.getString("ceN")} (${h.getInt("ce")}/300), listening NCLC ${h.getString("coN")} (${h.getInt("co")}/360)")
            }
            item { SectionTitle("Best scores") }
            val done = sets.filter { store.best(it.first) >= 0 }
            if (done.isEmpty()) item { Text("Finish a quiz to see your scores here.") }
            items(done) { (id, title) ->
                val b = store.best(id)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f))
                    Text("$b%", color = if (b >= 80) Good else if (b >= 50) MaterialTheme.colorScheme.onSurface else Bad, fontWeight = FontWeight.Bold)
                }
                LinearProgressIndicator(progress = { b / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
