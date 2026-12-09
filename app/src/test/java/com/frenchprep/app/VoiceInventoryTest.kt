package com.frenchprep.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Writes the list of lines to record (key, speaker, text) for tools/make_voices.py. */
class VoiceInventoryTest {
    @Test fun writeInventory() {
        val dir = File("src/main/assets")
        val c = Content.load(dir.list()!!.toList()) { File(dir, it).readText() }
        val inv = VoicePack.inventory(c)
        assertTrue(inv.size > 3000)
        assertTrue(inv.map { VoicePack.key(it.first, it.second) }.toSet().size == inv.size)
        File("build/voices").mkdirs()
        File("build/voices/inventory.tsv").writeText(inv.joinToString("\n") { (s, t) -> "${VoicePack.key(s, t)}\t${s ?: "-"}\t$t" })
    }
}
