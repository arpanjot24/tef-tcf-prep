package com.frenchprep.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Every screen of the app. A simple back stack replaces a navigation library. */
sealed interface Screen {
    data object Home : Screen
    data object Lessons : Screen
    data class LessonView(val lesson: Lesson) : Screen
    data object Decks : Screen
    data class Review(val deck: String?, val mode: Int? = null, val all: Boolean = false) : Screen
    data object Quizzes : Screen
    data class QuizRun(val title: String, val id: String, val passage: Passage, val keys: List<String>? = null) : Screen
    data object Reading : Screen
    data object Listening : Screen
    data object Writing : Screen
    data class WritingTask(val task: Task) : Screen
    data object Speaking : Screen
    data class SpeakingTask(val task: Task) : Screen
    data object Mocks : Screen
    data class MockRun(val mock: MockExam) : Screen
    data object Progress : Screen
    data object Mistakes : Screen
    data object Plan : Screen
    data object Dictation : Screen
    data object Repeat : Screen
    data object Shadowing : Screen
    data class Shadow(val passage: Passage) : Screen
    data object PhraseBank : Screen
    data object Verbs : Screen
    data object Voices : Screen
    data object Numbers : Screen
    data object RecallHub : Screen
    data class Recall(val lesson: Lesson) : Screen
}

class App(val content: Content, val store: Store, val speech: Speech) {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    fun go(s: Screen) { stack.add(s) }
    fun back() { speech.stop(); if (stack.size > 1) stack.removeAt(stack.lastIndex) }
}

val LocalApp = staticCompositionLocalOf<App> { error("no app") }

class MainActivity : ComponentActivity() {
    private lateinit var app: App

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store(this)
        VoicePack.init(this)
        app = App(Content.load(this), store, Speech(this, store))
        setContent {
            val mode = store.theme.intValue
            val dark = if (mode == 0) isSystemInDarkTheme() else mode == 2
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t))
            }
            AppTheme(dark) {
                CompositionLocalProvider(LocalApp provides app) {
                    val screen = app.stack.last()
                    BackHandler(enabled = app.stack.size > 1) { app.back() }
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ScreenContent(screen)
                        UpdatePopup()
                    }
                }
            }
        }
    }

    override fun onDestroy() { app.speech.shutdown(); super.onDestroy() }
}

/** The page for a screen of the back stack. */
@Composable
fun ScreenContent(screen: Screen) {
    when (screen) {
        Screen.Home -> HomeScreen()
        Screen.Lessons -> LessonsScreen()
        is Screen.LessonView -> LessonScreen(screen.lesson)
        Screen.Decks -> DecksScreen()
        is Screen.Review -> ReviewScreen(screen.deck, screen.mode, screen.all)
        Screen.Quizzes -> QuizzesScreen()
        is Screen.QuizRun -> QuizScreen(screen.title, screen.id, screen.passage, screen.keys)
        Screen.Reading -> PassageListScreen(listening = false)
        Screen.Listening -> PassageListScreen(listening = true)
        Screen.Writing -> TaskListScreen(speaking = false)
        is Screen.WritingTask -> WritingScreen(screen.task)
        Screen.Speaking -> TaskListScreen(speaking = true)
        is Screen.SpeakingTask -> SpeakingScreen(screen.task)
        Screen.Mocks -> MocksScreen()
        is Screen.MockRun -> MockScreen(screen.mock)
        Screen.Progress -> ProgressScreen()
        Screen.Mistakes -> MistakesScreen()
        Screen.Plan -> PlanScreen()
        Screen.Dictation -> DictationScreen()
        Screen.Repeat -> RepeatScreen()
        Screen.Shadowing -> ShadowListScreen()
        is Screen.Shadow -> ShadowScreen(screen.passage)
        Screen.PhraseBank -> PhraseBankScreen()
        Screen.Verbs -> VerbsScreen()
        Screen.Voices -> VoicesScreen()
        Screen.Numbers -> NumbersScreen()
        Screen.RecallHub -> RecallHubScreen()
        is Screen.Recall -> RecallScreen(screen.lesson)
    }
}

/** Standard page: top bar with back button + content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, actions: @Composable RowScope.() -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    val app = LocalApp.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    if (app.stack.size > 1) IconButton(onClick = { app.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        content = content,
    )
}

private val LocalHeroInk = staticCompositionLocalOf { Color.White }

/** A home shortcut: emoji in a tinted square, title and one line of detail. */
data class Tile(val emoji: String, val title: String, val sub: String, val target: Screen, val badge: String? = null)

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val store = app.store
    store.version.intValue // recompose on progress change
    val cs = MaterialTheme.colorScheme
    val due = app.content.cards.count { store.isDue(it.id) }
    val newLeft = (store.newPerDay - store.newSeenToday()).coerceAtLeast(0)
    val daysLeft = if (store.examDay >= 0) (store.examDay - store.today()).takeIf { it >= 0 } else null
    val recallDue = app.content.lessons.count { store.recallIsDue(it.id) }
    val mistakes = store.mistakes().size

    val learn = listOf(
        Tile("📘", "Lessons", "${app.content.lessons.size} grammar & vocab lessons", Screen.Lessons),
        Tile("🗂️", "Flashcards", "${app.content.cards.size} cards, spaced repetition", Screen.Decks),
        Tile("🧠", "Lesson recall", "Quick checks until it sticks", Screen.RecallHub, recallDue.takeIf { it > 0 }?.let { "$it due" }),
        Tile("🔤", "Verbs", "94 verbs · 7 tenses", Screen.Verbs),
    )
    val practise = listOf(
        Tile("✏️", "Quizzes", "${app.content.quizzes.size} sets with answers", Screen.Quizzes),
        Tile("📖", "Reading", "Exam-style texts", Screen.Reading),
        Tile("🎧", "Listening", "Dialogues & messages", Screen.Listening),
        Tile("✍️", "Dictation", "Hear it, type it", Screen.Dictation),
        Tile("📝", "Writing", "TEF A/B · TCF 1–3", Screen.Writing),
        Tile("🔢", "Numbers by ear", "Prices, times, 70–99", Screen.Numbers),
    )
    val speak = listOf(
        Tile("🗣️", "Repeat after me", "Check your pronunciation", Screen.Repeat),
        Tile("🎙️", "Shadowing", "Line by line fluency", Screen.Shadowing),
        Tile("🎤", "Speaking tasks", "TEF & TCF with models", Screen.Speaking),
        Tile("💬", "Phrase bank", "150 exam phrases", Screen.PhraseBank),
    )
    val test = listOf(
        Tile("⏱️", "Mock exams", "Timed, NCLC estimate", Screen.Mocks),
        Tile("🔁", "My mistakes", "Retry what you missed", Screen.Mistakes, mistakes.takeIf { it > 0 }?.toString()),
        Tile("📊", "Progress", "Scores & mock chart", Screen.Progress),
        Tile("🎯", "Study plan", "Exam date & reminders", Screen.Plan),
    )

    Page("Prép TEF · TCF") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column {
                    Text("Bonjour !", style = MaterialTheme.typography.headlineMedium)
                    Text(when {
                        daysLeft == 0L -> "Exam day. Bonne chance !"
                        daysLeft != null -> "$daysLeft days until your exam"
                        else -> "A little every day is how French sticks."
                    }, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                }
            }
            // Today
            item {
                val dark = cs.background.red < 0.3f
                val heroBg = if (dark) cs.primaryContainer else cs.primary
                val heroFg = if (dark) cs.onPrimaryContainer else cs.onPrimary
                Card(colors = CardDefaults.cardColors(containerColor = heroBg, contentColor = heroFg), shape = MaterialTheme.shapes.large) {
                  CompositionLocalProvider(LocalHeroInk provides heroFg) {
                    Column(Modifier.padding(20.dp).fillMaxWidth()) {
                        Text("TODAY", style = eyebrow(), color = heroFg.copy(alpha = 0.75f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$due", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(if (due == 1) "card to review" else "cards to review", style = MaterialTheme.typography.titleMedium)
                                Text("+ up to $newLeft new cards", style = MaterialTheme.typography.bodyMedium, color = heroFg.copy(alpha = 0.8f))
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { app.go(Screen.Review(null)) }, Modifier.fillMaxWidth().height(48.dp),
                            colors = if (dark) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(containerColor = cs.onPrimary, contentColor = cs.primary)) {
                            Text("Start today's review", style = MaterialTheme.typography.titleSmall)
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stat("🔥", "${store.streak()}", "day streak", Modifier.weight(1f))
                            Stat("🧠", "${store.learnedCount()}", "cards learned", Modifier.weight(1f))
                            Stat("📅", daysLeft?.toString() ?: "–", if (daysLeft != null) "days left" else "exam date", Modifier.weight(1f)) { app.go(Screen.Plan) }
                        }
                    }
                  }
                }
            }
            item {
                Card(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        PlanChecklist(due, newLeft)
                        if (store.examDay < 0) TextButton(onClick = { app.go(Screen.Plan) }, contentPadding = PaddingValues(0.dp)) {
                            Text("Set your exam date for a day-by-day plan →")
                        }
                    }
                }
            }
            if (app.speech.missingVoice.value) item {
                Note("No French voice found on this phone. Open Voices & audio to download the natural voices or install the French (Canada) phone voice.")
            }
            if (!VoicePack.installed.value) item {
                Card(onClick = { app.go(Screen.Voices) }, colors = CardDefaults.cardColors(containerColor = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🔊", fontSize = 26.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Get natural voices", style = MaterialTheme.typography.titleSmall)
                            Text("Real-sounding audio for every dialogue and card · ${VoicePack.SIZE_MB} MB", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("→", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            tileSection("Learn", learn)
            tileSection("Practise", practise)
            tileSection("Speak better", speak)
            tileSection("Test & track", test)
            item {
                TextButton(onClick = { app.go(Screen.Voices) }, Modifier.fillMaxWidth()) { Text("🔊 Voices & audio settings") }
            }
        }
    }
}

/** A grid of tiles, two per row, under a section heading. */
fun androidx.compose.foundation.lazy.LazyListScope.tileSection(title: String, tiles: List<Tile>) {
    item { SectionTitle(title) }
    tiles.chunked(2).forEach { row ->
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { HomeTile(it, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stat(emoji: String, value: String, label: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val c = LocalHeroInk.current
    Column(modifier.clip(MaterialTheme.shapes.small).background(c.copy(alpha = 0.12f))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text("$emoji $value", style = MaterialTheme.typography.titleMedium, color = c)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.copy(alpha = 0.8f), maxLines = 1)
    }
}

@Composable
fun HomeTile(t: Tile, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val cs = MaterialTheme.colorScheme
    Card(onClick = { app.go(t.target) }, modifier = modifier.height(118.dp)) {
        Column(Modifier.padding(14.dp).fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(MaterialTheme.shapes.small).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                    Text(t.emoji, fontSize = 19.sp)
                }
                Spacer(Modifier.weight(1f))
                t.badge?.let { Pill(it, cs.tertiary) }
            }
            Spacer(Modifier.weight(1f))
            Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Old-style full-width shortcut, kept for screens that link to another screen. */
@Composable
fun HomeTile(title: String, sub: String, target: Screen) {
    val app = LocalApp.current
    Card(onClick = { app.go(target) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SectionTitle(t: String) =
    Text(t.uppercase(), style = eyebrow(), color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))

@Composable
fun Note(t: String) = Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth()) {
    Row(Modifier.padding(14.dp)) {
        Text("💡", Modifier.padding(end = 10.dp))
        Text(t, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** Filter chips by CEFR level, shared by the list screens. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LevelFilter(levels: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All") })
        levels.forEach { l -> FilterChip(selected = selected == l, onClick = { onSelect(l) }, label = { Text(l) }) }
    }
}

@Composable
fun <T> FilteredList(items: List<T>, level: (T) -> String, row: @Composable (T) -> Unit, pad: PaddingValues, header: @Composable () -> Unit = {}) {
    var sel by rememberSaveable { mutableStateOf<String?>(null) }
    val levels = items.map(level).distinct().sortedBy { Content.levelRank(it) }
    LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { header() }
        if (levels.size > 1) item { LevelFilter(levels, sel) { sel = it } }
        items(items.filter { sel == null || level(it) == sel }) { row(it) }
    }
}

@Composable
fun ListRow(title: String, sub: String, badge: String? = null, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (badge != null) { Spacer(Modifier.width(10.dp)); Pill(badge, if (badge.startsWith("Best")) Good else levelColor(badge)) }
        }
    }
}
