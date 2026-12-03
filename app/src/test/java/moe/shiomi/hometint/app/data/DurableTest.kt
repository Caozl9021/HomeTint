// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Durable: files written whole or not at all, one previous version kept, damaged files never written over a good copy. */
class DurableTest {
    private val dir: File = Files.createTempDirectory("durable").toFile()

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun parse(b: ByteArray): String = String(b).also { require(it.startsWith("ok:")) }

    @Test
    fun writeReplacesWholeAndLeavesNoTemporaryFile() {
        val f = File(dir, "a.json")
        Durable.write(f, "ok:1".toByteArray())
        Durable.write(f, "ok:2".toByteArray())
        assertEquals("ok:2", f.readText())
        assertEquals(listOf("a.json"), dir.list()!!.toList())
    }

    @Test
    fun previousVersionKept() {
        val f = File(dir, "config.json")
        Durable.writeKeepingPrevious(f, "ok:1".toByteArray())
        assertFalse(Durable.previous(f).exists())
        Durable.writeKeepingPrevious(f, "ok:2".toByteArray())
        assertEquals("ok:2", f.readText())
        assertEquals("ok:1", Durable.previous(f).readText())
        assertEquals(Durable.Read.Ok("ok:2"), Durable.read(f, ::parse))
    }

    @Test
    fun damagedFileFallsBackToPreviousAndIsSetAside() {
        val f = File(dir, "config.json")
        Durable.writeKeepingPrevious(f, "ok:1".toByteArray())
        Durable.writeKeepingPrevious(f, "ok:2".toByteArray())
        // (A torn write: what is left of the file.)
        f.writeText("ok")
        assertEquals(Durable.Read.Ok("ok:1", fromPrevious = true), Durable.read(f, ::parse))
        // The damaged file went aside, kept; the next write doesn't put it over the good copy.
        assertFalse(f.exists())
        val aside = dir.listFiles()!!.single { Durable.isSetAside(it.name) }
        assertEquals("ok", aside.readText())
        Durable.writeKeepingPrevious(f, "ok:3".toByteArray())
        assertEquals("ok:3", f.readText())
        assertEquals("ok:1", Durable.previous(f).readText())
    }

    @Test
    fun missingFileWithPreviousCopy() {
        // (Interrupted between the two moves: the previous copy and nothing else.)
        val f = File(dir, "config.json")
        Durable.previous(f).writeText("ok:1")
        assertEquals(Durable.Read.Ok("ok:1", fromPrevious = true), Durable.read(f, ::parse))
    }

    @Test
    fun unreadableWithoutPreviousStaysWhereItIs() {
        val f = File(dir, "config.json")
        f.writeText("{broken")
        assertEquals(Durable.Read.Unreadable, Durable.read(f, ::parse))
        assertTrue(f.exists())
        assertEquals(Durable.Read.Missing, Durable.read(File(dir, "none.json"), ::parse))
    }

    @Test
    fun copyAsideKeepsTheOriginal() {
        val f = File(dir, "config.json")
        f.writeText("{broken")
        val copy = Durable.copyAside(f)!!
        assertTrue(f.exists())
        assertEquals("{broken", copy.readText())
        assertTrue(Durable.isSetAside(copy.name))
    }
}
