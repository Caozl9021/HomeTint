// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.format

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeTest {
    @Test
    fun targetsArePlainNames() {
        assertEquals("com.tencent.mm", Safe.target("com.tencent.mm"))
        assertEquals("com.a/com.a.Main", Safe.target("com.a/com.a.Main"))
        assertEquals("com.a/com.a.Main", Safe.target("com.a/.Main"))
        assertEquals("com.a/com.a.Outer\$Inner", Safe.target("com.a/com.a.Outer\$Inner"))
        // Anything that could say more than one target, or a path.
        assertNull(Safe.target("com.a\ncom.b = file:i00"))
        assertNull(Safe.target("com.a=b"))
        assertNull(Safe.target("com.a/com.b/c"))
        assertNull(Safe.target("com.a/../x"))
        assertNull(Safe.target("single"))
        assertNull(Safe.target("com.1bad"))
        assertNull(Safe.target("com.a/Main"))
        assertNull(Safe.target(" com.a"))
        assertNull(Safe.target(null))
    }

    @Test
    fun textLosesControlAndHiddenCharacters() {
        assertEquals("abc", Safe.text("a\u0000b‮c", 80))
        assertEquals("a b", Safe.text("a\n\nb", 80))
        assertEquals("a\nb", Safe.text("a\r\nb", 80, multiline = true))
        assertEquals("a\n\nb", Safe.text("a\n\n\n\n\nb", 80, multiline = true))
        assertEquals("a b", Safe.text("  a \t  b  ", 80))
        assertEquals("ab", Safe.text("a​b﻿", 80))
        assertEquals("😀😀", Safe.text("😀😀😀", 2))
        assertEquals("", Safe.text(null, 80))
        // Joiners stay in text (emoji sequences, Persian); an invisible operator goes.
        assertEquals("👩‍💻 می‌خواهم", Safe.text("👩‍💻 می‌خواهم⁢", 80))
        assertNull(Safe.zipPath("a‍b.png"))
    }

    @Test
    fun onlyPlainHttpsLinks() {
        assertEquals("https://example.com/icons?x=1", Safe.https(" https://example.com/icons?x=1 "))
        assertEquals("https://a-b.example.org:8443/p", Safe.https("https://a-b.example.org:8443/p"))
        assertNull(Safe.https("http://example.com"))
        assertNull(Safe.https("javascript:alert(1)"))
        assertNull(Safe.https("https://user:pw@example.com"))
        assertNull(Safe.https("https://example.com/a b"))
        assertNull(Safe.https("https://exa‮mple.com"))
        assertNull(Safe.https("https://localhost"))
        assertNull(Safe.https("https://"))
        assertNull(Safe.https("https://" + "a".repeat(300) + ".com"))
    }

    @Test
    fun languageTags() {
        assertEquals("zh-CN", Safe.languageTag("zh_cn"))
        assertEquals("zh-Hant-HK", Safe.languageTag("ZH-hant-hk"))
        assertEquals("en", Safe.languageTag("EN"))
        assertNull(Safe.languageTag("english"))
        // (Surrounding blanks are trimmed; a break inside is refused.)
        assertEquals("zh-CN", Safe.languageTag(" zh-CN\n"))
        assertNull(Safe.languageTag("zh\nCN"))
        assertNull(Safe.languageTag(""))
    }

    @Test
    fun bestLanguage() {
        val tags = listOf("en", "zh-CN", "zh-TW", "ja")
        assertEquals("zh-TW", Safe.pickLanguage(tags, Locale.forLanguageTag("zh-HK")))
        assertEquals("zh-CN", Safe.pickLanguage(tags, Locale.forLanguageTag("zh-SG")))
        assertEquals("zh-TW", Safe.pickLanguage(tags, Locale.forLanguageTag("zh-Hant")))
        assertEquals("en", Safe.pickLanguage(tags, Locale.forLanguageTag("en-GB")))
        assertEquals("ja", Safe.pickLanguage(tags, Locale.JAPAN))
        assertNull(Safe.pickLanguage(tags, Locale.forLanguageTag("fr")))
        assertEquals("en-GB", Safe.pickLanguage(listOf("en", "en-GB"), Locale.UK))
    }

    @Test
    fun zipPaths() {
        assertEquals("com.a/icon.png", Safe.zipPath("com.a/icon.png"))
        assertNull(Safe.zipPath("../evil.png"))
        assertNull(Safe.zipPath("a/../../evil.png"))
        assertNull(Safe.zipPath("/abs.png"))
        assertNull(Safe.zipPath("a//b.png"))
        assertNull(Safe.zipPath("a\\b.png"))
        assertNull(Safe.zipPath("a/\u0001.png"))
        assertNull(Safe.zipPath("a" + "b".repeat(240)))
    }

    @Test
    fun entriesOutsideTheArchive() {
        assertTrue(Safe.escapes("../evil.png"))
        assertTrue(Safe.escapes("a/../../evil.png"))
        assertTrue(Safe.escapes("/abs.png"))
        assertTrue(Safe.escapes("..\\evil.png"))
        assertTrue(Safe.escapes("\\abs.png"))
        assertFalse(Safe.escapes("com.a/icon.png"))
        assertFalse(Safe.escapes("icons/a..b.png"))
        assertFalse(Safe.escapes("..png"))
        assertTrue(Safe.zipError(java.util.zip.ZipException("Invalid zip entry path: ../x")) is Safe.UnsafeZipException)
        assertFalse(Safe.zipError(java.util.zip.ZipException("zip END header not found")) is Safe.UnsafeZipException)
    }
}
