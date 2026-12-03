// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import moe.shiomi.hometint.core.Rules
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Icons of a library made here that came from another library: what is recorded when it is made, when that library's
 * changes are offered, what ignoring remembers and what applying does.
 */
class ProvenanceTest {
    // (A valid id per letter: 40 hex digits.)
    private fun mask(c: Char) = "i" + "%02x".format(c.code).repeat(20)

    private val b = LibraryRef("Lb", "Theirs", true, 3, 3, version = "1.0", community = "abcdefghijklmnop", libId = "x.theirs")
    private val bIcons = listOf(
        LibIcon("Chrome", mask('a'), "com.android.chrome"),
        LibIcon("Maps", mask('b'), "com.google.maps"),
        LibIcon("Clock", mask('c'), "com.clock"),
    )
    private val a = LibraryRef("La", "Mine", false, 4, 4, version = "1.0", source = LibSource(LibSource.CREATED))

    private fun from(file: String, target: String, version: String = "1.0") = LibFrom("Lb", "x.theirs", "abcdefghijklmnop", version, file, target)

    // Mine: Chrome copied as it was (a mask set from the library), Maps and Clock drawn again, Notes not from a library.
    private val aIcons = listOf(
        LibIcon("Chrome", mask('a'), "com.android.chrome", from = from(mask('a'), "com.android.chrome")),
        LibIcon("Maps", mask('m'), "com.google.maps", from = from(mask('b'), "com.google.maps")),
        LibIcon("Clock", mask('n'), "com.clock", from = from(mask('c'), "com.clock")),
        LibIcon("Notes", mask('o'), "com.notes"),
    )

    // Their 1.1: Chrome changed, Maps the same, Clock gone.
    private val b11 = b.copy(version = "1.1")
    private val b11Icons = listOf(LibIcon("Chrome", mask('x'), "com.android.chrome"), LibIcon("Maps", mask('b'), "com.google.maps"))

    private fun icons(map: Map<String, List<LibIcon>>): (String) -> List<LibIcon> = { map[it].orEmpty() }

    @Test
    fun recordedWhenMade() {
        val c = Config(
            libraries = listOf(b, LibraryRef("Ls", "Saved", true, 1, 1, saved = true), a),
            rules = mapOf("com.x" to AppRule(Rules.Kind.FILE, mask('a'), origin = Origin(Origin.KIND_LIBRARY, library = "Lb", name = "Chrome"))),
        )
        val lib = icons(mapOf("Lb" to bIcons, "Ls" to listOf(LibIcon("Saved", mask('s'), "com.s"))))
        val owners = mapOf("com.google.maps" to ("Lb" to mask('b')), "com.s" to ("Ls" to mask('s')))
        // A mask set for an app from a library: its file, the library's icon it is (by file).
        val set = LibraryMaker.origin(c, "com.x/com.x.Main", "com.x", c.rules["com.x"], LibraryMaker.Gave.OWN_MASK, owners, null, emptyList(), lib)
        assertEquals(LibFrom("Lb", "x.theirs", "abcdefghijklmnop", "1.0", mask('a'), "com.android.chrome", "Chrome"), set)
        // From an applied library, by the app's package.
        val applied = LibraryMaker.origin(c, "com.google.maps/com.google.Maps", "com.google.maps", null, LibraryMaker.Gave.LIBRARY, owners, null, emptyList(), lib)
        assertEquals("com.google.maps", applied?.target)
        assertEquals(mask('b'), applied?.file)
        // Not from HomeTint's own saved library, nor from a generated or system icon.
        assertNull(LibraryMaker.origin(c, "com.s/com.s.A", "com.s", null, LibraryMaker.Gave.LIBRARY, owners, null, emptyList(), lib))
        assertNull(LibraryMaker.origin(c, "com.y/com.y.A", "com.y", null, LibraryMaker.Gave.OTHER, owners, null, emptyList(), lib))
        // A new version of the same library: its icon keeps where it came from.
        val self = LibraryMaker.origin(c.copy(libraries = c.libraries.map { if (it.id == "La") it.copy(enabled = true) else it }),
            "com.clock/com.clock.Main", "com.clock", null, LibraryMaker.Gave.LIBRARY, mapOf("com.clock" to ("La" to mask('n'))), "La", aIcons, lib)
        assertEquals(from(mask('c'), "com.clock"), self)
    }

    @Test
    fun keptInTheLibraryFile() {
        val back = Config.libIconsFromJson(JSONObject(Config.libIconsToJson(aIcons).toString()))
        assertEquals(aIcons, back)
        // (Libraries written before have none: read as before.)
        assertNull(Config.libIconsFromJson(JSONObject("""{"icons":[{"n":"A","f":"${mask('a')}","t":"com.a"}]}""")).single().from)
    }

    @Test
    fun changedOrGoneIsOffered() {
        val libs = listOf(b11, a)
        val affected = Provenance.affected(a, aIcons, b11, b11Icons, libs)
        assertEquals(listOf("com.android.chrome" to mask('x'), "com.clock" to null), affected.map { it.icon.target to it.now?.file })
        val prompts = Provenance.prompts(libs, icons(mapOf("Lb" to b11Icons, "La" to aIcons)))
        assertEquals(1, prompts.size)
        assertEquals("La", prompts[0].own.id)
        assertEquals("Lb", prompts[0].source.id)
        assertEquals("1.1", prompts[0].token)
        // The same version as when it was made: nothing (even if an icon there was replaced by hand).
        assertTrue(Provenance.affected(a, aIcons, b, b11Icons, listOf(b, a)).isEmpty())
    }

    @Test
    fun foundAgainAfterAReinstall() {
        // Removed and installed again: another id here, the same community entry.
        val again = b11.copy(id = "Lc")
        assertEquals("Lc", Provenance.source(aIcons[0].from!!, listOf(again, a))?.id)
        assertEquals(2, Provenance.affected(a, aIcons, again, b11Icons, listOf(again, a)).size)
        assertNull(Provenance.source(aIcons[0].from!!, listOf(LibraryRef("Ld", "Other", true, 1, 1), a)))
    }

    @Test
    fun ignoredUntilTheNextVersion() {
        val map = mapOf("Lb" to b11Icons, "La" to aIcons)
        val ignored = a.copy(skip = mapOf("Lb" to "1.1"))
        assertTrue(Provenance.prompts(listOf(b11, ignored), icons(map)).isEmpty())
        // 1.2 changes them again: offered again.
        assertEquals(1, Provenance.prompts(listOf(b11.copy(version = "1.2"), ignored), icons(map)).size)
        // Without versions, the changes themselves are what is ignored.
        val noVersion = b11.copy(version = "")
        val t1 = Provenance.token(noVersion, Provenance.affected(a, aIcons, noVersion, b11Icons, listOf(noVersion, a)))
        val other = listOf(LibIcon("Chrome", mask('y'), "com.android.chrome"), LibIcon("Maps", mask('b'), "com.google.maps"))
        val t2 = Provenance.token(noVersion, Provenance.affected(a, aIcons, noVersion, other, listOf(noVersion, a)))
        assertNotEquals(t1, t2)
        assertTrue(t1.startsWith("#"))
    }

    @Test
    fun applyingTakesTheNewIcons() {
        val libs = listOf(b11, a)
        val out = Provenance.applied(a, aIcons, b11, b11Icons, libs) { icon, now -> if (icon.file == icon.from?.file) now.file else mask('r') }
        // Chrome: their new file (it was copied as it was); Maps: unchanged, now of 1.1; Clock: gone; Notes: as it was.
        assertEquals(listOf("com.android.chrome", "com.google.maps", "com.notes"), out.map { it.target })
        assertEquals(mask('x'), out[0].file)
        assertEquals(LibFrom("Lb", "x.theirs", "abcdefghijklmnop", "1.1", mask('x'), "com.android.chrome", "Chrome"), out[0].from)
        assertEquals(mask('m'), out[1].file)
        assertEquals("1.1", out[1].from?.version)
        assertNull(out[2].from)
        // Nothing left to offer.
        assertTrue(Provenance.affected(a, out, b11, b11Icons, libs).isEmpty())
    }

    @Test
    fun libraryChoicesKept() {
        val lib = LibraryRef("La", "Mine", true, 1, 1, community = "abcdefghijklmnop", autoUpdate = true, ignored = "2.0", skip = mapOf("Lb" to "1.1", "bad" to "x"))
        val back = Config.fromJson(Config(libraries = listOf(lib)).toJson()).libraries.single()
        assertEquals(lib.copy(skip = mapOf("Lb" to "1.1")), back.copy(skip = back.skip))
        assertEquals(mapOf("Lb" to "1.1"), back.skip)
        assertTrue(back.autoUpdate)
        assertEquals("2.0", back.ignored)
    }

    @Test
    fun updateKeepsTheChoices() {
        val old = LibraryRef("La", "Mine", true, 1, 1, version = "1.0", community = "abcdefghijklmnop", autoUpdate = true, ignored = "1.2",
            skip = mapOf("Lb" to "1.1"))
        val to11 = Libraries.merged(old, LibraryRef("Ln", "Mine", false, 1, 1, version = "1.1"), zip = true)
        assertTrue(to11.autoUpdate)
        assertEquals("1.2", to11.ignored) // still ahead
        assertEquals(mapOf("Lb" to "1.1"), to11.skip)
        // Updated to the ignored version (by hand) or past it: nothing to ignore any more.
        assertNull(Libraries.merged(old, LibraryRef("Ln", "Mine", false, 1, 1, version = "1.2"), zip = true).ignored)
        assertNull(Libraries.merged(old, LibraryRef("Ln", "Mine", false, 1, 1, version = "1.3"), zip = true).ignored)
    }
}
