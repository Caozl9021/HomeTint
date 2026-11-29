// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import java.text.Normalizer
import java.util.Locale

/**
 * Searching text that came from outside (community catalogs, libraries). A query is only ever compared as plain text:
 * never turned into a regular expression, a pattern, a URL or a query for a server, so nothing typed or received can
 * run, match everything, or take long whatever it holds. Both sides are folded the same way: NFKC (full-width and
 * half-width forms, compatibility characters), lower case in the root locale, control characters and the invisible
 * ones that reorder or hide text (bidirectional overrides, zero-width spaces) dropped, so they can neither hide a match
 * nor fake one. Every word of the query has to be found; a word never spans two fields. Plain functions, unit-tested.
 */
object Search {
    /** The longest query looked at, in code points (the rest is ignored). */
    const val MAX_QUERY = 100

    /** The most words looked at. */
    const val MAX_TERMS = 8

    /** [s] folded for comparing: NFKC, lower case (root locale), white space as single spaces, invisible characters gone. */
    fun fold(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        val n = Normalizer.normalize(s, Normalizer.Form.NFKC)
        val out = StringBuilder(n.length)
        var i = 0
        while (i < n.length) {
            val cp = n.codePointAt(i)
            i += Character.charCount(cp)
            when {
                Character.isWhitespace(cp) || Character.isSpaceChar(cp) -> if (out.isNotEmpty() && out[out.length - 1] != ' ') out.append(' ')
                Character.isISOControl(cp) || Safe.hidden(cp) || Character.getType(cp) == Character.FORMAT.toInt() -> Unit
                else -> out.appendCodePoint(cp)
            }
        }
        return out.toString().trim().lowercase(Locale.ROOT)
    }

    /** The words of [query], folded; empty when there is nothing to look for. */
    fun terms(query: String?): List<String> {
        if (query.isNullOrEmpty()) return emptyList()
        val q = if (query.codePointCount(0, query.length) <= MAX_QUERY) query else query.substring(0, query.offsetByCodePoints(0, MAX_QUERY))
        return fold(q).split(' ').filter { it.isNotEmpty() }.distinct().take(MAX_TERMS)
    }

    /** What [matches] looks in: [fields] folded, one per line (a word, which has no line break, stays in one field). */
    fun haystack(fields: Iterable<String?>): String = fields.joinToString("\n") { fold(it) }

    /** Every word in [terms] is somewhere in [haystack]. */
    fun matches(terms: List<String>, haystack: String): Boolean = terms.all { haystack.contains(it) }
}
