package com.frenchprep.app

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

val Warn = Color(0xFFD97706)

/** Horizontal swipe: left = next, right = previous. Vertical scrolling still works. */
@Composable
fun Modifier.swipe(onLeft: () -> Unit, onRight: () -> Unit): Modifier {
    val left by rememberUpdatedState(onLeft)
    val right by rememberUpdatedState(onRight)
    return this.pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                val limit = 80.dp.toPx()
                if (total < -limit) left() else if (total > limit) right()
            },
        ) { change, dx -> total += dx; change.consume() }
    }
}

// ======================= My mistakes =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MistakesScreen() {
    val app = LocalApp.current
    val store = app.store
    store.version.intValue
    val found = store.mistakes().mapNotNull { app.content.find(it) }
    val groups = found.groupBy { it.set }
    val weak = store.stats().filter { (_, v) -> v[0] + v[1] >= 3 && v[1] * 10 >= (v[0] + v[1]) * 3 }
        .entries.sortedByDescending { (_, v) -> v[1].toDouble() / (v[0] + v[1]) }.take(8)

    Page("My mistakes") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Every question you get wrong in a quiz, reading, listening or mock lands here. Answer it right later and it leaves the list.",
                    style = MaterialTheme.typography.bodyMedium)
            }
            item { SectionTitle("Weak topics") }
            if (weak.isEmpty()) item { Text("Nothing yet. Topics appear after at least 3 answers with 30% or more wrong.") }
            items(weak) { (topic, v) ->
                val total = v[0] + v[1]
                val pct = v[1] * 100 / total
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(app.content.topicTitle(topic), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Text("$pct% wrong", color = if (pct >= 50) Bad else Warn, fontWeight = FontWeight.Bold)
                        }
                        Text("${v[1]} wrong out of $total answers", style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            app.content.lessonForQuiz(topic)?.let { l ->
                                TextButton(onClick = { app.go(Screen.LessonView(l)) }) { Text("📘 Lesson") }
                            }
                            app.content.quiz(topic)?.let { q -> TextButton(onClick = { app.go(quizScreen(q)) }) { Text("✏️ Practise") } }
                            (app.content.reading + app.content.listening).firstOrNull { it.id == topic }?.let { p ->
                                TextButton(onClick = { app.go(Screen.QuizRun(p.title, p.id, p)) }) { Text("↻ Redo") }
                            }
                        }
                    }
                }
            }
            item { SectionTitle("Questions to fix (${found.size})") }
            if (found.isEmpty()) item { Text("No mistakes waiting. 🎉") }
            val quizMistakes = found.filter { it.passage == null }
            if (quizMistakes.size > 1) item {
                Button(onClick = { app.go(practiceScreen("All my grammar mistakes", quizMistakes)) }, Modifier.fillMaxWidth()) {
                    Text("Practise all ${quizMistakes.size} quiz mistakes")
                }
            }
            items(groups.entries.toList()) { (set, list) ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(list.first().setTitle, style = MaterialTheme.typography.titleMedium)
                        list.forEach { f ->
                            HorizontalDivider()
                            Text(f.q.prompt, fontWeight = FontWeight.SemiBold)
                            Text("✔ " + correctText(f.q), color = Good)
                            f.q.explain?.let { Text("💡 $it", style = MaterialTheme.typography.bodySmall) }
                            TextButton(onClick = { store.dismissMistake(f.key) }) { Text("Remove") }
                        }
                        val p = list.first().passage
                        if (p != null) Button(onClick = {
                            app.go(Screen.QuizRun(list.first().setTitle, set, p, p.questions.indices.map { "$set#$it" }))
                        }) { Text(if (p.script != null) "↻ Listen and answer again" else "↻ Read and answer again") }
                        else Button(onClick = { app.go(practiceScreen(list.first().setTitle, list)) }) { Text("Practise these") }
                    }
                }
            }
        }
    }
}

private fun practiceScreen(title: String, list: List<Content.Found>) =
    Screen.QuizRun(title, "mistakes", Passage("mistakes", title, "", null, null, null, list.map { it.q }), list.map { it.key })

// ======================= Study plan & reminders =======================

/** How often to sit a mock, by days left before the exam. */
fun mockEvery(daysLeft: Long) = when { daysLeft > 60 -> 14; daysLeft > 14 -> 7; else -> 3 }

fun phaseAdvice(daysLeft: Long) = when {
    daysLeft < 0 -> "Your exam date has passed. Set a new date if you're taking it again."
    daysLeft <= 7 -> "Final week: light review only. Do your last mock 3–4 days before the exam, re-read your mistakes list, and rest the day before."
    daysLeft <= 30 -> "Exam phase: a mock every 3 days, clear your mistakes list, and do timed writing and speaking tasks every other day."
    daysLeft <= 90 -> "Build phase: B1–B2 lessons, one reading or listening set a day, writing and speaking tasks 3 times a week, a mock every week."
    else -> "Foundation phase: lessons in order, 20 new cards a day, a dictation a day. A mock every two weeks to measure progress."
}

@Composable
fun PlanChecklist(due: Int, newLeft: Int) {
    val app = LocalApp.current
    val s = app.store
    s.version.intValue
    val today = s.today()
    val daysLeft = if (s.examDay >= 0) s.examDay - today else null
    val items = mutableListOf<Triple<Boolean, String, Screen?>>()
    fun line(done: Boolean, text: String, go: Screen?) { items += Triple(done, text, go) }
    line(due == 0 && newLeft == 0 || s.todayCount("actCards") >= 50, "Flashcards (${s.todayCount("actCards")} today)", Screen.Review(null))
    line(s.todayCount("actQuiz") >= 1, "One quiz, reading or listening set", Screen.Quizzes)
    line(s.todayCount("actDict") >= 1, "One dictation (10 sentences)", Screen.Dictation)
    val recall = app.content.lessons.count { s.recallIsDue(it.id) }
    if (recall > 0) line(false, "Lesson recall: $recall lesson(s) due", Screen.RecallHub)
    line(s.todayCount("actSpeak") >= 1, "Speaking: Repeat after me or shadowing", Screen.Repeat)
    if (daysLeft != null && daysLeft >= 0) {
        val last = s.lastMockDay()
        val every = mockEvery(daysLeft)
        line(last != null && today - last < every, "Mock exam (every $every days at this stage)", Screen.Mocks)
    }
    val cs = MaterialTheme.colorScheme
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("TODAY'S PLAN", style = eyebrow(), color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("${items.count { it.first }} / ${items.size} done", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { items.count { it.first } / items.size.toFloat() }, Modifier.fillMaxWidth().height(6.dp),
            color = Good, trackColor = cs.surfaceVariant, drawStopIndicator = {}, gapSize = 0.dp)
        Spacer(Modifier.height(4.dp))
        items.forEach { (done, text, go) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).then(if (!done && go != null) Modifier.clickable { app.go(go) } else Modifier),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(if (done) Good else Color.Transparent)
                    .border(if (done) 0.dp else 1.5.dp, if (done) Good else cs.outline, CircleShape), contentAlignment = Alignment.Center) {
                    if (done) Text("✓", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.width(12.dp))
                Text(text, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium,
                    color = if (done) cs.onSurfaceVariant else cs.onSurface,
                    textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                if (!done && go != null) Text("Go →", style = MaterialTheme.typography.labelLarge, color = cs.primary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlanScreen() {
    val app = LocalApp.current
    val s = app.store
    s.version.intValue
    val ctx = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    var pendingHour by remember { mutableIntStateOf(-1) }
    var note by remember { mutableStateOf("") }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { s.reminderHour = pendingHour; Reminders.schedule(ctx, pendingHour); note = "" }
        else note = "Notifications are blocked. Allow them in Android settings › Apps › Prép TEF/TCF › Notifications."
    }
    fun setReminder(h: Int) {
        if (h >= 0 && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingHour = h; askPermission.launch(Manifest.permission.POST_NOTIFICATIONS); return
        }
        s.reminderHour = h; Reminders.schedule(ctx, h)
    }

    Page("Study plan") { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle("Exam date")
            val day = s.examDay
            Text(if (day < 0) "Not set" else java.time.LocalDate.ofEpochDay(day).toString(), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { picking = true }) { Text(if (day < 0) "Choose date" else "Change date") }
                if (day >= 0) OutlinedButton(onClick = { s.examDay = -1 }) { Text("Clear") }
            }
            if (day >= 0) Note(phaseAdvice(day - s.today()))

            SectionTitle("Today")
            val due = app.content.cards.count { s.isDue(it.id) }
            PlanChecklist(due, (s.newPerDay - s.newSeenToday()).coerceAtLeast(0))

            SectionTitle("Daily reminder")
            Text("A notification at this time if you haven't studied yet that day.", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(-1) + listOf(7, 8, 12, 17, 19, 20, 21)).forEach { h ->
                    FilterChip(selected = s.reminderHour == h, onClick = { setReminder(h) },
                        label = { Text(if (h < 0) "Off" else "%d:00".format(h)) })
                }
            }
            if (note.isNotEmpty()) Text(note, color = Bad)

            SectionTitle("New cards per day")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 20, 30, 50).forEach { n -> FilterChip(selected = s.newPerDay == n, onClick = { s.newPerDay = n }, label = { Text("$n") }) }
            }
        }
    }

    if (picking) {
        val today = s.today()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = if (s.examDay >= 0) s.examDay * DAY_MS else null,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / DAY_MS >= today
            })
        DatePickerDialog(onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { s.examDay = it / DAY_MS }; picking = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } }) {
            DatePicker(state)
        }
    }
}

private const val DAY_MS = 86_400_000L

object Reminders {
    private const val CHANNEL = "daily"

    fun schedule(ctx: Context, hour: Int) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        if (hour < 0) return
        val at = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, at.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
    }

    fun notify(ctx: Context, store: Store) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Daily study reminder", NotificationManager.IMPORTANCE_DEFAULT))
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val due = store.dueCount()
        val left = if (store.examDay >= 0) store.examDay - store.today() else -1
        val text = buildString {
            append(if (due > 0) "$due card(s) to review today." else "Time for today's French practice.")
            if (left > 0) append(" Exam in $left day(s).")
        }
        nm.notify(1, NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_fg).setContentTitle("Prép TEF/TCF 🇨🇦").setContentText(text)
            .setContentIntent(open).setAutoCancel(true).build())
    }

    const val ACTION = "com.frenchprep.app.REMIND"
}

/** Fires the daily reminder, and re-arms it after the phone restarts. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val store = Store(ctx)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Reminders.schedule(ctx, store.reminderHour)
            Reminders.ACTION -> if (store.reminderHour >= 0 && !store.activeToday()) Reminders.notify(ctx, store)
        }
    }
}

// ======================= Dictation =======================

/** Result of comparing one word of the dictation: 0 right, 1 accent mistake, 2 wrong/missing. */
data class DictWord(val word: String, val kind: Int)

private val edgePunct = charArrayOf('.', ',', '!', '?', ';', ':', '«', '»', '"', '“', '”', '-', '—', '–')
fun dictTokens(s: String) = s.replace('’', '\'').split(Regex("""\s+""")).map { it.trim(*edgePunct) }.filter { it.isNotEmpty() }

/** Aligns the typed words with the sentence (LCS, ignoring accents and case). Returns the words and a score 0–100. */
fun dictationCheck(target: String, typed: String): Pair<List<DictWord>, Int> {
    val t = dictTokens(target); val u = dictTokens(typed)
    fun k(w: String) = stripAccents(w.lowercase())
    val dp = Array(t.size + 1) { IntArray(u.size + 1) }
    for (i in t.indices.reversed()) for (j in u.indices.reversed())
        dp[i][j] = if (k(t[i]) == k(u[j])) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
    val match = HashMap<Int, Int>()
    var i = 0; var j = 0
    while (i < t.size && j < u.size) {
        when {
            k(t[i]) == k(u[j]) -> { match[i] = j; i++; j++ }
            dp[i + 1][j] >= dp[i][j + 1] -> i++
            else -> j++
        }
    }
    val words = t.mapIndexed { idx, w ->
        val m = match[idx]
        DictWord(w, when { m == null -> 2; u[m].lowercase() == w.lowercase() -> 0; else -> 1 })
    }
    val score = if (t.isEmpty()) 0 else ((words.count { it.kind == 0 } + 0.5 * words.count { it.kind == 1 }) * 100 / t.size).toInt()
    return words to score
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DictationScreen() {
    val app = LocalApp.current
    val all = app.content.dictation
    val levels = all.map { it.first }.distinct().sortedBy { Content.levelRank(it) }
    var level by remember { mutableStateOf<String?>(null) }
    var session by remember { mutableStateOf<List<String>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<Pair<List<DictWord>, Int>?>(null) }
    val scores = remember { mutableStateListOf<Int>() }

    Page("Dictation") { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (session.isEmpty()) {
                Text("Listen to a sentence and type exactly what you hear. You can replay it as often as you like, or slow it down. Great training for both spelling and listening.")
                LevelFilter(levels, level) { level = it }
                val pool = all.filter { level == null || it.first == level }
                Text("${pool.size} sentences available", style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    session = pool.shuffled().take(10).map { it.second }; index = 0; typed = ""; result = null; scores.clear()
                }, enabled = pool.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Start 10 sentences") }
            } else if (index >= session.size) {
                val avg = if (scores.isEmpty()) 0 else scores.sum() / scores.size
                Text(if (avg >= 85) "🎉" else if (avg >= 60) "👍" else "💪", fontSize = 48.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("Average: $avg%", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                Button(onClick = { session = emptyList() }, Modifier.fillMaxWidth()) { Text("Another round") }
                OutlinedButton(onClick = { app.back() }, Modifier.fillMaxWidth()) { Text("Done") }
            } else {
                val sentence = session[index]
                LinearProgressIndicator(progress = { index / session.size.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text("Sentence ${index + 1} of ${session.size}", style = MaterialTheme.typography.labelLarge)
                LaunchedEffect(index) { app.speech.say(sentence) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { app.speech.say(sentence) }) { Text("▶ Play") }
                    OutlinedButton(onClick = { app.speech.say(sentence, 0.6f) }) { Text("🐢 Slow") }
                }
                OutlinedTextField(typed, { if (result == null) typed = it }, Modifier.fillMaxWidth(), label = { Text("Type what you hear") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = false))
                AccentBar { if (result == null) typed += it }
                val r = result
                if (r == null) {
                    Button(onClick = {
                        val res = dictationCheck(sentence, typed); result = res; scores.add(res.second)
                    }, enabled = typed.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Check") }
                } else {
                    Text("${r.second}%", style = MaterialTheme.typography.headlineSmall,
                        color = if (r.second >= 85) Good else if (r.second >= 60) Warn else Bad, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        r.first.forEach { w ->
                            Text(w.word, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                color = when (w.kind) { 0 -> Good; 1 -> Warn; else -> Bad })
                        }
                    }
                    Text("Green: right · Orange: accent missing or wrong · Red: wrong or missing", style = MaterialTheme.typography.bodySmall)
                    Text("Correct sentence: $sentence")
                    Button(onClick = {
                        index++; typed = ""; result = null
                        if (index >= session.size) app.store.bumpToday("actDict")
                    }, Modifier.fillMaxWidth()) { Text(if (index == session.lastIndex) "See results" else "Next") }
                }
            }
        }
    }
}

// ======================= Settings: appearance & backup =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsSection() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) msg = runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(app.store.exportJson().toByteArray()) }
            "Backup saved. Keep it in Google Drive or send it to yourself."
        }.getOrElse { "Couldn't save the backup: ${it.message}" }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val text = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            app.store.importJson(text)
            Reminders.schedule(ctx, Store(ctx).reminderHour)
            (ctx as? Activity)?.recreate()
        }.onFailure { msg = "Couldn't restore: ${it.message}" }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Audio")
        OutlinedButton(onClick = { app.go(Screen.Voices) }, Modifier.fillMaxWidth()) { Text("🔊 Voices & audio") }
        SectionTitle("Appearance")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Follow phone", "Light", "Dark").forEachIndexed { i, label ->
                FilterChip(selected = app.store.theme.intValue == i, onClick = { app.store.setTheme(i) }, label = { Text(label) })
            }
        }
        SectionTitle("Backup")
        Text("Save all your progress (cards, scores, mistakes, mock history, drafts) to a file, and restore it on a new phone or after reinstalling.",
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { export.launch("prep-tef-backup-${java.time.LocalDate.now()}.json") }) { Text("Export backup") }
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) { Text("Restore backup") }
        }
        Text("Restoring replaces everything on this phone with the backup.", style = MaterialTheme.typography.bodySmall, color = Bad)
        if (msg.isNotEmpty()) Text(msg)
    }
}
