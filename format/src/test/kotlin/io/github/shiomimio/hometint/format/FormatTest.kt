// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FormatTest {
    @Test
    fun jsonReadsAndWrites() {
        val o = Json.obj("""{"a":1,"b":[true,null,"x\n\u00e9"],"c":{"d":-2.5e1},"a":2}""")!!
        assertEquals(1L, o["a"]) // a repeated key keeps the first
        assertEquals(listOf(true, null, "x\né"), o["b"])
        assertEquals(-25.0, o.obj("c")!!["d"])
        // (Whole numbers are written without a fraction.)
        assertEquals("""{"a":1,"b":[true,null,"x\né"],"c":{"d":-25}}""", Json.write(o))
        assertEquals("\"\\u2028\"", Json.write("\u2028"))
    }

    @Test
    fun jsonRefusesBadInput() {
        for (bad in listOf("{", "[1,]", "{\"a\" 1}", "01", "\"\u0001\"", "nul", "{} x", "\"\\x\"", "1.", "-")) {
            try {
                Json.parse(bad)
                fail("accepted: $bad")
            } catch (e: Json.SyntaxException) {
                // expected
            }
        }
        val deep = "[".repeat(Json.MAX_DEPTH + 2) + "]".repeat(Json.MAX_DEPTH + 2)
        try {
            Json.parse(deep)
            fail("accepted deep nesting")
        } catch (e: Json.SyntaxException) {
            // expected
        }
        assertNull(Json.obj("[1]"))
    }

    @Test
    fun infoIsCleaned() {
        val info = LibraryInfo.parse("""{"format":2,"name":"Evil‮ Name","author":"a\nb","homepage":"javascript:x","shape":"system",
            "license":"CC BY 4.0","translations":{"zh_cn":{"name":"名"},"english":{"name":"x"}},
            "aliases":{"com.a.lite":"com.a","bad name":"com.a","com.b":"com.b"},"x-note":1}""".toByteArray())!!
        assertEquals("Evil Name", info.name)
        assertEquals("a b", info.author)
        assertNull(info.homepage)
        assertEquals("system", info.shape)
        assertEquals(setOf("zh-CN"), info.translations.keys)
        assertEquals(mapOf("com.a.lite" to "com.a"), info.aliases)
        assertNull(LibraryInfo.parse("{\"name\": “x”}".toByteArray()))
    }

    @Test
    fun layout() {
        assertEquals(LibraryZip.Kind.COLOR, LibraryZip.kind("com.a/icon.png", true))
        assertEquals(LibraryZip.Kind.MONO, LibraryZip.kind("com.a/icon.png", false))
        assertEquals(LibraryZip.Kind.MONO, LibraryZip.kind("com.a/monochrome.webp", true))
        assertEquals(LibraryZip.Kind.COVER, LibraryZip.kind("cover.png", true))
        assertNull(LibraryZip.kind("com.a/icon_2x2.png", true))
        assertNull(LibraryZip.kind("__MACOSX/com.a/icon.png", true))
        assertNull(LibraryZip.kind("readme.txt", true))
        assertEquals("com.a/com.a.Main", LibraryZip.colorTarget("com.a/com.a.Main_icon.png"))
        assertNull(LibraryZip.colorTarget("x/com.a/icon.png"))
        assertEquals("com.a", LibraryZip.monoTarget("com.a/monochrome.png"))
        assertEquals("com.tencent.mm", LibraryZip.monoTarget("com.tencent.mm.png"))
        assertEquals("com.android.contacts/D", LibraryZip.monoTarget("com.android.contacts/dialer_monochrome.png") { "D" })
        assertNull(LibraryZip.monoTarget("icons/star.png"))
    }

    @Test
    fun imageHeaders() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 0, 0, 0, 13) +
            "IHDR".toByteArray() + be(432) + be(216) + ByteArray(8)
        assertEquals(432 to 216, ImageHeader.size(png))
        val vp8x = "RIFF".toByteArray() + ByteArray(4) + "WEBPVP8X".toByteArray() + ByteArray(8) + le24(511) + le24(99) + ByteArray(4)
        assertEquals(512 to 100, ImageHeader.size(vp8x))
        assertNull(ImageHeader.size("GIF89a".toByteArray() + ByteArray(30)))
        assertTrue(ImageHeader.usable(png.inputStream()))
        val huge = png.copyOf().also { be(100_000).copyInto(it, 16) }
        assertFalse(ImageHeader.usable(huge.inputStream()))
    }

    private fun be(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    private fun le24(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte())
}
