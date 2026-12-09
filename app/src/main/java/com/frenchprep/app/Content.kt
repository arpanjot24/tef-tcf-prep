package com.frenchprep.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Lesson(
    val id: String, val level: String, val title: String, val src: String,
    val quiz: String?, val body: List<String>,
)

data class Verb(val inf: String, val en: String, val top: Boolean, val tenses: Map<String, List<String>>)

data class Card(val id: String, val deck: String, val level: String, val fr: String, val en: String)

data class Question(
    val prompt: String,
    val options: List<String>? = null, // multiple choice
    val answer: Int = -1,
    val typed: List<String>? = null,   // accepted typed answers
    val self: String? = null,          // self-check model answer
    val explain: String? = null,
    val level: String? = null,
)

data class QuizSet(val id: String, val title: String, val level: String, val src: String?, val questions: List<Question>)

/** A reading passage, a listening script, or both empty for a plain quiz. */
data class Passage(
    val id: String, val title: String, val level: String, val src: String?,
    val text: String?, val script: List<String>?, val questions: List<Question>,
)

data class Task(
    val id: String, val exam: String, val task: String, val title: String,
    val minutes: Int, val minWords: Int, val maxWords: Int,
    val prompt: String, val tips: List<String>, val model: String,
)

data class MockExam(
    val id: String, val title: String, val note: String,
    val readMinutes: Int, val reading: List<Passage>,
    val listenMinutes: Int, val listening: List<Passage>,
)

class Content(
    val lessons: List<Lesson>,
    val cards: List<Card>,
    val quizzes: List<QuizSet>,
    val reading: List<Passage>,
    val listening: List<Passage>,
    val writing: List<Task>,
    val speaking: List<Task>,
    val mocks: List<MockExam>,
    val verbs: List<Verb> = emptyList(),
) {
    val decks: List<String> = cards.map { it.deck }.distinct()
    fun quiz(id: String?) = quizzes.firstOrNull { it.id == id }
    fun lessonForQuiz(id: String) = lessons.firstOrNull { it.quiz == id }

    /** A question found from its answer key ("setId#index", or "mockId/R|L/doc#index" for mocks). */
    data class Found(val key: String, val q: Question, val set: String, val setTitle: String, val passage: Passage?, val level: String)

    fun find(key: String): Found? {
        val set = key.substringBeforeLast('#')
        val j = key.substringAfterLast('#').toIntOrNull() ?: return null
        if ('/' in set) {
            val parts = set.split('/')
            if (parts.size != 3) return null
            val m = mocks.firstOrNull { it.id == parts[0] } ?: return null
            val p = (if (parts[1] == "R") m.reading else m.listening).getOrNull(parts[2].toIntOrNull() ?: return null) ?: return null
            val q = p.questions.getOrNull(j) ?: return null
            val part = if (parts[1] == "R") "Reading" else "Listening"
            return Found(key, q, set, "${m.title} · $part document ${parts[2].toInt() + 1}", p, q.level ?: "")
        }
        quiz(set)?.let { qs -> return qs.questions.getOrNull(j)?.let { Found(key, it, set, qs.title, null, qs.level) } }
        (reading + listening).firstOrNull { it.id == set }?.let { p ->
            return p.questions.getOrNull(j)?.let { Found(key, it, set, p.title, p, p.level) }
        }
        return null
    }

    /** Statistics topic: the quiz/passage, or for mocks the section and level ("mock:R:B2"). */
    fun topicOf(key: String, q: Question): String {
        val set = key.substringBeforeLast('#')
        return if ('/' in set) "mock:${set.split('/')[1]}:${q.level ?: "?"}" else set
    }

    fun topicTitle(topic: String): String = if (topic.startsWith("mock:")) {
        val (_, sec, lvl) = topic.split(':')
        "Mock ${if (sec == "R") "reading" else "listening"} · $lvl questions"
    } else quiz(topic)?.title ?: (reading + listening).firstOrNull { it.id == topic }?.title ?: topic

    /** Sentences for dictation: lesson examples and practice listening lines, with their level. */
    val dictation: List<Pair<String, String>> by lazy {
        val bad = Regex("""[/→()\[\]|…·]|___""")
        fun ok(t: String) = t.length in 12..110 && ' ' in t && !bad.containsMatchIn(t)
        val fromLessons = lessons.filter { it.level != "EXAM" }.flatMap { l ->
            l.body.filter { it.startsWith("=") }.map { l.level to splitExample(it).first }
        }
        val fromListening = listening.flatMap { p -> p.script.orEmpty().map { p.level to it.replace(Regex("""^[A-Z]:\s*"""), "").trim() } }
        (fromLessons + fromListening).filter { ok(it.second) }.distinctBy { it.second }
    }

    companion object {
        private val levelOrder = listOf("A1", "A2", "B1", "B2", "C1", "C2", "EXAM")
        fun levelRank(l: String) = levelOrder.indexOf(l).let { if (it < 0) 99 else it }

        fun load(ctx: Context): Content =
            load(ctx.assets.list("")!!.toList()) { f -> ctx.assets.open(f).bufferedReader().use { it.readText() } }

        fun load(allFiles: List<String>, read: (String) -> String): Content {
            val files = allFiles.filter { it.endsWith(".json") }.sorted()
            fun arr(prefix: String): List<JSONObject> = files.filter { it.startsWith(prefix) }.flatMap { f ->
                val a = JSONArray(read(f))
                (0 until a.length()).map { a.getJSONObject(it) }
            }

            val lessons = arr("lessons").map { o ->
                Lesson(o.getString("id"), o.getString("level"), o.getString("title"), o.optString("src"),
                    o.optString("quiz").ifEmpty { null }, o.getJSONArray("body").strings())
            }.sortedBy { levelRank(it.level) }

            val cards = mutableListOf<Card>()
            arr("cards").forEach { d ->
                val deck = d.getString("deck"); val lvl = d.getString("level")
                val cs = d.getJSONArray("cards")
                for (i in 0 until cs.length()) {
                    val c = cs.getJSONArray(i)
                    cards += Card("$deck|${c.getString(0)}", deck, lvl, c.getString(0), c.getString(1))
                }
            }
            // Every example sentence in a lesson also becomes a flashcard, so lessons can be memorised.
            lessons.filter { it.level != "EXAM" }.forEach { l ->
                val deck = "Lesson: ${l.title}"
                l.body.filter { it.startsWith("=") }.forEach { line ->
                    val (fr, en) = splitExample(line)
                    if (en.isNotBlank() && fr.length < 140) cards += Card("$deck|$fr", deck, l.level, fr, en)
                }
            }

            val quizzes = arr("quizzes").map { o ->
                QuizSet(o.getString("id"), o.getString("title"), o.getString("level"),
                    o.optString("src").ifEmpty { null }, o.getJSONArray("q").questions())
            }

            fun passage(o: JSONObject, idx: Int = 0) = Passage(
                o.optString("id", "p$idx"), o.optString("title", ""), o.optString("level", ""),
                o.optString("src").ifEmpty { null },
                o.optString("text").ifEmpty { null },
                o.optJSONArray("script")?.strings(),
                o.getJSONArray("q").questions(),
            )

            fun task(o: JSONObject) = Task(
                o.getString("id"), o.getString("exam"), o.getString("task"), o.getString("title"),
                o.optInt("minutes", 10), o.optInt("min", 0), o.optInt("max", 0),
                o.getString("prompt"), o.getJSONArray("tips").strings(), o.getString("model"),
            )

            val mocks = arr("mock").map { o ->
                val r = o.getJSONObject("reading"); val l = o.getJSONObject("listening")
                fun items(x: JSONObject) = x.getJSONArray("items").let { a -> (0 until a.length()).map { passage(a.getJSONObject(it), it) } }
                MockExam(o.getString("id"), o.getString("title"), o.optString("note"),
                    r.getInt("minutes"), items(r), l.getInt("minutes"), items(l))
            }

            return Content(
                lessons, cards.distinctBy { it.id }, quizzes,
                arr("reading").map { passage(it) }.sortedBy { levelRank(it.level) },
                arr("listening").map { passage(it) }.sortedBy { levelRank(it.level) },
                arr("writing").map { task(it) }, arr("speaking").map { task(it) }, mocks,
                arr("verbs").map { o ->
                    val t = o.getJSONObject("t")
                    Verb(o.getString("inf"), o.getString("en"), o.optBoolean("top"), t.keys().asSequence().associateWith { t.getJSONArray(it).strings() })
                },
            )
        }

        fun splitExample(line: String): Pair<String, String> {
            val s = line.removePrefix("=")
            val i = s.indexOf('|')
            return if (i < 0) s to "" else s.substring(0, i).trim() to s.substring(i + 1).trim()
        }

        private fun JSONArray.strings() = (0 until length()).map { getString(it) }

        private fun JSONArray.questions() = (0 until length()).map { i ->
            val q = getJSONObject(i)
            Question(
                prompt = q.getString("p"),
                options = q.optJSONArray("o")?.strings(),
                answer = q.optInt("a", -1),
                typed = q.optJSONArray("t")?.strings(),
                self = q.optString("s").ifEmpty { null },
                explain = q.optString("x").ifEmpty { null },
                level = q.optString("l").ifEmpty { null },
            )
        }
    }
}

/** Normalise a typed answer: case, apostrophes, spaces, final punctuation. */
fun normalize(s: String): String = s.lowercase()
    .replace('’', '\'').replace('‘', '\'').replace('`', '\'')
    .replace(Regex("\\s+"), " ")
    .replace(Regex("[\\s!?.,;:]+$"), "")
    .replace(Regex("\\s*'\\s*"), "'")
    .trim()

fun stripAccents(s: String): String =
    java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
