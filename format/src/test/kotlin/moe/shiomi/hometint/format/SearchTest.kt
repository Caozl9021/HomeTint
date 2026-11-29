// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private fun finds(query: String, vararg fields: String?) = Search.matches(Search.terms(query), Search.haystack(fields.asList()))

    @Test
    fun wordsAreFoundAnywhereEveryOneOfThem() {
        assertTrue(finds("aurora", "Aurora Icons", "汐見未央"))
        assertTrue(finds("ICONS aur", "Aurora Icons"))
        assertTrue(finds("aur 汐見", "Aurora Icons", "汐見未央"))
        assertFalse(finds("aurora basalt", "Aurora Icons"))
        assertTrue(finds("图标", "测试图标库"))
        assertTrue(finds("@alice", "Aurora", "@alice"))
    }

    @Test
    fun widthCaseAndCompatibilityFormsFold() {
        assertTrue(finds("ＡＵＲＯＲＡ", "aurora"))
        assertTrue(finds("aurora", "ＡＵＲＯＲＡ"))
        assertTrue(finds("ｱｲｺﾝ", "アイコン"))
        assertTrue(finds("ﬁre", "Fire"))
    }

    @Test
    fun aWordNeverSpansTwoFields() {
        assertFalse(finds("cd", "abc", "def"))
        assertTrue(finds("c d", "abc", "def"))
    }

    @Test
    fun patternAndQueryCharactersAreJustText() {
        // Regular expressions, wildcards, SQL and markup are looked for literally (and never throw).
        for (q in listOf(".*", "(a+)+$", "[", "\\", "%", "_", "*", "?", "' OR '1'='1", "\" OR 1=1 --", "'; DROP TABLE libraries; --",
            "<script>alert(1)</script>", "\${jndi:ldap://x/a}", "{{7*7}}", "../../etc/passwd", "%00", "a|b")) {
            assertFalse(q, finds(q, "Aurora Icons", "A library of icons"))
        }
        assertTrue(finds(".*", "a.*b"))
        assertTrue(finds("(a+)+$", "x(a+)+\$y"))
        assertTrue(finds("<b>", "a <b> tag"))
    }

    @Test
    fun invisibleCharactersNeitherHideNorFakeAMatch() {
        // A right-to-left override or zero-width space inside a name doesn't hide it.
        assertTrue(finds("aurora", "Au‮rora"))
        assertTrue(finds("aurora", "Au​rora"))
        // Nor inside the query.
        assertTrue(finds("au​rora", "Aurora"))
        assertTrue(finds("au⁦rora", "Aurora"))
        // A query of nothing but invisible or control characters looks for nothing (and finds nothing to show).
        assertEquals(emptyList<String>(), Search.terms("​‮\u0000\u001B\t \n"))
        assertFalse(Search.matches(listOf("\u0000"), Search.haystack(listOf("a\u0000b"))))
    }

    @Test
    fun longQueriesAreCut() {
        val terms = Search.terms("a".repeat(100_000))
        assertEquals(1, terms.size)
        assertEquals(Search.MAX_QUERY, terms[0].length)
        assertEquals(Search.MAX_TERMS, Search.terms((1..50).joinToString(" ") { "w$it" }).size)
        // Cut on whole code points (no half of a surrogate pair).
        val emoji = Search.terms("😀".repeat(200))
        assertEquals(Search.MAX_QUERY, emoji[0].codePointCount(0, emoji[0].length))
    }

    @Test
    fun nothingToLookFor() {
        assertEquals(emptyList<String>(), Search.terms(null))
        assertEquals(emptyList<String>(), Search.terms("   "))
        assertEquals("", Search.haystack(listOf(null)))
    }
}
