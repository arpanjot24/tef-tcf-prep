package com.frenchprep.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.Normalizer
import kotlin.math.roundToInt

private fun noAccents(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
private fun tidy(s: String) = s.lowercase().replace('’', '\'').replace(Regex("""\s+"""), " ").trim()

// ======================= Verb conjugation trainer =======================

val PERSONS = listOf("je", "tu", "il / elle", "nous", "vous", "ils / elles")
val TENSES = listOf("présent", "passé composé", "imparfait", "plus-que-parfait", "futur simple", "conditionnel présent", "subjonctif présent")

/** "je" + "ai" → "j'ai"; subjunctive gets "que". */
fun withSubject(person: Int, form: String, tense: String): String {
    val subj = PERSONS[person].substringBefore(" /")
    val elide = person == 0 && form.first().lowercaseChar() in "aeiouhéèêâîôû"
    val s = if (elide) "j'$form" else "$subj $form"
    return if (tense == "subjonctif présent") (if (person == 2 || person == 5) "qu'$s" else "que $s") else s
}

/** All accepted spellings of a form: "allé(e)s" → "allés", "allées". */
fun formVariants(form: String): List<String> {
    val a = form.replace("(e)s", "\u0001").replace("(e)", "\u0002")
    return listOf("s" to "", "es" to "e").map { (pl, sg) -> a.replace("\u0001", pl).replace("\u0002", sg) }
        .plus(listOf(a.replace("\u0001", "s").replace("\u0002", ""), a.replace("\u0001", "es").replace("\u0002", "e"))).distinct()
}

/** 2 = right, 1 = right except accents, 0 = wrong. The subject pronoun (and "que") may be typed or left out. */
fun conjCheck(form: String, person: Int, tense: String, typed: String): Int {
    val t = tidy(typed)
    if (t.isEmpty()) return 0
    val ok = formVariants(form).flatMap { f -> listOf(tidy(f), tidy(withSubject(person, f, tense)), tidy(withSubject(person, f, "présent"))) }
    if (t in ok) return 2
    if (noAccents(t) in ok.map { noAccents(it) }) return 1
    return 0
}

data class VerbQ(val verb: Verb, val tense: String, val person: Int) {
    val key get() = "${verb.inf}|$tense|$person"
    val form get() = verb.tenses.getValue(tense)[person]
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VerbsScreen() {
    val app = LocalApp.current
    val store = app.store
    val verbs = app.content.verbs
    val tenses = remember { mutableStateListOf("présent", "passé composé") }
    var topOnly by remember { mutableStateOf(true) }
    var session by remember { mutableStateOf<List<VerbQ>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    val results = remember { mutableStateMapOf<Int, Int>() }

    fun start() {
        val pool = verbs.filter { !topOnly || it.top }
        val missed = store.verbMisses().mapNotNull { k ->
            val (inf, t, p) = k.split("|").let { if (it.size == 3) it else return@mapNotNull null }
            verbs.firstOrNull { it.inf == inf }?.takeIf { t in tenses }?.let { VerbQ(it, t, p.toInt()) }
        }.shuffled().take(4)
        val fresh = generateSequence { VerbQ(pool.random(), tenses.random(), (0..5).random()) }
            .distinctBy { it.key }.filter { q -> missed.none { it.key == q.key } }.take(10 - missed.size)
        session = (missed + fresh).shuffled(); index = 0; results.clear()
    }

    Page("Verb conjugation") { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (session.isEmpty()) {
                Text("See a verb, a tense and a person, and type the form. Verbs you get wrong come back in later rounds until you get them right.")
                Text("Tenses:", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TENSES.forEach { t ->
                        FilterChip(selected = t in tenses, onClick = { if (t in tenses) { if (tenses.size > 1) tenses.remove(t) } else tenses.add(t) },
                            label = { Text(t) })
                    }
                }
                Text("Verbs:", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = topOnly, onClick = { topOnly = true }, label = { Text("${verbs.count { it.top }} most common") })
                    FilterChip(selected = !topOnly, onClick = { topOnly = false }, label = { Text("All ${verbs.size}") })
                }
                val miss = store.verbMisses().size
                if (miss > 0) Note("$miss form(s) you got wrong are waiting. Up to 4 come back in each round.")
                Button(onClick = { start() }, Modifier.fillMaxWidth()) { Text("Start 10 questions") }
                Text("Tip: for être verbs like aller, type allé or allée, both count. Typing the subject is optional.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (index >= session.size) {
                val right = results.values.count { it == 2 }
                Text("$right / ${session.size} correct", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                session.forEachIndexed { i, q ->
                    if (results[i] != 2) Text("✗ ${q.verb.inf} · ${q.tense}: ${withSubject(q.person, q.form, q.tense)}", color = Bad)
                }
                Button(onClick = { start() }, Modifier.fillMaxWidth()) { Text("Another round") }
                OutlinedButton(onClick = { session = emptyList() }, Modifier.fillMaxWidth()) { Text("Change tenses") }
            } else {
                val q = session[index]
                LinearProgressIndicator(progress = { index / session.size.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text("Question ${index + 1} of ${session.size} · swipe to skip", style = MaterialTheme.typography.labelLarge)
                key(index) {
                    var typed by remember { mutableStateOf("") }
                    var res by remember { mutableIntStateOf(-1) }
                    fun check() {
                        if (res >= 0 || typed.isBlank()) return
                        res = conjCheck(q.form, q.person, q.tense, typed)
                        results[index] = res
                        store.setVerbMiss(q.key, res != 2)
                        app.speech.say(withSubject(q.person, q.form, q.tense))
                    }
                    Column(Modifier.swipe(onLeft = { index++ }, onRight = { if (index > 0) index-- }), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(q.verb.inf, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Text(q.verb.en, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(8.dp))
                                Text(q.tense.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Text((if (q.tense == "subjonctif présent") "que " else "") + PERSONS[q.person] + " …", style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        OutlinedTextField(typed, { if (res < 0) typed = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Type the verb form") },
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { check() }))
                        if (res < 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { index++ }, Modifier.weight(1f)) { Text("Skip ▶") }
                            Button(onClick = { check() }, Modifier.weight(2f), enabled = typed.isNotBlank()) { Text("Check") }
                        } else {
                            Text(when (res) { 2 -> "✔ Correct!"; 1 -> "Almost: check the accents."; else -> "✗ Not quite." },
                                color = if (res == 2) Good else if (res == 1) Warn else Bad, fontWeight = FontWeight.Bold)
                            Text(withSubject(q.person, q.form, q.tense), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            Card {
                                Column(Modifier.padding(12.dp)) {
                                    Text("${q.verb.inf}, ${q.tense}", fontWeight = FontWeight.SemiBold)
                                    q.verb.tenses.getValue(q.tense).forEachIndexed { p, f ->
                                        Text(withSubject(p, f, q.tense), fontWeight = if (p == q.person) FontWeight.Bold else FontWeight.Normal)
                                    }
                                }
                            }
                            Button(onClick = { index++ }, Modifier.fillMaxWidth()) { Text(if (index == session.lastIndex) "See results" else "Next ▶") }
                        }
                    }
                }
            }
        }
    }
}

// ======================= Lesson recall (fill in the blank, on a schedule) =======================

private val STOP = setOf("les", "des", "une", "est", "que", "qui", "pas", "pour", "dans", "avec", "sur", "mon", "ton", "son",
    "mes", "tes", "ses", "vous", "nous", "elle", "ils", "elles", "leur", "aux", "par", "mais", "plus", "très", "cette", "ces", "cet", "the")

data class Blank(val before: String, val answer: String, val after: String, val en: String, val choices: List<String>)

/** Words worth blanking: real words, not tiny function words. */
fun blankable(fr: String): List<String> =
    Regex("""[\p{L}]+(?:-[\p{L}]+)*""").findAll(fr).map { it.value }
        .filter { it.length >= 3 && it.lowercase() !in STOP && !it.first().isUpperCase() }.toList()

/** Up to n fill-in-the-blank questions from a lesson's examples, with 3 wrong choices each. */
fun lessonBlanks(lesson: Lesson, all: List<Lesson>, n: Int = 5, rnd: kotlin.random.Random = kotlin.random.Random.Default): List<Blank> {
    val ex = lesson.body.filter { it.startsWith("=") }.map { Content.splitExample(it) }.filter { blankable(it.first).isNotEmpty() }
    val pool = ex.flatMap { blankable(it.first) }.distinctBy { tidy(it) }
    val wider = all.flatMap { l -> l.body.filter { it.startsWith("=") }.flatMap { blankable(Content.splitExample(it).first) } }.distinctBy { tidy(it) }
    return ex.shuffled(rnd).take(n).map { (fr, en) ->
        val word = blankable(fr).random(rnd)
        val at = Regex("""(?<![\p{L}-])${Regex.escape(word)}(?![\p{L}-])""").find(fr)!!.range
        val near = (pool.filter { tidy(it) != tidy(word) }.shuffled(rnd) + wider.filter { tidy(it) != tidy(word) }.shuffled(rnd))
            .distinctBy { tidy(it) }.map { it to kotlin.math.abs(it.length - word.length) + rnd.nextInt(3) }.sortedBy { it.second }.map { it.first }.take(3)
        Blank(fr.substring(0, at.first), word, fr.substring(at.last + 1), en, (near + word).shuffled(rnd))
    }
}

@Composable
fun RecallHubScreen() {
    val app = LocalApp.current
    val store = app.store
    store.version.intValue
    val lessons = app.content.lessons.filter { it.level != "EXAM" && lessonBlanks(it, emptyList(), 1).isNotEmpty() }
    val due = lessons.filter { store.recallIsDue(it.id) }
    val later = lessons.filter { store.recallState(it.id) != null && !store.recallIsDue(it.id) }
    Page("Lesson recall") { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Lessons you have read come back for a quick 5-question check: after 1 day, then 3, 7, 21 and 60 days if you remember them (80%+). That is how grammar moves into long-term memory.")
            }
            item { SectionTitle("Due now (${due.size})") }
            if (due.isEmpty()) item { Text("Nothing due. Read a lesson and it will come back here tomorrow.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(due) { l -> ListRow(l.title, "Quick check · 5 questions", l.level) { app.go(Screen.Recall(l)) } }
            if (later.isNotEmpty()) {
                item { SectionTitle("Coming back later") }
                items(later) { l ->
                    val (stage, day) = store.recallState(l.id)!!
                    ListRow(l.title, "In ${day - store.today()} day(s) · level ${stage}/5", l.level) { app.go(Screen.Recall(l)) }
                }
            }
        }
    }
}

@Composable
fun RecallScreen(lesson: Lesson) {
    val app = LocalApp.current
    val qs = remember(lesson.id) { lessonBlanks(lesson, app.content.lessons) }
    var index by remember { mutableIntStateOf(0) }
    val picked = remember { mutableStateMapOf<Int, Int>() }
    var saved by remember { mutableStateOf(false) }
    Page("Recall: ${lesson.title}") { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (qs.isEmpty()) { Text("This lesson has no examples to practise."); return@Column }
            if (index >= qs.size) {
                val right = qs.indices.count { picked[it] != null && qs[it].choices[picked[it]!!] == qs[it].answer }
                val pct = right * 100 / qs.size
                if (!saved) { saved = true; app.store.recallDone(lesson.id, pct) }
                val (_, day) = app.store.recallState(lesson.id)!!
                Text("$right / ${qs.size}", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text(if (pct >= 80) "You remember it. Next check in ${day - app.store.today()} day(s)."
                    else "Not solid yet. It comes back tomorrow. Re-read the lesson now to fix it.")
                if (pct < 80) Button(onClick = { app.back(); app.go(Screen.LessonView(lesson)) }, Modifier.fillMaxWidth()) { Text("Re-read the lesson") }
                OutlinedButton(onClick = { app.back() }, Modifier.fillMaxWidth()) { Text("Done") }
                return@Column
            }
            val q = qs[index]
            val p = picked[index]
            LinearProgressIndicator(progress = { index / qs.size.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text("Question ${index + 1} of ${qs.size} · fill in the missing word", style = MaterialTheme.typography.labelLarge)
            Column(Modifier.swipe(onLeft = { index++ }, onRight = { if (index > 0) index-- }), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text(q.before + (if (p == null) "_____" else q.answer) + q.after, style = MaterialTheme.typography.titleLarge)
                        if (q.en.isNotBlank()) Text(q.en, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                q.choices.forEachIndexed { i, c ->
                    val border = when {
                        p == null -> null
                        c == q.answer -> BorderStroke(2.dp, Good)
                        i == p -> BorderStroke(2.dp, Bad)
                        else -> null
                    }
                    OutlinedButton(onClick = { if (p == null) { picked[index] = i; app.speech.say(q.before + q.answer + q.after) } },
                        border = border ?: ButtonDefaults.outlinedButtonBorder(true), modifier = Modifier.fillMaxWidth()) { Text(c) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { index-- }, enabled = index > 0, modifier = Modifier.weight(1f)) { Text("◀ Previous") }
                    Button(onClick = { index++ }, Modifier.weight(1f)) {
                        Text(if (index == qs.lastIndex) "See results" else if (p != null) "Next ▶" else "Skip ▶")
                    }
                }
            }
        }
    }
}

// ======================= Numbers, times and prices by ear =======================

private val UNITS = listOf("zéro", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix", "onze", "douze",
    "treize", "quatorze", "quinze", "seize", "dix-sept", "dix-huit", "dix-neuf")
private val TENS = listOf("", "", "vingt", "trente", "quarante", "cinquante", "soixante")

private fun below100(n: Int): String = when {
    n < 20 -> UNITS[n]
    n < 70 -> TENS[n / 10] + when (n % 10) { 0 -> ""; 1 -> " et un"; else -> "-" + UNITS[n % 10] }
    n < 80 -> if (n == 71) "soixante et onze" else "soixante-" + UNITS[n - 60]
    n == 80 -> "quatre-vingts"
    else -> "quatre-vingt-" + UNITS[n - 80]
}

private fun below1000(n: Int): String {
    val h = n / 100; val r = n % 100
    if (h == 0) return below100(r)
    val hs = if (h == 1) "cent" else UNITS[h] + " cent"
    return if (r == 0) (if (h > 1) hs + "s" else hs) else hs + " " + below100(r)
}

/** A number in French words (traditional spelling): 80 → quatre-vingts, 71 → soixante et onze, 2000 → deux mille. */
fun frenchNumber(n: Long): String {
    require(n >= 0)
    if (n < 1000) return below1000(n.toInt())
    if (n < 1_000_000) {
        val th = (n / 1000).toInt(); val r = (n % 1000).toInt()
        val ts = if (th == 1) "mille" else below1000(th).removeSuffix("s").let { if (it.endsWith("vingt") || it.endsWith("cent")) it else below1000(th) } + " mille"
        return if (r == 0) ts else ts + " " + below1000(r)
    }
    val m = n / 1_000_000; val r = n % 1_000_000
    val ms = if (m == 1L) "un million" else frenchNumber(m) + " millions"
    return if (r == 0L) ms else ms + " " + frenchNumber(r)
}

/** Feminine for hours and minutes: "vingt et une heures". */
private fun fem(n: Int) = frenchNumber(n.toLong()).let { if (it == "un" || it.endsWith(" et un")) it.dropLast(2) + "une" else it }

data class Heard(val kind: String, val spoken: String, val shown: String, val accept: (String) -> Boolean)

private fun digits(s: String) = s.filter { it.isDigit() }

fun makeHeard(kind: String, rnd: kotlin.random.Random = kotlin.random.Random.Default): Heard = when (kind) {
    "Prices" -> {
        val d = listOf(rnd.nextInt(1, 100), rnd.nextInt(100, 2000)).random(rnd); val c = listOf(0, 25, 49, 50, 75, 95, 99, rnd.nextInt(1, 100)).random(rnd)
        val spoken = (if (d == 1) "un dollar" else frenchNumber(d.toLong()) + " dollars") + if (c > 0) " " + frenchNumber(c.toLong()) else ""
        val shown = "%d,%02d \$".format(d, c)
        Heard(kind, spoken, shown) { t ->
            val v = t.replace("$", "").replace(" ", "").replace(',', '.').toDoubleOrNull()
            v != null && (v * 100).roundToInt() == d * 100 + c
        }
    }
    "Times" -> {
        val h = rnd.nextInt(0, 24); val m = listOf(0, 5, 10, 15, 20, 30, 40, 45, 50, rnd.nextInt(1, 60)).random(rnd)
        val hs = if (h == 0) "minuit" else fem(h) + if (h == 1) " heure" else " heures"
        val spoken = hs + if (m > 0) " " + fem(m) else ""
        Heard(kind, spoken, "%d h %02d".format(h, m)) { t ->
            val g = digits(t); val v = g.toIntOrNull()
            v != null && (v == h * 100 + m || (m == 0 && g.length <= 2 && v == h) || (h == 0 && v == 2400 + m))
        }
    }
    "Phone" -> {
        val area = listOf(514, 438, 450, 418, 581, 819, 613, 416, 604).random(rnd); val pre = rnd.nextInt(200, 1000)
        val a = rnd.nextInt(0, 100); val b = rnd.nextInt(0, 100)
        fun pair(x: Int) = if (x < 10) "zéro " + UNITS[x] else frenchNumber(x.toLong())
        val spoken = "${frenchNumber(area.toLong())}, ${frenchNumber(pre.toLong())}, ${pair(a)}, ${pair(b)}"
        val shown = "%d %d-%02d%02d".format(area, pre, a, b)
        Heard(kind, spoken, shown) { t -> digits(t) == digits(shown) }
    }
    "Years" -> {
        val y = rnd.nextInt(1950, 2036)
        Heard(kind, frenchNumber(y.toLong()), y.toString()) { t -> digits(t) == y.toString() }
    }
    "Big numbers" -> {
        val n = listOf(rnd.nextInt(100, 1000), rnd.nextInt(1000, 10000), rnd.nextInt(10, 1000) * 1000, rnd.nextInt(1, 100) * 100_000).random(rnd).toLong()
        Heard(kind, frenchNumber(n), "%,d".format(n).replace(',', ' ')) { t -> digits(t) == n.toString() }
    }
    else -> {
        val n = if (rnd.nextBoolean()) rnd.nextInt(60, 100) else rnd.nextInt(0, 100)
        Heard("Numbers", frenchNumber(n.toLong()), n.toString()) { t -> digits(t) == n.toString() }
    }
}

private val HEARD_KINDS = listOf("Numbers", "Big numbers", "Prices", "Times", "Phone", "Years")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NumbersScreen() {
    val app = LocalApp.current
    val kinds = remember { mutableStateListOf(*HEARD_KINDS.toTypedArray()) }
    var session by remember { mutableStateOf<List<Heard>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    val results = remember { mutableStateMapOf<Int, Boolean>() }
    fun start() { session = List(10) { makeHeard(kinds.random()) }; index = 0; results.clear() }
    Page("Numbers by ear") { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (session.isEmpty()) {
                Text("Listen and type what you hear in digits: numbers, prices, times, phone numbers and years. TEF and TCF listening is full of them, and 70 to 99 are the hardest.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HEARD_KINDS.forEach { k ->
                        FilterChip(selected = k in kinds, onClick = { if (k in kinds) { if (kinds.size > 1) kinds.remove(k) } else kinds.add(k) }, label = { Text(k) })
                    }
                }
                Button(onClick = { start() }, Modifier.fillMaxWidth()) { Text("Start 10") }
                Text("Type prices as 12,99 or 12.99 and times as 19:45 or 19h45.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (index >= session.size) {
                val right = results.values.count { it }
                Text("$right / ${session.size} correct", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                session.forEachIndexed { i, h -> if (results[i] != true) Text("✗ ${h.shown}: ${h.spoken}", color = Bad) }
                Button(onClick = { start() }, Modifier.fillMaxWidth()) { Text("Another 10") }
                OutlinedButton(onClick = { session = emptyList() }, Modifier.fillMaxWidth()) { Text("Change types") }
            } else {
                val h = session[index]
                LinearProgressIndicator(progress = { index / session.size.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text("${index + 1} of ${session.size} · ${h.kind} · swipe to skip", style = MaterialTheme.typography.labelLarge)
                key(index) {
                    var typed by remember { mutableStateOf("") }
                    var res by remember { mutableStateOf<Boolean?>(null) }
                    LaunchedEffect(Unit) { app.speech.say(h.spoken) }
                    fun check() { if (res == null && typed.isNotBlank()) { res = h.accept(typed); results[index] = res!! } }
                    Column(Modifier.swipe(onLeft = { index++ }, onRight = { if (index > 0) index-- }), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { app.speech.say(h.spoken) }, Modifier.weight(1f)) { Text("▶ Play again") }
                            OutlinedButton(onClick = { app.speech.say(h.spoken, 0.6f) }, Modifier.weight(1f)) { Text("🐢 Slow") }
                        }
                        OutlinedTextField(typed, { if (res == null) typed = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("What did you hear? (digits)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { check() }))
                        if (res == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { index++ }, Modifier.weight(1f)) { Text("Skip ▶") }
                            Button(onClick = { check() }, Modifier.weight(2f), enabled = typed.isNotBlank()) { Text("Check") }
                        } else {
                            Text(if (res == true) "✔ Correct!" else "✗ Not quite.", color = if (res == true) Good else Bad, fontWeight = FontWeight.Bold)
                            Text(h.shown, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                            Text("« ${h.spoken} »")
                            Button(onClick = { index++ }, Modifier.fillMaxWidth()) { Text(if (index == session.lastIndex) "See results" else "Next ▶") }
                        }
                    }
                }
            }
        }
    }
}

// ======================= Mock progress chart =======================

fun nclcValue(s: String): Float = when { s.startsWith("10") -> 10f; s.startsWith("below") -> 3f; else -> s.toFloatOrNull() ?: 3f }

/** Reading and listening NCLC across mocks, with the NCLC 7 target. Tap a point to see that mock. */
@Composable
fun MockChart(history: List<JSONObject>) {
    if (history.isEmpty()) return
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val read = if (dark) Color(0xFF338CED) else Color(0xFF257DE0)
    val listen = if (dark) Color(0xFFE76624) else Color(0xFFF47230)
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val measurer = rememberTextMeasurer()
    val pts = history.takeLast(12)
    var sel by remember(pts.size) { mutableIntStateOf(pts.lastIndex) }
    Card(colors = CardDefaults.cardColors(containerColor = surface)) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Mock results (NCLC)", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("Reading" to read, "Listening" to listen).forEach { (n, c) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(c, CircleShape)); Spacer(Modifier.width(6.dp))
                        Text(n, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Text("- - NCLC 7 target", style = MaterialTheme.typography.labelMedium, color = ink)
            }
            val labelStyle = TextStyle(color = ink, fontSize = 11.sp)
            Canvas(Modifier.fillMaxWidth().height(180.dp).pointerInput(pts.size) {
                detectTapGestures { o ->
                    val left = 28.dp.toPx(); val w = size.width - left - 12.dp.toPx()
                    sel = if (pts.size == 1) 0 else ((o.x - left) / w * (pts.size - 1)).roundToInt().coerceIn(0, pts.lastIndex)
                }
            }) {
                val left = 28.dp.toPx(); val top = 8.dp.toPx(); val bottom = size.height - 8.dp.toPx(); val right = size.width - 12.dp.toPx()
                fun y(v: Float) = bottom - (v - 3f) / 7f * (bottom - top)
                fun x(i: Int) = if (pts.size == 1) (left + right) / 2 else left + i * (right - left) / (pts.size - 1)
                listOf(4, 6, 8, 10).forEach { v ->
                    drawLine(grid, Offset(left, y(v.toFloat())), Offset(right, y(v.toFloat())), 1f)
                    drawText(measurer, v.toString(), Offset(0f, y(v.toFloat()) - 7.dp.toPx()), labelStyle)
                }
                drawLine(ink, Offset(left, y(7f)), Offset(right, y(7f)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
                drawLine(ink.copy(alpha = 0.4f), Offset(x(sel), top), Offset(x(sel), bottom), 1.dp.toPx())
                listOf("ceN" to read, "coN" to listen).forEach { (k, c) ->
                    val vs = pts.map { nclcValue(it.optString(k)) }
                    for (i in 1 until vs.size) drawLine(c, Offset(x(i - 1), y(vs[i - 1])), Offset(x(i), y(vs[i])), 2.dp.toPx())
                    vs.forEachIndexed { i, v ->
                        drawCircle(surface, 6.dp.toPx(), Offset(x(i), y(v)))
                        drawCircle(c, 4.dp.toPx(), Offset(x(i), y(v)))
                    }
                }
            }
            val h = pts[sel]
            Text("${h.optString("date")} · ${h.optString("title")}", style = MaterialTheme.typography.labelLarge)
            Text("Reading NCLC ${h.optString("ceN")} (${h.optInt("ce")}/300) · Listening NCLC ${h.optString("coN")} (${h.optInt("co")}/360)",
                style = MaterialTheme.typography.bodySmall)
            Text("Tap the chart to see each mock. Below 4 is drawn at 3.", style = MaterialTheme.typography.labelSmall, color = ink)
        }
    }
}
