package com.frenchprep.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ContentTest {
    private val dir = File("src/main/assets")
    private val c = Content.load(dir.list()!!.toList()) { File(dir, it).readText() }

    @Test fun loadsEverything() {
        println("lessons=${c.lessons.size} cards=${c.cards.size} decks=${c.cards.map { it.deck }.distinct().size} quizzes=${c.quizzes.size} " +
            "reading=${c.reading.size} listening=${c.listening.size} writing=${c.writing.size} speaking=${c.speaking.size} mocks=${c.mocks.size}")
        assertEquals(38, c.lessons.size)
        assertTrue(c.cards.size > 3900)
        assertEquals(18, c.writing.size)
        assertEquals(18, c.speaking.size)
        assertEquals(8, c.reading.size)
        assertEquals(6, c.listening.size)
        assertEquals(6, c.mocks.size)
        c.mocks.forEach { m ->
            assertTrue(m.reading.all { it.text != null })
            assertTrue(m.listening.all { it.script != null })
        }
    }

    @Test fun fullLengthMocksHave40And40() {
        c.mocks.filter { it.id != "mock1" }.forEach { m ->
            assertEquals(m.id, 40, m.reading.sumOf { it.questions.size })
            assertEquals(m.id, 40, m.listening.sumOf { it.questions.size })
            assertEquals(60, m.readMinutes); assertEquals(40, m.listenMinutes)
        }
    }

    @Test fun everyMockQuestionHasValidAnswerAndLevel() {
        c.mocks.flatMap { it.reading + it.listening }.flatMap { it.questions }.forEach { q ->
            val o = q.options!!
            assertTrue(q.prompt, q.answer in o.indices)
            assertEquals(q.prompt, o.size, o.toSet().size)
            assertTrue(q.prompt, q.level in setOf("A1", "A2", "B1", "B2", "C1"))
        }
    }

    @Test fun quizMultipleChoiceAnswersInRange() {
        c.quizzes.flatMap { it.questions }.filter { it.options != null }.forEach { q ->
            assertTrue(q.prompt, q.answer in q.options!!.indices)
        }
    }

    @Test fun lessonQuizzesExist() {
        c.lessons.filter { it.quiz != null }.forEach { assertNotNull("quiz for ${it.id}", c.quiz(it.quiz)) }
    }

    @Test fun cardIdsUnique() = assertEquals(c.cards.size, c.cards.map { it.id }.toSet().size)

    @Test fun typedAnswersMatchThemselvesTypedLoosely() {
        // A learner typing the first accepted answer in capitals, with curly apostrophe and final "?" must be marked right.
        c.quizzes.flatMap { it.questions }.mapNotNull { it.typed }.forEach { ans ->
            val typed = ans.first().uppercase().replace('\'', '’') + " ?"
            assertTrue("$typed vs $ans", normalize(typed) in ans.map { normalize(it) })
        }
    }

    @Test fun normalizeAndAccents() {
        assertEquals("comment allez-vous", normalize("Comment  allez-vous ?"))
        assertEquals("j'y pense", normalize("J’y pense."))
        assertEquals("ete", stripAccents("été"))
        assertNotEquals(normalize("ete"), normalize("été"))
    }

    @Test fun versionCompare() {
        assertTrue(Updates.isNewer("1.1", "1.0"))
        assertTrue(Updates.isNewer("1.10", "1.9"))
        assertTrue(Updates.isNewer("2", "1.9.9"))
        assertFalse(Updates.isNewer("1.0", "1.0"))
        assertFalse(Updates.isNewer("1.0", "1.1"))
    }

    @Test fun examplesSplit() {
        assertEquals("Bonjour" to "Hello", Content.splitExample("=Bonjour|Hello"))
        assertEquals("a | b".substringBefore("|").trim() to "b", Content.splitExample("=a | b"))
    }

    @Test fun dictationScoring() {
        val (w, score) = dictationCheck("Je suis allé à l'école.", "je suis alle a l'école")
        assertEquals(listOf(0, 0, 1, 1, 0), w.map { it.kind })
        assertEquals(80, score)
        val (w2, s2) = dictationCheck("Il fait très beau aujourd'hui.", "il fait beau aujourdhui")
        assertEquals(listOf(0, 0, 2, 0, 2), w2.map { it.kind })
        assertEquals(60, s2)
        assertEquals(100, dictationCheck("Bonjour, Marc !", "bonjour marc").second)
    }

    @Test fun dictationSentencesAreClean() {
        assertTrue(c.dictation.size > 200)
        c.dictation.forEach { (lvl, t) ->
            assertTrue(t, lvl.isNotEmpty() && !t.contains("___") && !t.contains("/") && !t.contains("("))
        }
    }

    @Test fun answerKeysResolve() {
        val q = c.quizzes.first()
        val f = c.find("${q.id}#0")!!
        assertEquals(q.questions[0].prompt, f.q.prompt)
        assertNull(f.passage)
        val m = c.mocks.first { it.id == "mock2" }
        val mf = c.find("mock2/L/1#0")!!
        assertEquals(m.listening[1].questions[0].prompt, mf.q.prompt)
        assertNotNull(mf.passage!!.script)
        assertEquals("mock:L:${mf.q.level}", c.topicOf(mf.key, mf.q))
        assertTrue(c.topicTitle(c.topicOf(mf.key, mf.q)).startsWith("Mock listening"))
        val r = c.reading.first()
        assertEquals(r.id, c.topicOf("${r.id}#0", r.questions[0]))
        assertNull(c.find("nope#0")); assertNull(c.find("mock2/R/99#0")); assertNull(c.find("garbage"))
    }

    @Test fun planHelpers() {
        assertEquals(14, mockEvery(100)); assertEquals(7, mockEvery(30)); assertEquals(3, mockEvery(10))
        assertTrue(phaseAdvice(-1).contains("passed"))
    }

    @Test fun flashcardChoices() {
        val rnd = kotlin.random.Random(1)
        c.cards.shuffled(rnd).take(500).forEach { card ->
            listOf(false, true).forEach { reverse ->
                val ch = cardChoices(card, c.cards, reverse, rnd)
                val right = if (reverse) card.fr else card.en
                assertEquals(card.id, 4, ch.size)
                assertTrue(card.id, right in ch)
                assertEquals(card.id, 4, ch.map { normalize(it) }.toSet().size)
            }
        }
        // Distractors come from the same deck when it is big enough.
        val deck = c.cards.filter { it.deck == "B1–B2: Health & body" }
        val ch = cardChoices(deck.first(), c.cards, false, rnd)
        assertTrue(ch.all { o -> deck.any { it.en == o } })
    }

    @Test fun speakingTargetsAndScores() {
        assertTrue("un collègue" in spokenTargets("un / une collègue"))
        assertTrue("une collègue" in spokenTargets("un / une collègue"))
        assertEquals(listOf("le dîner"), spokenTargets("le dîner (Québec)"))
        assertEquals(listOf("fatigué"), spokenTargets("fatigué(e)"))
        assertEquals(listOf("demander à quelqu'un de"), spokenTargets("demander à qqn de"))
        // Accents can't be heard, so they don't count; the best of the recognizer's guesses wins.
        assertEquals(100, speechCheck("Je suis allé à l'école.", listOf("je suis alle a l'ecole")).second)
        assertEquals(100, speechCheck("un / une collègue", listOf("un collègue")).second)
        assertEquals(100, speechCheck("Bonjour", listOf("bonne jour", "bonjour")).second)
        // Extra or missing words lower the score.
        assertEquals(50, speechCheck("bonjour", listOf("bonjour madame")).second)
        assertEquals(50, speechCheck("bonjour madame", listOf("bonjour")).second)
    }

    @Test fun shadowingLines() {
        c.listening.forEach { assertEquals(it.script, shadowLines(it)) }
        c.reading.forEach { p ->
            val lines = shadowLines(p)
            assertTrue(p.id, lines.isNotEmpty())
            assertTrue(p.id, lines.all { it.split(' ').size >= 3 })
        }
        val oral = c.cards.filter { it.deck.startsWith("Oral: ") }
        assertTrue(oral.size >= 150)
    }
}
