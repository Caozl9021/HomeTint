// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AxmlTest {
    @Test
    fun adaptiveIconLayout() {
        val bytes = Axml.document {
            element("adaptive-icon") {
                element("background") { ref(AndroidAttrs.drawable, 0x7f050000) }
                element("foreground") {
                    element("bitmap") {
                        ref(AndroidAttrs.tint, 0x7f050001) // added out of id order on purpose
                        ref(AndroidAttrs.src, 0x7f010000)
                    }
                }
                element("monochrome") {
                    element("inset") {
                        attr(AndroidAttrs.inset, ResValue.fraction(16.7f))
                        ref(AndroidAttrs.drawable, 0x7f010000)
                    }
                }
            }
        }
        val x = TestParse.xml(bytes)
        assertFalse("UTF-16 pool", x.pool.utf8)
        // Attribute names with ids lead the pool, in id order, index-aligned with the resource map.
        assertEquals(listOf(0x01010119, 0x01010121, 0x01010199, 0x010104b5), x.resIds)
        assertEquals(listOf("src", "tint", "drawable", "inset"), x.pool.strings.take(4))
        assertEquals(listOf("android" to AndroidAttrs.NS), x.namespaces)
        // "inset" the element and "inset" the attribute are different strings.
        assertEquals(2, x.pool.strings.count { it == "inset" })

        assertEquals("adaptive-icon", x.root.name)
        assertEquals(listOf("background", "foreground", "monochrome"), x.root.children.map { it.name })
        val bitmap = x.root.children[1].children.single()
        assertEquals(listOf("src", "tint"), bitmap.attrs.map { it.name })
        for (a in bitmap.attrs) {
            assertEquals(AndroidAttrs.NS, a.ns)
            assertEquals(ResValue.TYPE_REFERENCE, a.type)
            assertNull("no raw value for typed attributes", a.raw)
        }
        assertEquals(0x7f010000, bitmap.attrs[0].data)
        assertEquals(0x01010119, bitmap.attrs[0].resId)
        val inset = x.root.children[2].children.single()
        assertEquals(listOf(0x01010199, 0x010104b5), inset.attrs.map { it.resId })
        // aapt2 writes android:inset="16.7%" as exactly this.
        assertEquals(ResValue.TYPE_FRACTION, inset.attrs[1].type)
        assertEquals(0x15604230, inset.attrs[1].data)
    }

    @Test
    fun plainAttributesAndStrings() {
        val bytes = Axml.document {
            element("resources") {
                element("item") {
                    attr("drawable", "x")
                    attr("component", "ComponentInfo{com.example/com.example.Main}")
                }
                element("item") { attr("component", "ComponentInfo{com.b/com.b.C}"); attr("drawable", "x") }
            }
        }
        val x = TestParse.xml(bytes)
        assertTrue("no resource ids", x.resIds.isEmpty())
        assertTrue("no namespace", x.namespaces.isEmpty())
        val item = x.root.children[0]
        assertEquals(listOf("component", "drawable"), item.attrs.map { it.name }) // sorted by name
        for (a in item.attrs) {
            assertNull(a.ns)
            assertEquals(ResValue.TYPE_STRING, a.type)
            assertEquals("raw value = the string", a.raw, x.pool.strings[a.data])
        }
        assertEquals("x", item.attrs[1].raw)
        assertEquals("strings are shared", 1, x.pool.strings.count { it == "x" })
    }

    @Test
    fun namespacedAndPlainNamesWithTheSameText() {
        val bytes = Axml.document {
            element("e") {
                attr("name", "plain")
                attr(AndroidAttrs.name, "android")
                attr(AndroidAttrs.enabled, false)
                attr(AndroidAttrs.exported, true)
                attr(AndroidAttrs.versionCode, -5)
                attr("style", "s")
                attr(AndroidAttrs.id, ResValue.reference(0x7f080001))
            }
        }
        val x = TestParse.xml(bytes)
        val a = x.root.attrs
        assertEquals(listOf("name", "enabled", "exported", "id", "versionCode", "name", "style"), a.map { it.name })
        assertEquals(listOf(0x01010003, 0x0101000e, 0x01010010, 0x010100d0, 0x0101021b, 0, 0), a.map { it.resId })
        assertEquals("android", a[0].raw)
        assertEquals("plain", a[5].raw)
        assertNull(a[5].ns)
        assertEquals(0, a[1].data)
        assertEquals(-1, a[2].data) // true = 0xFFFFFFFF
        assertEquals(ResValue.TYPE_INT_BOOLEAN, a[2].type)
        assertEquals(ResValue.TYPE_INT_DEC, a[4].type)
        assertEquals(-5, a[4].data)
        // id/class/style positions in the attribute extension (1-based): android:id is 4th, style 7th.
        val b = TestParse.le(bytes)
        val start = 8 + x.pool.size + 8 + 4 * x.resIds.size + 24
        assertEquals(0x0102, b.getShort(start).toInt())
        assertEquals(4, b.getShort(start + 30).toInt())
        assertEquals(0, b.getShort(start + 32).toInt())
        assertEquals(7, b.getShort(start + 34).toInt())
    }

    @Test
    fun refusesBadDocuments() {
        expectFailure { Axml.document { } }
        expectFailure { Axml.document { element("a"); element("b") } }
        expectFailure { Axml.document { element("a") { attr("x", 1); attr("x", 2) } } }
        expectFailure { ResValue.reference(5) }
    }

    @Test
    fun valueEncodings() {
        assertEquals(0x00001001, ResValue.dimension(16f, ResValue.UNIT_DIP).data) // 16dp
        assertEquals(0x00000801, ResValue.dimension(8f, ResValue.UNIT_DIP).data)
        assertEquals(0, ResValue.fraction(0f).data)
        assertEquals(0x40000030, ResValue.fraction(50f).data) // 0.5 = mantissa 0x400000 at radix 0p23
        // -0.75 (the themed-icon glyph's inset): the mantissa negated in 24 bits, as TypedValue reads it back signed.
        assertEquals(0xA0000030.toInt(), ResValue.fraction(-75f).data)
        assertEquals(0x00006401, ResValue.dimension(100f, ResValue.UNIT_DIP).data)
        assertNotEquals(ResValue.fraction(10f).data, ResValue.fraction(10f, parent = true).data)
        assertEquals(-1, ResValue.bool(true).data)
        assertEquals(java.lang.Float.floatToRawIntBits(0.25f), ResValue.float(0.25f).data)
    }

    private fun expectFailure(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        } catch (_: IllegalStateException) {
            return
        }
        fail("expected a failure")
    }

    @Test
    fun manifestDeclaresRtlSupport() {
        // Without android:supportsRtl the app runs in RTL compatibility mode, where paddingStart/End lose to a
        // paddingLeft/Right from a parent style (MDC's Expressive buttons then took Material3's 24 dp padding).
        val bytes = Manifests.iconPack(
            packageName = "com.example.rtl", versionCode = 1, versionName = "1", minSdk = 31, targetSdk = 37,
            label = 0x7f040000, icon = 0x7f020000, hasCode = true, supportsRtl = true,
        ).toByteArray()
        val app = TestParse.xml(bytes).root.children.first { it.name == "application" }
        val rtl = app.attrs.first { it.resId == AndroidAttrs.supportsRtl.id }
        assertEquals(ResValue.TYPE_INT_BOOLEAN, rtl.type)
        assertEquals(-1, rtl.data)
    }
}
