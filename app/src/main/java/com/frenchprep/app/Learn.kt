package com.frenchprep.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------- Lessons ----------------

@Composable
fun LessonsScreen() {
    val app = LocalApp.current
    Page("Lessons") { pad ->
        FilteredList(app.content.lessons, { it.level }, pad = pad, row = { l ->
            ListRow(l.title, l.src, l.level) { app.go(Screen.LessonView(l)) }
        })
    }
}

@Composable
fun LessonScreen(lesson: Lesson) {
    val app = LocalApp.current
    val quiz = app.content.quiz(lesson.quiz)
    Page(lesson.title) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Text("${lesson.level} · Source: ${lesson.src}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Tap any French example to hear it.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(lesson.body) { line -> LessonLine(line) }
            item {
                Spacer(Modifier.height(12.dp))
                if (quiz != null) Button(onClick = { app.go(quizScreen(quiz)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Practise: ${quiz.title} (${quiz.questions.size} questions)")
                }
                if (lesson.level != "EXAM") OutlinedButton(onClick = { app.go(Screen.Review("Lesson: ${lesson.title}")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Memorise this lesson's examples (flashcards)")
                }
            }
        }
    }
}

fun quizScreen(q: QuizSet) = Screen.QuizRun(q.title, q.id, Passage(q.id, q.title, q.level, q.src, null, null, q.questions))

@Composable
fun LessonLine(line: String) {
    val app = LocalApp.current
    when {
        line.startsWith("#") -> Text(line.drop(1).trim(), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
        line.startsWith("-") -> Row { Text("•  "); Text(line.drop(1).trim(), style = MaterialTheme.typography.bodyLarge) }
        line.startsWith("!") -> Note("⚠️ " + line.drop(1).trim())
        line.startsWith("=") -> {
            val (fr, en) = Content.splitExample(line)
            Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().clickable { app.speech.say(fr) }) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(fr, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (en.isNotEmpty()) Text(en, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.PlayArrow, "Listen", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        else -> Text(line, style = MaterialTheme.typography.bodyLarge)
    }
}

// ---------------- Flashcards ----------------

@Composable
fun DecksScreen() {
    val app = LocalApp.current
    val store = app.store
    store.version.intValue
    val byDeck = app.content.cards.groupBy { it.deck }
    val core = app.content.decks.filterNot { it.startsWith("Lesson: ") }
    val fromLessons = byDeck.keys.filter { it.startsWith("Lesson: ") }
    Page("Flashcards") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("How it works: you see a card, try to remember, then rate yourself. Cards you find hard come back sooner, easy ones much later. That's spaced repetition, the fastest way to remember for good.",
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("New cards per day: ${store.newPerDay}", Modifier.weight(1f))
                    TextButton(onClick = { store.newPerDay = (store.newPerDay - 5).coerceAtLeast(5) }) { Text("−5") }
                    TextButton(onClick = { store.newPerDay = (store.newPerDay + 5).coerceAtMost(100) }) { Text("+5") }
                }
                Button(onClick = { app.go(Screen.Review(null)) }, Modifier.fillMaxWidth()) { Text("Review all decks") }
            }
            item { SectionTitle("Vocabulary decks") }
            items(core) { d -> DeckRow(d, byDeck[d].orEmpty()) }
            item { SectionTitle("Lesson examples") }
            items(fromLessons) { d -> DeckRow(d, byDeck[d].orEmpty()) }
        }
    }
}

@Composable
private fun DeckRow(deck: String, cards: List<Card>) {
    val app = LocalApp.current
    val due = cards.count { app.store.isDue(it.id) }
    val seen = cards.count { app.store.state(it.id) != null }
    ListRow(deck.removePrefix("Lesson: "), "${cards.size} cards · ${seen} started · ${cards.firstOrNull()?.level ?: ""}",
        if (due > 0) "$due due" else null) { app.go(Screen.Review(deck)) }
}

@Composable
fun ReviewScreen(deck: String?) {
    val app = LocalApp.current
    val store = app.store
    var reverse by remember { mutableStateOf(false) }
    // Build the queue once: due cards first, then new cards up to today's limit.
    val queue = remember(deck) {
        val pool = app.content.cards.filter { deck == null || it.deck == deck }
        val due = pool.filter { store.isDue(it.id) }.shuffled()
        val newLimit = (store.newPerDay - store.newSeenToday()).coerceAtLeast(0)
        val fresh = pool.filter { store.state(it.id) == null }.take(newLimit)
        mutableStateListOf<Card>().apply { addAll(due); addAll(fresh) }
    }
    var shown by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }

    Page(deck?.removePrefix("Lesson: ") ?: "Today's review", actions = {
        TextButton(onClick = { reverse = !reverse; shown = false }) { Text(if (reverse) "EN→FR" else "FR→EN") }
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (queue.isEmpty()) {
                Spacer(Modifier.height(48.dp))
                Text("🎉", fontSize = 56.sp)
                Text(if (done > 0) "Done! You reviewed $done card(s)." else "Nothing due here right now.",
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text("Come back tomorrow, or raise 'New cards per day' on the Flashcards page.", textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { app.back() }) { Text("Back") }
                return@Column
            }
            val card = queue.first()
            val isNew = store.state(card.id) == null
            Text("${queue.size} left · ${card.deck.removePrefix("Lesson: ")}${if (isNew) " · NEW" else ""}",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            ElevatedCard(Modifier.fillMaxWidth().weight(1f).clickable { shown = true; if (reverse) app.speech.say(card.fr) }) {
                Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (reverse) card.en else card.fr, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                    if (!reverse) IconButton(onClick = { app.speech.say(card.fr) }) { Icon(Icons.Default.PlayArrow, "Listen") }
                    if (shown) {
                        HorizontalDivider(Modifier.padding(vertical = 16.dp))
                        Text(if (reverse) card.fr else card.en, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.primary)
                    } else {
                        Spacer(Modifier.height(24.dp))
                        Text("Tap to show the answer", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            if (shown) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Again" to 0, "Hard" to 1, "Good" to 2, "Easy" to 3).forEach { (label, g) ->
                        val colors = if (g == 0) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary) else ButtonDefaults.buttonColors()
                        Button(onClick = {
                            store.grade(card.id, g)
                            queue.removeAt(0)
                            if (g == 0) queue.add(card) // see it again this session
                            else done++
                            shown = false
                        }, colors = colors, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(label) }
                    }
                }
            } else {
                Button(onClick = { shown = true; if (reverse) app.speech.say(card.fr) }, Modifier.fillMaxWidth()) { Text("Show answer") }
            }
        }
    }
}
