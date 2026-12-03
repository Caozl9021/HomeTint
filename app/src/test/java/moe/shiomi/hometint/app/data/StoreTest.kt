// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import java.io.File
import moe.shiomi.hometint.app.TestContext
import moe.shiomi.hometint.core.GenMode
import moe.shiomi.hometint.core.Rules
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The store's files: a configuration torn by a crash or a damaged disk never turns into an empty one that is then saved,
 * published and cleaned up after (which once took every icon with it), and the clean-up never takes a file something
 * still needs.
 */
class StoreTest {
    private val ctx = TestContext()
    private val configFile get() = File(ctx.filesDir, "config.json")
    private val hour = 3_600_000L

    private val c1 = Config(rules = linkedMapOf("com.a" to AppRule(Rules.Kind.GENERATED, mode = GenMode.LUMA)))
    private val c2 = Config(rules = linkedMapOf("com.b" to AppRule(Rules.Kind.GENERATED, mode = GenMode.SILHOUETTE)))

    @Before
    fun setUp() {
        Store.init(ctx)
    }

    @After
    fun tearDown() {
        ctx.delete()
    }

    /** Waits for the store thread's saves. */
    private fun flush() = Store.io.submit {}.get()

    /** A file in [dir] named for id [id], last changed an hour ago (old enough to be cleaned up). */
    private fun old(dir: File, id: String, ext: String = ".png") = File(dir, id + ext).apply {
        writeBytes(byteArrayOf(1, 2, 3))
        setLastModified(System.currentTimeMillis() - hour)
    }

    @Test
    fun tornConfigurationFallsBackToItsPreviousCopy() {
        Store.replaceAll(c1)
        Store.replaceAll(c2)
        configFile.writeText(configFile.readText().take(20))
        Store.init(ctx)
        assertEquals(c1, Store.config)
        assertEquals(Store.Problem.FROM_PREVIOUS, Store.problem)
        assertFalse(Store.configUnreadable)
        // (The damaged file is kept aside; saving goes on, the good previous copy stays the previous one.)
        assertTrue(ctx.filesDir.list()!!.any { Durable.isSetAside(it) })
        Store.update { it.copy(scale = 0.9f) }
        flush()
        assertEquals(0.9f, Config.fromJson(org.json.JSONObject(configFile.readText())).scale)
        assertEquals(c1, Config.fromJson(org.json.JSONObject(Durable.previous(configFile).readText())))
        Store.dismissProblem()
        assertNull(Store.problem)
    }

    @Test
    fun unreadableConfigurationIsNeitherSavedOverNorCleanedUpAfter() {
        configFile.writeText("{\"rules\": {\"com.a\": ")
        val icon = old(Store.iconsDir, "i" + "a".repeat(40))
        Store.init(ctx)
        assertEquals(Store.Problem.UNREADABLE, Store.problem)
        assertTrue(Store.damaged)
        assertEquals(Config(), Store.config)

        // Edits stay in memory: the damaged file stays as it is.
        Store.update { it.copy(scale = 0.8f) }
        flush()
        assertEquals("{\"rules\": {\"com.a\": ", configFile.readText())
        // Nothing is cleaned up: what the configuration referred to is unknown.
        Store.collectGarbage(Store.config)
        assertTrue(icon.exists())

        // Restoring a backup (or a reset) replaces it: the damaged file is copied aside first, never deleted.
        Store.replaceAll(c1)
        assertNull(Store.problem)
        assertEquals(c1, Config.fromJson(org.json.JSONObject(configFile.readText())))
        assertEquals("{\"rules\": {\"com.a\": ", ctx.filesDir.listFiles()!!.single { Durable.isSetAside(it.name) }.readText())
    }

    @Test
    fun restoreOverAnUnreadableConfigurationLeavesAGoodPreviousCopy() {
        configFile.writeText("{\"rules\": ")
        Durable.previous(configFile).writeText("{\"scale\": ")
        Store.init(ctx)
        assertEquals(Store.Problem.UNREADABLE, Store.problem)
        Store.replaceAll(c1)
        // Both damaged copies are kept aside; damage before the next save falls back to the restored configuration.
        assertEquals(2, ctx.filesDir.list()!!.count { Durable.isSetAside(it) })
        configFile.writeText("{")
        Store.init(ctx)
        assertEquals(Store.Problem.FROM_PREVIOUS, Store.problem)
        assertEquals(c1, Store.config)
    }

    @Test
    fun unreadableLibraryHoldsTheCleanUpAndIsKeptAside() {
        Store.replaceAll(Config(libraries = listOf(LibraryRef("L1", "One", true, 1, 0))))
        val lib = File(Store.librariesDir, "L1.json").apply { writeText("{\"icons\": [") }
        val icon = old(Store.iconsDir, "i" + "b".repeat(40))
        assertTrue(Store.libraryIcons("L1").isEmpty())
        assertEquals(setOf("L1"), Store.unreadableLibraries)
        assertTrue(Store.damaged)
        Store.collectGarbage(Store.config)
        assertTrue(icon.exists())

        // Written anew (an update, a restore): the unreadable file goes aside first.
        Store.writeLibrary("L1", listOf(LibIcon("x", "i" + "b".repeat(40), "com.x")))
        assertTrue(Store.unreadableLibraries.isEmpty())
        assertEquals(1, Store.libraryIcons("L1").size)
        assertEquals("{\"icons\": [", Store.librariesDir.listFiles()!!.single { Durable.isSetAside(it.name) }.readText())
        assertTrue(lib.isFile)
    }

    @Test
    fun cleanUpTakesOnlyOldFilesNothingNeeds() {
        val kept = "i" + "1".repeat(40)
        Store.replaceAll(Config(rules = linkedMapOf("com.a" to AppRule(Rules.Kind.FILE, arg = kept))))
        val used = old(Store.iconsDir, kept)
        val unused = old(Store.iconsDir, "i" + "2".repeat(40))
        val young = File(Store.iconsDir, "i" + "3".repeat(40) + ".png").apply { writeBytes(byteArrayOf(1)) }
        val aside = old(Store.librariesDir, "L9", ".json.broken-1")
        val gone = old(Store.librariesDir, "L9")
        Store.collectGarbage(Store.config)
        assertTrue(used.exists())
        assertFalse(unused.exists())
        assertTrue(young.exists())
        assertTrue(aside.exists())
        assertFalse(gone.exists())
    }

    @Test
    fun fileFoundAgainByAnImportIsNotCleanedUp() {
        // (A mask already here from long ago, saved again by an import that refers to it only when it is done.)
        val bytes = byteArrayOf(9, 8, 7)
        val id = Store.idOf('i', bytes)
        val f = old(Store.iconsDir, id)
        f.writeBytes(bytes)
        f.setLastModified(System.currentTimeMillis() - hour)
        assertEquals(id, Store.saveMask(bytes))
        Store.collectGarbage(Store.config)
        assertTrue(f.exists())
    }

    @Test
    fun noCleanUpWhileAnImportHoldsFiles() {
        val f = old(Store.iconsDir, "i" + "4".repeat(40))
        Store.holdingFiles { Store.collectGarbage(Store.config) }
        assertTrue(f.exists())
        Store.collectGarbage(Store.config)
        assertFalse(f.exists())
    }

    @Test
    fun emptyFileIsWrittenAgain() {
        // (A file a crash left empty under its content's name would otherwise stand for the picture for good.)
        val bytes = byteArrayOf(5, 6, 7)
        val id = Store.idOf('c', bytes)
        File(Store.colorsDir, "$id.png").writeBytes(ByteArray(0))
        Store.saveColor(bytes)
        assertEquals(3L, File(Store.colorsDir, "$id.png").length())
    }
}
