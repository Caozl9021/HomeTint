// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DedupeTest {
    private val same = (0 until 10).map { Dedupe.Picture("com.app$it/monochrome.png", false, "same") }

    @Test
    fun theFirstAppKeepsTheFilesTheOthersBecomeAliases() {
        val aliases = Dedupe.aliases(same)
        assertEquals(9, aliases.size)
        assertEquals(setOf("com.app0"), aliases.values.toSet())
        assertEquals(listOf("com.app0/monochrome.png"), Dedupe.kept(same, aliases).map { it.path })
    }

    @Test
    fun onlyAppsAlikeInEveryIcon() {
        val pics = listOf(
            Dedupe.Picture("com.a/monochrome.png", false, "m"), Dedupe.Picture("com.a/icon.png", true, "c"),
            Dedupe.Picture("com.b/monochrome.png", false, "m"),
            Dedupe.Picture("com.c/monochrome.png", false, "m"), Dedupe.Picture("com.c/icon.png", true, "c"),
            // Not in a package folder: never an alias.
            Dedupe.Picture("icons/com.d.png", false, "m"),
        )
        assertEquals(mapOf("com.c" to "com.a"), Dedupe.aliases(pics))
    }

    @Test
    fun fixedAppsKeepTheirFiles() {
        assertFalse("com.app1" in Dedupe.aliases(same, fixed = setOf("com.app1")))
    }

    @Test
    fun aliasesStopAtTheBudget() {
        val one = "com.app1".length + "com.app0".length + 6
        assertEquals(2, Dedupe.aliases(same, budget = 2 * one).size)
        assertEquals(0, Dedupe.aliases(same, budget = one - 1).size)
    }
}
