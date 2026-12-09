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
import androidx.compose.ui.graphics.Color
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
                        UpdatePopup()
                    }
                }
            }
        }
    }

    override fun onDestroy() { app.speech.shutdown(); super.onDestroy() }
}

private val Navy = Color(0xFF1E3A8A)
private val Red = Color(0xFFDC2626)

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val scheme = if (dark)
        darkColorScheme(primary = Color(0xFF93B4FF), onPrimary = Color(0xFF0B1E4F),
            primaryContainer = Color(0xFF1E3A8A), onPrimaryContainer = Color(0xFFDCE6FF),
            secondary = Color(0xFFFF8A8A), secondaryContainer = Color(0xFF7F1D1D), onSecondaryContainer = Color(0xFFFFE1E1),
            tertiary = Color(0xFF7DD3A8))
    else
        lightColorScheme(primary = Navy, secondary = Red, tertiary = Color(0xFF047857),
            primaryContainer = Color(0xFFDCE6FF), secondaryContainer = Color(0xFFFFE1E1))
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Standard page: top bar with back button + content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, actions: @Composable RowScope.() -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    val app = LocalApp.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    if (app.stack.size > 1) IconButton(onClick = { app.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = actions,
            )
        },
        content = content,
    )
}

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val store = app.store
    store.version.intValue // recompose on progress change
    val due = app.content.cards.count { store.isDue(it.id) }
    val newLeft = (store.newPerDay - store.newSeenToday()).coerceAtLeast(0)
    Page("Prép TEF / TCF Canada") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp).fillMaxWidth()) {
                        Text("Bonjour ! 👋", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("🔥 Streak: ${store.streak()} day(s) · 🧠 ${store.learnedCount()} cards learned")
                        Spacer(Modifier.height(12.dp))
                        Text("Today: $due card(s) to review + up to $newLeft new", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { app.go(Screen.Review(null)) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Start today's review")
                        }
                        Spacer(Modifier.height(8.dp))
                        PlanChecklist(due, newLeft)
                        if (store.examDay < 0) TextButton(onClick = { app.go(Screen.Plan) }) { Text("📅 Set your exam date for a day-by-day plan") }
                    }
                }
            }
            if (app.speech.missingVoice.value) item {
                Note("No French voice found on this phone. Go to Settings › System › Languages › Text-to-speech and install the French (Canada) voice for Google Speech Services, so listening exercises can play.")
            }
            item { SectionTitle("1 · Learn") }
            item { HomeTile("📘 Lessons", "Grammar & vocab from your books and notes, corrected", Screen.Lessons) }
            item { HomeTile("🗂️ Flashcards", "${app.content.cards.size} cards with spaced repetition", Screen.Decks) }
            item { HomeTile("🎯 Study plan & reminders", "Exam countdown, daily checklist, reminder notification", Screen.Plan) }
            item { SectionTitle("2 · Practise") }
            item { HomeTile("✏️ Quizzes & worksheets", "${app.content.quizzes.size} sets, including your worksheets with answer keys", Screen.Quizzes) }
            item { HomeTile("📖 Reading (compréhension écrite)", "Exam-style texts + stories from your book", Screen.Reading) }
            item { HomeTile("🎧 Listening (compréhension orale)", "Dialogues and announcements read aloud", Screen.Listening) }
            item { HomeTile("📝 Writing (expression écrite)", "TEF sections A/B, TCF tasks 1–3, with models", Screen.Writing) }
            item { HomeTile("🎤 Speaking (expression orale)", "Record yourself and compare with model answers", Screen.Speaking) }
            item { HomeTile("✍️ Dictation", "Hear a sentence, type it, see every mistake", Screen.Dictation) }
            item { SectionTitle("Remember it") }
            item {
                val due = app.content.lessons.count { app.store.recallIsDue(it.id) }
                HomeTile("🧠 Lesson recall" + if (due > 0) " ($due due)" else "", "Lessons you read come back as quick checks until they stick", Screen.RecallHub)
            }
            item { HomeTile("🔤 Verb conjugation", "94 verbs, 7 tenses; the ones you miss come back", Screen.Verbs) }
            item { HomeTile("🔢 Numbers by ear", "Prices, times, phone numbers, 70–99", Screen.Numbers) }
            item { SectionTitle("Speak better") }
            item { HomeTile("🔊 Voices & audio", if (VoicePack.installed.value) "Natural voices installed · speed, Canadian voice" else "Get natural-sounding voices · Canadian voice setup", Screen.Voices) }
            item { HomeTile("🗣️ Repeat after me", "Say a sentence; the phone shows which words it understood", Screen.Repeat) }
            item { HomeTile("🎙️ Shadowing", "Repeat dialogues and texts line by line to build fluency", Screen.Shadowing) }
            item { HomeTile("💬 Oral phrase bank", "150 ready-made phrases for the speaking exam", Screen.PhraseBank) }
            item { HomeTile("🔁 My mistakes (${store.mistakes().size})", "Weak topics and every question you got wrong, to retry", Screen.Mistakes) }
            item { SectionTitle("3 · Test yourself") }
            item { HomeTile("⏱️ Mock exams", "Timed, with estimated NCLC level", Screen.Mocks) }
            item { HomeTile("📊 Progress", "Scores, cards, mock history", Screen.Progress) }
        }
    }
}

@Composable
fun HomeTile(title: String, sub: String, target: Screen) {
    val app = LocalApp.current
    ElevatedCard(onClick = { app.go(target) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SectionTitle(t: String) =
    Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))

@Composable
fun Note(t: String) = Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth()) {
    Text(t, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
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
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (badge != null) AssistChip(onClick = onClick, label = { Text(badge) })
        }
    }
}
