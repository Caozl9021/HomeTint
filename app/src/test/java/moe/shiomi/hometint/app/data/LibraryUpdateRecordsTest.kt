// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import java.io.File
import moe.shiomi.hometint.app.TestContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The records of libraries updated by themselves (with their Undo): never written over when they can't be read, a torn
 * file read from its previous copy, and no clean-up while what they need is unknown.
 */
class LibraryUpdateRecordsTest {
    private val ctx = TestContext()
    private val file get() = File(ctx.filesDir, "library_updates.json")
    private val mask = "i" + "e".repeat(40)

    @Before
    fun setUp() {
        Store.init(ctx)
    }

    @After
    fun tearDown() {
        ctx.delete()
    }

    private fun record(at: Long) = LibraryUpdates.Record(
        "L1", "1.0", "1.1", at,
        Libraries.UpdateUndo(LibraryRef("L1", "One", true, 1, 0), listOf(LibIcon("x", mask, "com.x")), emptyMap(), emptyMap()),
    )

    @Test
    fun savesKeepThePreviousCopy() {
        val at = System.currentTimeMillis()
        LibraryUpdates.add(ctx, record(at))
        assertTrue(LibraryUpdates.markSeen(ctx, "L1", at))
        assertTrue(LibraryUpdates.records(ctx).single().seen)
        // Torn now: the previous copy (not yet seen) is read instead.
        file.writeText("{\"auto\": [")
        assertFalse(LibraryUpdates.records(ctx).single().seen)
        assertFalse(LibraryUpdates.recordsUnreadable)
        assertEquals(setOf(mask), LibraryUpdates.heldFiles(ctx).first)
    }

    @Test
    fun unreadableRecordsAreNotWrittenOverOrCleanedUpAfter() {
        file.writeText("{\"auto\": [{\"lib\": \"L1\"")
        val icon = File(Store.iconsDir, "$mask.png").apply {
            writeBytes(byteArrayOf(1, 2, 3))
            setLastModified(System.currentTimeMillis() - 3_600_000L)
        }
        assertTrue(LibraryUpdates.records(ctx).isEmpty())
        assertTrue(LibraryUpdates.recordsUnreadable)
        // (Removing one would write the empty list it read: their Undo would be gone.)
        assertFalse(LibraryUpdates.remove(ctx, "L1", 1))
        assertFalse(LibraryUpdates.markSeen(ctx, "L1", 1))
        assertThrows(java.io.IOException::class.java) { LibraryUpdates.add(ctx, record(System.currentTimeMillis())) }
        assertEquals("{\"auto\": [{\"lib\": \"L1\"", file.readText())
        // What their Undo needs is unknown: nothing is cleaned up.
        assertThrows(java.io.IOException::class.java) { LibraryUpdates.heldFiles(ctx) }
        Store.collectGarbage(Store.config)
        assertTrue(icon.exists())
    }
}
