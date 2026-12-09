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
        assertTrue(c.cards.size > 2500)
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
}
