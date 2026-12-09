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
        saveSrs(); markActive()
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
        markActive()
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
}
