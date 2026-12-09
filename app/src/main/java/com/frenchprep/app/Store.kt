package com.frenchprep.app

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

/** Spaced-repetition state of one card (SM-2 style). */
data class SrsState(val ease: Double, val interval: Int, val reps: Int, val due: Long)

/** All progress lives in SharedPreferences; small enough to keep as JSON strings. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("progress", Context.MODE_PRIVATE)

    /** Bumped on every change so Compose screens re-read. */
    val version = mutableIntStateOf(0)

    private val srs: MutableMap<String, SrsState> = JSONObject(p.getString("srs", "{}")!!).let { o ->
        o.keys().asSequence().associateWith { k ->
            val a = o.getJSONArray(k)
            SrsState(a.getDouble(0), a.getInt(1), a.getInt(2), a.getLong(3))
        }.toMutableMap()
    }

    fun today(): Long = LocalDate.now().toEpochDay()

    fun state(id: String) = srs[id]
    fun isDue(id: String) = srs[id]?.let { it.due <= today() } ?: false
    fun learnedCount() = srs.values.count { it.reps > 0 }
    fun matureCount() = srs.values.count { it.interval >= 21 }

    var newPerDay: Int
        get() = p.getInt("newPerDay", 20)
        set(v) { p.edit().putInt("newPerDay", v).apply(); version.intValue++ }

    fun newSeenToday(): Int =
        if (p.getLong("newDay", -1) == today()) p.getInt("newCount", 0) else 0

    /** grade: 0 = again, 1 = hard, 2 = good, 3 = easy */
    fun grade(id: String, grade: Int) {
        val old = srs[id]
        if (old == null) {
            p.edit().putLong("newDay", today()).putInt("newCount", newSeenToday() + 1).apply()
        }
        val s = old ?: SrsState(2.5, 0, 0, today())
        val q = intArrayOf(1, 3, 4, 5)[grade]
        val ease = max(1.3, s.ease + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)))
        val reps = if (grade == 0) 0 else s.reps + 1
        val interval = when {
            grade == 0 -> 0
            reps == 1 -> if (grade == 3) 3 else 1
            reps == 2 -> if (grade == 1) 3 else 6
            else -> max(1, (s.interval * ease * (if (grade == 1) 0.8 else if (grade == 3) 1.3 else 1.0)).roundToInt())
        }
        srs[id] = SrsState(ease, interval, reps, today() + interval)
        bumpToday("actCards"); saveSrs(); markActive()
    }

    private fun saveSrs() {
        val o = JSONObject()
        srs.forEach { (k, v) -> o.put(k, JSONArray(listOf(v.ease, v.interval, v.reps, v.due))) }
        p.edit().putString("srs", o.toString()).apply()
        version.intValue++
    }

    // ---- quiz scores ----
    fun best(id: String): Int = p.getInt("best_$id", -1)
    fun saveScore(id: String, percent: Int) {
        if (percent > best(id)) p.edit().putInt("best_$id", percent).apply()
        bumpToday("actQuiz"); markActive()
    }

    // ---- mock exam history ----
    fun mockHistory(): List<JSONObject> = JSONArray(p.getString("mocks", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    fun saveMock(entry: JSONObject) {
        val a = JSONArray(p.getString("mocks", "[]")); a.put(entry)
        p.edit().putString("mocks", a.toString()).apply(); markActive()
    }

    // ---- drafts (writing / speaking transcripts) ----
    fun draft(id: String) = p.getString("draft_$id", "")!!
    fun saveDraft(id: String, text: String) = p.edit().putString("draft_$id", text).apply()

    // ---- flashcards as multiple choice ----
    /** How flashcards are shown: 0 = flip card, 1 = multiple choice, 2 = say it aloud. */
    var cardMode: Int
        get() = p.getInt("cardMode", if (p.getBoolean("cardMcq", false)) 1 else 0)
        set(v) { p.edit().putInt("cardMode", v).apply(); version.intValue++ }

    // ---- verb trainer: forms answered wrong, as "inf|tense|person" ----
    fun verbMisses(): Set<String> = p.getString("verbMiss", "")!!.split(';').filter { it.isNotBlank() }.toSet()
    fun setVerbMiss(key: String, missed: Boolean) {
        val s = verbMisses().toMutableSet(); if (missed) s += key else s -= key
        p.edit().putString("verbMiss", s.joinToString(";")).apply(); bumpToday("actVerbs")
    }

    // ---- lesson recall schedule: stage 0..5 and the day it is due ----
    fun recallState(id: String): Pair<Int, Long>? = p.getString("recall_$id", null)?.split(',')?.let { it[0].toInt() to it[1].toLong() }
    fun recallIsDue(id: String) = recallState(id)?.let { it.second <= today() } ?: false
    fun markLessonRead(id: String) {
        if (recallState(id) == null) { p.edit().putString("recall_$id", "0,${today() + 1}").apply(); version.intValue++ }
    }
    fun recallDone(id: String, pct: Int) {
        val stage = recallState(id)?.first ?: 0
        val next = if (pct >= 80) (stage + 1).coerceAtMost(5) else stage
        val days = if (pct >= 80) RECALL_DAYS[next] else 1
        p.edit().putString("recall_$id", "$next,${today() + days}").apply(); bumpToday("actQuiz"); version.intValue++
    }

    // ---- voices ----
    var useRecorded: Boolean
        get() = p.getBoolean("useRecorded", true)
        set(v) { p.edit().putBoolean("useRecorded", v).apply(); version.intValue++ }
    var onlineVoices: Boolean
        get() = p.getBoolean("onlineVoices", false)
        set(v) { p.edit().putBoolean("onlineVoices", v).apply(); version.intValue++ }

    // ---- listening speed ----
    var speechRate: Float
        get() = p.getFloat("rate", 0.9f)
        set(v) { p.edit().putFloat("rate", v).apply(); version.intValue++ }

    // ---- streak ----
    private fun markActive() {
        val t = today(); val last = p.getLong("lastDay", -1)
        if (last == t) { version.intValue++; return }
        val streak = if (last == t - 1) p.getInt("streak", 0) + 1 else 1
        p.edit().putLong("lastDay", t).putInt("streak", streak).apply()
        version.intValue++
    }
    fun streak(): Int {
        val last = p.getLong("lastDay", -1)
        return if (last >= today() - 1) p.getInt("streak", 0) else 0
    }

    fun activeToday() = p.getLong("lastDay", -1) == today()

    // ---- answers, mistakes and weak topics ----
    /** Keys of questions answered wrong and not yet answered right since. Key = "setId#index". */
    private val mistakes: MutableSet<String> = JSONArray(p.getString("mistakes", "[]")).let { a ->
        (0 until a.length()).map { a.getString(it) }.toMutableSet()
    }
    /** topic -> [right, wrong] */
    private val stats: MutableMap<String, IntArray> = JSONObject(p.getString("stats", "{}")!!).let { o ->
        o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { intArrayOf(it.getInt(0), it.getInt(1)) } }.toMutableMap()
    }

    fun recordAnswer(key: String, topic: String, ok: Boolean) {
        val st = stats.getOrPut(topic) { intArrayOf(0, 0) }
        if (ok) st[0]++ else st[1]++
        if (ok) mistakes.remove(key) else mistakes.add(key)
        saveAnswers()
    }
    fun mistakes(): Set<String> = mistakes
    fun dismissMistake(key: String) { mistakes.remove(key); saveAnswers() }
    fun stats(): Map<String, IntArray> = stats

    private fun saveAnswers() {
        val o = JSONObject(); stats.forEach { (k, v) -> o.put(k, JSONArray(listOf(v[0], v[1]))) }
        p.edit().putString("mistakes", JSONArray(mistakes.toList()).toString()).putString("stats", o.toString()).apply()
        version.intValue++
    }

    // ---- today's activity, for the study plan ----
    fun bumpToday(field: String) {
        val e = p.edit()
        if (p.getLong("actDay", -1) != today()) {
            e.putLong("actDay", today()); ACT.forEach { e.putInt(it, 0) }
        }
        e.putInt(field, todayCount(field) + 1).apply()
        version.intValue++
    }
    fun todayCount(field: String) = if (p.getLong("actDay", -1) == today()) p.getInt(field, 0) else 0

    // ---- study plan ----
    /** Exam date as epoch day, or -1 if not set. */
    var examDay: Long
        get() = p.getLong("examDay", -1)
        set(v) { p.edit().putLong("examDay", v).apply(); version.intValue++ }
    /** Hour of the daily reminder, or -1 for off. */
    var reminderHour: Int
        get() = p.getInt("remindHour", -1)
        set(v) { p.edit().putInt("remindHour", v).apply(); version.intValue++ }
    fun lastMockDay(): Long? = mockHistory().lastOrNull()?.optString("date")?.let {
        runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull()
    }
    fun dueCount() = srs.values.count { it.due <= today() }

    // ---- appearance: 0 = follow phone, 1 = light, 2 = dark ----
    val theme = mutableIntStateOf(p.getInt("theme", 0))
    fun setTheme(v: Int) { p.edit().putInt("theme", v).apply(); theme.intValue = v }

    // ---- backup ----
    fun exportJson(): String {
        val o = JSONObject()
        p.all.forEach { (k, v) ->
            val tag = when (v) { is String -> "s"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is Boolean -> "b"; else -> null }
            if (tag != null) o.put(k, JSONArray().put(tag).put(v))
        }
        return JSONObject().put("app", "frenchprep").put("format", 1).put("prefs", o).toString(1)
    }

    /** Replaces all progress with the backup. Throws if the file isn't a backup of this app. */
    fun importJson(text: String) {
        val root = JSONObject(text)
        require(root.optString("app") == "frenchprep") { "This isn't a Prép TEF/TCF backup file." }
        val o = root.getJSONObject("prefs")
        val e = p.edit().clear()
        o.keys().forEach { k ->
            val a = o.getJSONArray(k)
            when (a.getString(0)) {
                "s" -> e.putString(k, a.getString(1)); "i" -> e.putInt(k, a.getInt(1)); "l" -> e.putLong(k, a.getLong(1))
                "f" -> e.putFloat(k, a.getDouble(1).toFloat()); "b" -> e.putBoolean(k, a.getBoolean(1))
            }
        }
        e.commit()
    }

    companion object {
        val ACT = listOf("actCards", "actQuiz", "actDict", "actSpeak", "actVerbs")
        val RECALL_DAYS = listOf(1, 3, 7, 21, 60, 120)
    }
}
