// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a new version of a library changes: icons paired by kind and app, its info field by field. */
class LibraryDiffTest {
    // (A valid id per letter: 40 hex digits.)
    private fun mask(c: Char) = "i" + "%02x".format(c.code).repeat(20)
    private fun color(c: Char) = "c" + "%02x".format(c.code).repeat(20)
    private fun icon(name: String, file: String, target: String?, color: Boolean = false) =
        DiffIcon(name, target, color, file, IconSrc.Stored(file))

    @Test
    fun iconsArePairedByKindAndApp() {
        val old = listOf(
            icon("Chrome", mask('a'), "com.android.chrome"),
            icon("Chrome", color('a'), "com.android.chrome", color = true),
            icon("Maps", mask('b'), "com.google.maps"),
            icon("Gone", mask('c'), "com.gone"),
            icon("Star", mask('d'), null),
        )
        val new = listOf(
            icon("Chrome", mask('a'), "com.android.chrome"), // same
            icon("Chrome", color('x'), "com.android.chrome", color = true), // changed (colour icon only)
            icon("Maps", mask('y'), "com.google.maps"), // changed
            icon("Star", mask('d'), null), // same, matched by name
            icon("New", mask('z'), "com.new"), // added
        )
        val d = LibraryDiff.compare(old, new)
        assertEquals(listOf("com.new"), d.added.map { it.target })
        assertEquals(listOf(color('a') to color('x'), mask('b') to mask('y')), d.changed.map { it.first.id to it.second.id })
        assertEquals(listOf("com.gone"), d.removed.map { it.target })
        assertEquals(2, d.unchanged)
        assertEquals(4, d.icons)
    }

    @Test
    fun sameAppTwiceIsPairedInOrder() {
        // (Icons without an app sharing a name, as a library may have: each its own pair, in order.)
        val old = listOf(icon("Star", mask('a'), null), icon("Star", mask('b'), null))
        val new = listOf(icon("Star", mask('a'), null), icon("Star", mask('c'), null), icon("Star", mask('d'), null))
        val d = LibraryDiff.compare(old, new)
        assertEquals(1, d.unchanged)
        assertEquals(listOf(mask('b') to mask('c')), d.changed.map { it.first.id to it.second.id })
        assertEquals(listOf(mask('d')), d.added.map { it.id })
        assertTrue(d.removed.isEmpty())
    }

    @Test
    fun picturesComparedAsTold() {
        // Another PNG of the same picture: the same icon when the comparison says so.
        val old = listOf(icon("A", mask('a'), "com.a"))
        val new = listOf(icon("A", mask('b'), "com.a"))
        assertEquals(1, LibraryDiff.compare(old, new).changed.size)
        assertEquals(1, LibraryDiff.compare(old, new) { _, _ -> true }.unchanged)
    }

    @Test
    fun infoFieldByField() {
        val old = LibraryRef("L1", "Name", false, 1, 1, author = "Mio", version = "1.0", license = "CC-BY-4.0", description = "About")
        val m = LibraryDiff.meta(old, "Name 2", "1.1", "Mio", "CC-BY-SA-4.0", "https://example.org", "About")
        assertEquals(
            listOf(
                MetaChange(MetaChange.Field.NAME, "Name", "Name 2"),
                MetaChange(MetaChange.Field.VERSION, "1.0", "1.1"),
                MetaChange(MetaChange.Field.LICENSE, "CC-BY-4.0", "CC-BY-SA-4.0"),
                MetaChange(MetaChange.Field.HOMEPAGE, "", "https://example.org"),
            ),
            m,
        )
        // A name the user gave stays through the update: its change isn't shown.
        assertTrue(LibraryDiff.meta(old.copy(renamed = true), "Other", "1.0", "Mio", "CC-BY-4.0", null, "About").isEmpty())
    }

    @Test
    fun storedVersions() {
        val before = LibraryRef("L1", "Lib", true, 2, 2, version = "1.0", renamed = true)
        val after = before.copy(version = "1.1")
        val d = LibraryDiff.ofStored(
            before, listOf(LibIcon("A", mask('a'), "com.a"), LibIcon("B", mask('b'), "com.b")),
            after, listOf(LibIcon("A", mask('a'), "com.a"), LibIcon("B", mask('c'), "com.b"), LibIcon("C", mask('d'), "com.c")),
        )
        assertEquals(1, d.unchanged)
        assertEquals(1, d.changed.size)
        assertEquals(1, d.added.size)
        assertEquals(listOf(MetaChange(MetaChange.Field.VERSION, "1.0", "1.1")), d.meta)
    }
}
