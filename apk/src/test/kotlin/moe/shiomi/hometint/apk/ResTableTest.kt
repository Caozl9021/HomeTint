// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ResTableTest {
    @Test
    fun idsAreStableAndAssignedBeforeValues() {
        val t = ResTable("com.example.pack")
        assertEquals(0x7f010000, t.id("drawable", "a"))
        assertEquals(0x7f010001, t.id("drawable", "b"))
        assertEquals(0x7f010000, t.file("drawable", "a", "res/drawable-nodpi/a.png", ResConfig(density = ResConfig.DENSITY_NONE)))
        assertEquals(0x7f040000, t.string("app_name", "Pack"))
        assertEquals(0x7f050000, t.colorRef("bg", 0x0106003a))
        assertEquals(0x7f060000, t.bool("b", true))
        assertEquals(0x7f030000, t.file("xml", "appfilter", "res/xml/appfilter.xml"))
        assertEquals(0x7f020000, t.file("mipmap", "ic", "res/mipmap-anydpi/ic.xml"))
        assertEquals(0x7f080000, t.integer("n", 3))
        assertEquals(0x7f010001, t.id("drawable", "b"))
        // b was named but never given a value.
        try {
            t.build()
            fail()
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!, e.message!!.contains("drawable/b"))
        }
        t.file("drawable", "b", "res/drawable-nodpi/b.png", ResConfig(density = ResConfig.DENSITY_NONE))
        t.build()
    }

    @Test
    fun refusesBadInput() {
        val t = ResTable("com.example.pack")
        t.string("s", "a")
        expect { t.string("s", "b") } // same configuration twice
        expect { t.id("style", "x") } // unsupported type
        expect { t.id("string", "bad name") }
        expect { t.file("string", "s2", "res/x.txt") }
        expect { t.file("drawable", "d", "../x.png") }
        expect { ResConfig.parse("land") }
        expect { ResTable("") }
    }

    @Test
    fun layoutMatchesAapt2() {
        val t = ResTable("io.example.ref")
        t.colorRef("bg", 0x0106003a)
        t.colorRef("bg", 0x01060027, ResConfig.NIGHT)
        t.color("fg", 0xff112233.toInt())
        t.string("app_name", "Ref")
        t.string("app_name", "参考", ResConfig.parse("zh-rCN"))
        t.string("app_name", "參考", ResConfig.parse("zh-rTW"))
        t.string("app_name", "参照", ResConfig.parse("ja"))
        t.file("mipmap", "ic", "res/mipmap-anydpi/ic.xml", ResConfig.parse("anydpi"))
        t.file("drawable", "x", "res/drawable-nodpi/x.png", ResConfig.parse("nodpi"))
        t.bool("b", true)
        val table = TestParse.table(t.build())

        assertEquals(0x7f, table.packageId)
        assertEquals("io.example.ref", table.packageName)
        assertEquals(ResTable.TYPES, table.typeNames.strings)
        assertTrue("value pool UTF-8 like aapt2", table.values.utf8)
        assertTrue("key pool UTF-8", table.keys.utf8)
        assertTrue("type pool UTF-16", !table.typeNames.utf8)

        val color = table.specs.getValue(5)
        assertEquals(2, color.typesCount)
        assertEquals(listOf(0x1000, 0), color.flags) // bg varies by ui mode, fg does not
        assertArrayEquals(config(), color.types[0].config)
        assertArrayEquals(config(29 to 0x20), color.types[1].config) // uiMode night
        assertEquals(ResValue.TYPE_REFERENCE to 0x0106003a, color.types[0].entries[0]!!.second)
        assertEquals(ResValue.TYPE_INT_COLOR_ARGB8 to 0xff112233.toInt(), color.types[0].entries[1]!!.second)
        assertEquals(ResValue.TYPE_REFERENCE to 0x01060027, color.types[1].entries[0]!!.second)
        assertNull("fg has no night value", color.types[1].entries[1])
        assertEquals("bg", table.keys.strings[color.types[0].entries[0]!!.first])

        val strings = table.specs.getValue(4)
        assertEquals(listOf(0x4), strings.flags)
        assertEquals(4, strings.types.size)
        assertArrayEquals(config(8 to 'z'.code, 9 to 'h'.code, 10 to 'C'.code, 11 to 'N'.code), strings.types[1].config)
        assertArrayEquals(config(8 to 'j'.code, 9 to 'a'.code), strings.types[3].config)
        val zh = strings.types[1].entries[0]!!.second
        assertEquals(ResValue.TYPE_STRING, zh.first)
        assertEquals("参考", table.values.strings[zh.second])

        val mipmap = table.specs.getValue(2)
        assertEquals(listOf(0), mipmap.flags) // one configuration: nothing varies
        assertArrayEquals(config(14 to 0xfe, 15 to 0xff), mipmap.types.single().config) // anydpi = 0xfffe
        assertEquals("res/mipmap-anydpi/ic.xml", table.values.strings[mipmap.types.single().entries[0]!!.second.second])
        assertArrayEquals(config(14 to 0xff, 15 to 0xff), table.specs.getValue(1).types.single().config) // nodpi

        assertEquals(ResValue.TYPE_INT_BOOLEAN to -1, table.specs.getValue(6).types.single().entries[0]!!.second)
        assertEquals("only used types have chunks", setOf(1, 2, 4, 5, 6), table.specs.keys)
    }

    @Test
    fun configQualifiers() {
        for (q in listOf("", "night", "notnight", "zh-rCN", "zh-rTW-night", "ja", "nodpi", "anydpi-v31", "xxhdpi", "400dpi")) {
            assertEquals(q, ResConfig.parse(q).qualifiers)
        }
        assertEquals(ResConfig(language = "zh", region = "CN", night = true), ResConfig.parse("zh-rCN-night"))
        assertEquals(ResConfig.CONFIG_UI_MODE or ResConfig.CONFIG_LOCALE, ResConfig.parse("ja-night").diff(ResConfig.DEFAULT))
    }

    /** A 64-byte ResTable_config with the given bytes set. */
    private fun config(vararg bytes: Pair<Int, Int>): ByteArray {
        val c = ByteArray(64)
        c[0] = 64
        for ((at, v) in bytes) c[at] = v.toByte()
        return c
    }

    private fun expect(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        }
        fail("expected IllegalArgumentException")
    }

    @Test
    fun aTypeHoldsEntries0ToFFFEOnly() {
        val t = ResTable("com.example.pack")
        var last = 0
        for (i in 0 until 0xFFFF) last = t.id("drawable", "d$i")
        assertEquals(0x7f01fffe, last)
        // (Entry 0xFFFF is never given out.)
        expect { t.id("drawable", "one_more") }
        // Other types are counted apart.
        assertEquals(0x7f040000, t.string("s", "a"))
    }
}
