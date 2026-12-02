// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import java.io.File
import moe.shiomi.hometint.app.TestContext
import moe.shiomi.hometint.app.data.PackSupport.Entry
import moe.shiomi.hometint.app.data.PackSupport.Kind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What a pack's author types in ends up in a pack other people install: only plain, checked values may get through,
 * however it is crafted.
 */
class PackSupportTest {
    private val ctx = TestContext()

    @After
    fun tearDown() {
        ctx.delete()
    }

    @Test
    fun emails() {
        assertEquals("mio@shiomi.moe", PackSupport.email(" mio@shiomi.moe "))
        assertEquals("a.b+icons@mail.example.org", PackSupport.email("a.b+icons@mail.example.org"))
        for (bad in listOf(
            "", "a@b", "@b.c", "a@.c", "a b@c.d", "a@b.c\nBcc: x@y.z", "a@b.c\r\nSubject: x", "a@b.c?subject=x&body=y",
            "\u202Ea@b.c", "a@b.c\u200B", "a@@b.c", "x".repeat(250) + "@b.cd",
        )) assertNull(bad, PackSupport.email(bad))
    }

    @Test
    fun addresses() {
        assertEquals("TQ1fakeAddrForTest", PackSupport.address(" TQ1fakeAddrForTest "))
        assertEquals("0xAbC123", PackSupport.address("0xAbC123"))
        assertEquals("bitcoin:bc1qxyz?amount=1", PackSupport.address("bitcoin:bc1qxyz?amount=1"))
        // (Pasted addresses often end in a line break: trimmed, not refused.)
        assertEquals("abc", PackSupport.address("abc\n"))
        for (bad in listOf("", "a b", "a\nbc", "\u202Eabc", "ab\u200Dc", "a\u0000b", "x".repeat(PackSupport.ADDRESS_MAX + 1))) {
            assertNull(bad, PackSupport.address(bad))
        }
        assertEquals(PackSupport.ADDRESS_MAX, PackSupport.address("x".repeat(PackSupport.ADDRESS_MAX))!!.length)
    }

    @Test
    fun entriesAreCheckedWhole() {
        // Names: control and direction marks dropped, cut to the limit.
        assertEquals("WeChat", PackSupport.clean(null, Entry(Kind.ADDRESS, "\u202EWe\u0000Chat", "T1"))!!.label)
        assertEquals(PackSupport.LABEL_MAX, PackSupport.clean(null, Entry(Kind.ADDRESS, "n".repeat(500), "T1"))!!.label.length)
        assertNull(PackSupport.clean(null, Entry(Kind.ADDRESS, "  ", "T1")))
        // Pages: https only.
        assertEquals("https://example.org/a", PackSupport.clean(null, Entry(Kind.PAGE, "x", "https://example.org/a"))!!.value)
        for (bad in listOf("javascript:alert(1)", "http://example.org", "intent://x#Intent;end", "file:///sdcard/x",
            "content://x/y", "https://", "HTTPS://example.org\nhttps://evil", "data:text/html,x")) {
            assertNull(bad, PackSupport.clean(null, Entry(Kind.PAGE, "x", bad)))
        }
        // Payment codes: our own ids only (never a path), and only while the picture is here.
        val id = "q" + "a".repeat(40)
        assertEquals(id, PackSupport.clean(null, Entry(Kind.CODE, "x", id))!!.value)
        for (bad in listOf("../../etc/passwd", "q" + "a".repeat(39), "Q" + "a".repeat(40), id + ".png", "/data/x")) {
            assertNull(bad, PackSupport.clean(null, Entry(Kind.CODE, "x", bad)))
        }
        assertNull(PackSupport.clean(ctx, Entry(Kind.CODE, "x", id)))
        PackSupport.codeFile(ctx, id).apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
        assertEquals(id, PackSupport.clean(ctx, Entry(Kind.CODE, "x", id))!!.value)
        // Codes kept as text: one line (spaces allowed), within the limit, no file needed.
        assertEquals("https://qr.alipay.com/abc", PackSupport.clean(ctx, Entry(Kind.QR, "Alipay", " https://qr.alipay.com/abc "))!!.value)
        assertEquals("00020101 Fulano de Tal", PackSupport.clean(null, Entry(Kind.QR, "Pix", "00020101 Fulano de Tal"))!!.value)
        for (bad in listOf("", "  ", "a\nb", "a\tb", "‮abc", "a​b", "x".repeat(1025))) {
            assertNull(bad, PackSupport.clean(null, Entry(Kind.QR, "x", bad)))
        }
    }

    /** A records file written by hand (or by an older, buggy HomeTint) can't put anything unchecked into a pack. */
    @Test
    fun storedRecordsAreCheckedAgain() {
        val sup = JSONArray()
            .put(JSONObject().put("k", "page").put("l", "Bad").put("v", "javascript:alert(1)"))
            .put(JSONObject().put("k", "address").put("l", "\u202EUSDT").put("v", "T1"))
            .put(JSONObject().put("k", "code").put("l", "Code").put("v", "../../shared_prefs/ui.xml"))
            .put(JSONObject().put("k", "shell").put("l", "x").put("v", "rm -rf /"))
            .apply { repeat(20) { put(JSONObject().put("k", "address").put("l", "A$it").put("v", "T$it")) } }
        val pack = JSONObject().put("pkg", IconPackExport.PACKAGE_PREFIX + "p01").put("name", "Pack")
            .put("req", "a@b.c\r\nBcc: z@z.z").put("home", "http://plain.example").put("sup", sup)
        val evil = JSONObject().put("pkg", "com.android.settings").put("name", "Settings")
        File(ctx.filesDir, "icon_packs.json").writeText(JSONObject().put("packs", JSONArray().put(pack).put(evil)).toString())
        val records = IconPackExport.records(ctx)
        assertEquals(listOf(IconPackExport.PACKAGE_PREFIX + "p01"), records.map { it.pkg })
        val r = records.single()
        assertNull(r.request)
        assertNull(r.homepage)
        assertEquals(Entry(Kind.ADDRESS, "USDT", "T1"), r.support.first())
        assertEquals(PackSupport.MAX_ENTRIES, r.support.size)
        assert(r.support.all { it.kind == Kind.ADDRESS })
    }

    /** A code kept as text survives the records file, in its place; a bad one does not. */
    @Test
    fun qrEntriesAreKept() {
        val sup = JSONArray()
            .put(JSONObject().put("k", "qr").put("l", "WeChat").put("v", "wxp://f2f0abc"))
            .put(JSONObject().put("k", "qr").put("l", "Bad").put("v", "two\nlines"))
            .put(JSONObject().put("k", "page").put("l", "Ko-fi").put("v", "https://ko-fi.com/x"))
        val pack = JSONObject().put("pkg", IconPackExport.PACKAGE_PREFIX + "p02").put("name", "Pack").put("sup", sup)
        File(ctx.filesDir, "icon_packs.json").writeText(JSONObject().put("packs", JSONArray().put(pack)).toString())
        assertEquals(listOf(Entry(Kind.QR, "WeChat", "wxp://f2f0abc"), Entry(Kind.PAGE, "Ko-fi", "https://ko-fi.com/x")),
            IconPackExport.records(ctx).single().support)
        assertEquals(Kind.QR, Kind.of("qr"))
    }
}
