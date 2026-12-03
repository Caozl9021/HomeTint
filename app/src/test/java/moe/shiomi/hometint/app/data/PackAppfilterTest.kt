// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The compiled icon map: each item names its drawable for launchers and gives its id for the pack's own page, which
 * reads that instead of looking thousands of names up one by one (a large pack froze opening its page).
 */
class PackAppfilterTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "iconpack").isDirectory }

    private val ids = mapOf("ht_a_com_a" to 0x7f080001, "ht_c_com_b" to 0x7f080002)
    private val names: (Int) -> String? = { id -> ids.entries.firstOrNull { it.value == id }?.let { "drawable/${it.key}" } }

    private fun tree() = IconPackBuild.appfilterTree(
        listOf(Triple("com.a/com.a.Main", "ht_a_com_a", "A & B"), Triple("com.b/com.b.Main", "ht_c_com_b", "B")),
        listOf("com.c/com.c.Cal" to "ht_a_com_c_"),
        ids::getValue,
    )

    @Test
    fun itemsCarryTheirDrawablesId() {
        // (As the Android project export writes it: aapt2 compiles "@drawable/…" back to the same reference.)
        // (Laid out over several lines where long: compared with its spaces squeezed.)
        val text = tree().toText(names).replace(Regex("""\s+"""), " ")
        assertTrue(text, text.contains(
            "<item component=\"ComponentInfo{com.a/com.a.Main}\" drawable=\"ht_a_com_a\" name=\"A &amp; B\" ht_drawable=\"@drawable/ht_a_com_a\" />",
        ))
        assertTrue(text, text.contains("ht_drawable=\"@drawable/ht_c_com_b\""))
        // Calendars name a prefix of 31 drawables: no id.
        assertTrue(text, text.contains("<calendar component=\"ComponentInfo{com.c/com.c.Cal}\" prefix=\"ht_a_com_c_\" />"))
        // Compiled as the pack holds it (binary XML).
        val bytes = tree().toByteArray()
        assertEquals(0x03, bytes[0].toInt())
    }

    /** The attribute's name is the one the template reads (iconpack/…/Pack.java, DRAWABLE_ID). */
    @Test
    fun theTemplateReadsTheSameAttribute() {
        val pack = File(root, "iconpack/src/main/java/moe/shiomi/hometint/iconpack/Pack.java").readText()
        val name = Regex("""DRAWABLE_ID\s*=\s*"([^"]+)"""").find(pack)?.groupValues?.get(1)
        assertEquals(IconPackBuild.DRAWABLE_ID, name)
    }
}
