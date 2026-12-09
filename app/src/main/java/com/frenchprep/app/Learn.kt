package com.frenchprep.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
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
    LaunchedEffect(lesson.id) { if (lesson.level != "EXAM") app.store.markLessonRead(lesson.id) }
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
                if (lesson.level != "EXAM" && lessonBlanks(lesson, emptyList(), 1).isNotEmpty())
                    OutlinedButton(onClick = { app.go(Screen.Recall(lesson)) }, modifier = Modifier.fillMaxWidth()) { Text("Quick recall check (fill in the blanks)") }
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
                    Text("New cards per day", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    FilledTonalIconButton(onClick = { store.newPerDay = (store.newPerDay - 5).coerceAtLeast(5) }) { Text("−", style = MaterialTheme.typography.titleLarge) }
                    Text("${store.newPerDay}", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.width(48.dp))
                    FilledTonalIconButton(onClick = { store.newPerDay = (store.newPerDay + 5).coerceAtMost(100) }) { Text("+", style = MaterialTheme.typography.titleLarge) }
                }
                Text("How cards are shown (from now on):", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Flip card", "MCQ", "Say it aloud").forEachIndexed { i, label ->
                        FilterChip(selected = store.cardMode == i, onClick = { store.cardMode = i }, label = { Text(label) })
                    }
                }
                Text(listOf("See the word, remember the meaning, then rate yourself.",
                    "Pick the right meaning out of 4 choices.",
                    "See the English and say the French; the phone checks what you said.")[store.cardMode],
                    style = MaterialTheme.typography.bodySmall)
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

/** Four choices for a card: the right answer + 3 others from the same deck (then the same level if the deck is small). */
fun cardChoices(card: Card, all: List<Card>, reverse: Boolean, rnd: kotlin.random.Random = kotlin.random.Random.Default): List<String> {
    fun side(c: Card) = if (reverse) c.fr else c.en
    val right = side(card)
    val seen = mutableSetOf(normalize(right))
    val picks = mutableListOf<String>()
    val sameDeck = all.filter { it.deck == card.deck }.shuffled(rnd)
    val sameLevel = all.filter { it.deck != card.deck && it.level == card.level }.shuffled(rnd).take(300)
    for (c in sameDeck + sameLevel) {
        if (picks.size == 3) break
        val s = side(c)
        if (s.isNotBlank() && seen.add(normalize(s))) picks += s
    }
    return (picks + right).shuffled(rnd)
}

@Composable
fun ReviewScreen(deck: String?, modeOverride: Int? = null, practiseAll: Boolean = false) {
    val app = LocalApp.current
    val store = app.store
    store.version.intValue
    var mode by remember { mutableIntStateOf(modeOverride ?: store.cardMode) }
    val mcq = mode == 1
    val say = mode == 2
    var reverse by remember { mutableStateOf(false) }
    // Build the queue once: due cards first, then new cards up to today's limit (or the whole deck when practising).
    val queue = remember(deck) {
        val pool = app.content.cards.filter { deck == null || it.deck == deck }
        if (practiseAll) mutableStateListOf<Card>().apply { addAll(pool.shuffled()) }
        else {
            val due = pool.filter { store.isDue(it.id) }.shuffled()
            val newLimit = (store.newPerDay - store.newSeenToday()).coerceAtLeast(0)
            val fresh = pool.filter { store.state(it.id) == null }.take(newLimit)
            mutableStateListOf<Card>().apply { addAll(due); addAll(fresh) }
        }
    }
    var shown by remember { mutableStateOf(false) }
    var picked by remember { mutableIntStateOf(-1) }
    var sayScore by remember { mutableIntStateOf(-1) }
    var done by remember { mutableIntStateOf(0) }

    fun reset() { shown = false; picked = -1; sayScore = -1 }
    fun gradeAndNext(card: Card, g: Int) {
        store.grade(card.id, g)
        queue.removeAt(0)
        if (g == 0) queue.add(card) // see it again this session
        else done++
        reset()
    }
    /** Skip = move the card to the end of the queue without grading it. */
    fun skip() { if (queue.size > 1) queue.add(queue.removeAt(0)); reset() }

    Page(deck?.removePrefix("Lesson: ")?.removePrefix("Oral: ") ?: "Today's review", actions = {
        TextButton(onClick = {
            mode = (mode + 1) % 3
            if (modeOverride == null) store.cardMode = mode
            reset()
        }) { Text(listOf("Flip", "MCQ", "Say")[mode] + " ⇄") }
        if (!say) TextButton(onClick = { reverse = !reverse; reset() }) { Text(if (reverse) "EN→FR" else "FR→EN") }
    }) { pad ->
        val card = queue.firstOrNull()
        val choices = if (card != null && mcq) remember(card.id, reverse) { cardChoices(card, app.content.cards, reverse) } else emptyList()
        val rightIdx = card?.let { choices.indexOf(if (reverse) it.fr else it.en) } ?: -1
        // Grade a swipe would give: answered cards move on with their grade, unanswered ones are skipped.
        val pending: Int? = when {
            mcq && picked >= 0 -> if (picked == rightIdx) 2 else 0
            say && sayScore >= 0 -> if (sayScore >= 80) 2 else 0
            say && shown -> 0
            else -> null
        }
        val onSwipe = { if (card != null) { if (pending != null) gradeAndNext(card, pending) else skip() } }
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize().swipe(onLeft = onSwipe, onRight = onSwipe),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (card == null) {
                Spacer(Modifier.height(48.dp))
                Text("🎉", fontSize = 56.sp)
                Text(if (done > 0) "Done! You reviewed $done card(s)." else "Nothing due here right now.",
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text("Come back tomorrow, or raise 'New cards per day' on the Flashcards page.", textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { app.back() }) { Text("Back") }
                return@Column
            }
            val isNew = store.state(card.id) == null
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(card.level)
                if (isNew) Pill("NEW", MaterialTheme.colorScheme.tertiary)
                Text(card.deck.removePrefix("Lesson: ").removePrefix("Oral: "), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${queue.size} left", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            when (mode) {
            0 -> {
                Card(Modifier.fillMaxWidth().weight(1f).clickable { shown = true; if (reverse) app.speech.say(card.fr) }, shape = MaterialTheme.shapes.extraLarge) {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (reverse) "ENGLISH" else "FRANÇAIS", style = eyebrow(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        Text(if (reverse) card.en else card.fr, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        if (!reverse) {
                            Spacer(Modifier.height(12.dp))
                            FilledTonalIconButton(onClick = { app.speech.say(card.fr) }, Modifier.size(48.dp)) { Icon(Icons.Default.PlayArrow, "Listen") }
                        }
                        if (shown) {
                            HorizontalDivider(Modifier.padding(vertical = 20.dp).fillMaxWidth(0.4f), color = MaterialTheme.colorScheme.outlineVariant)
                            Text(if (reverse) card.fr else card.en, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.primary)
                        } else {
                            Spacer(Modifier.height(28.dp))
                            Text("Tap the card to see the answer", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                if (shown) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val cs = MaterialTheme.colorScheme
                        listOf(Triple("Again", 0, Bad), Triple("Hard", 1, Warn), Triple("Good", 2, Good), Triple("Easy", 3, cs.primary)).forEach { (label, g, c) ->
                            Button(onClick = { gradeAndNext(card, g) }, modifier = Modifier.weight(1f).height(52.dp), contentPadding = PaddingValues(4.dp),
                                shape = MaterialTheme.shapes.medium,
                                colors = ButtonDefaults.buttonColors(containerColor = c.copy(alpha = 0.14f), contentColor = c)) { Text(label) }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { skip() }, Modifier.weight(1f).height(52.dp)) { Text("Skip") }
                        Button(onClick = { shown = true; if (reverse) app.speech.say(card.fr) }, Modifier.weight(2f).height(52.dp)) { Text("Show answer") }
                    }
                }
            }
            1 -> {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (reverse) card.en else card.fr, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                            if (!reverse) IconButton(onClick = { app.speech.say(card.fr) }) { Icon(Icons.Default.PlayArrow, "Listen") }
                            Text(if (reverse) "Choose the French" else "Choose the meaning", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    choices.forEachIndexed { i, opt ->
                        OptionRow(i, opt, optState(i, picked, rightIdx)) { if (picked < 0) { picked = i; app.speech.say(card.fr) } }
                    }
                    if (picked >= 0) Text(if (picked == rightIdx) "Correct!" else "Not quite. The answer is highlighted in green.",
                        color = if (picked == rightIdx) Good else Bad, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        picked < 0 -> OutlinedButton(onClick = { skip() }, Modifier.fillMaxWidth()) { Text("Skip ▶") }
                        picked == rightIdx -> {
                            OutlinedButton(onClick = { gradeAndNext(card, 3) }, Modifier.weight(1f)) { Text("Too easy") }
                            Button(onClick = { gradeAndNext(card, 2) }, Modifier.weight(2f)) { Text("Next ▶") }
                        }
                        else -> Button(onClick = { gradeAndNext(card, 0) }, Modifier.fillMaxWidth()) { Text("Next ▶ (I'll see it again)") }
                    }
                }
            }
            else -> {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(card.en, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                            Text("Say it in French", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    key(card.id) { SayIt(card.fr) { score -> sayScore = maxOf(sayScore, score); shown = true } }
                    if (shown) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(card.fr, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            IconButton(onClick = { app.speech.say(card.fr) }) { Icon(Icons.Default.PlayArrow, "Listen") }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        sayScore >= 80 -> {
                            OutlinedButton(onClick = { gradeAndNext(card, 3) }, Modifier.weight(1f)) { Text("Too easy") }
                            Button(onClick = { gradeAndNext(card, 2) }, Modifier.weight(2f)) { Text("Next ▶") }
                        }
                        shown -> Button(onClick = { gradeAndNext(card, 0) }, Modifier.fillMaxWidth()) { Text("Next ▶ (I'll see it again)") }
                        else -> {
                            OutlinedButton(onClick = { skip() }, Modifier.weight(1f)) { Text("Skip ▶") }
                            OutlinedButton(onClick = { shown = true; app.speech.say(card.fr) }, Modifier.weight(1f)) { Text("I don't know") }
                        }
                    }
                }
            }
            }
        }
    }
}
