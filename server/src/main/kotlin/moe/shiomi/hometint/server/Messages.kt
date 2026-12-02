// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import moe.shiomi.hometint.format.Json

/**
 * The server's own page text (sign-in, privacy) in the languages HomeTint has: messages.json, written with the app's
 * text by tools/strings_gen.py. [pick] chooses one from the browser's Accept-Language (weights honoured, at most
 * [MAX_TAGS] tags looked at), US English when nothing matches; [text] is plain text, which the pages escape.
 */
class Messages(
    private val languages: Map<String, Map<String, String>>,
    private val plurals: Map<String, Map<String, Map<String, String>>> = emptyMap(),
) {
    /** The language tags there is text for ("en", "zh-TW", "pt-BR", …). */
    val tags: Set<String> get() = languages.keys

    fun pick(acceptLanguage: String?): String {
        val header = acceptLanguage.orEmpty().take(MAX_HEADER)
        val asked = header.split(',').take(MAX_TAGS).mapIndexedNotNull { i, part ->
            val pieces = part.split(';').map { it.trim() }
            val tag = pieces[0].lowercase()
            if (tag.isEmpty() || tag.length > 35 || !tag.all { it.isLetterOrDigit() || it == '-' || it == '*' }) return@mapIndexedNotNull null
            // (A weight that isn't a number makes the entry malformed: it is left out.)
            val weight = pieces.drop(1).firstOrNull { it.startsWith("q=") }?.removePrefix("q=")
            val q = if (weight == null) 1.0 else weight.toDoubleOrNull() ?: return@mapIndexedNotNull null
            if (q <= 0.0 || q.isNaN()) null else Triple(tag, q, i)
        }.sortedWith(compareByDescending<Triple<String, Double, Int>> { it.second }.thenBy { it.third })
        for ((tag, _, _) in asked) match(tag)?.let { return it }
        return DEFAULT
    }

    /** The language HomeTint has for one asked [tag] (lower case), or null. */
    private fun match(tag: String): String? {
        if (tag == "*") return DEFAULT
        languages.keys.firstOrNull { it.lowercase() == tag }?.let { return it }
        val parts = tag.split('-')
        val language = if (parts[0] == "in") "id" else parts[0]
        if (language == "zh") {
            val rest = parts.drop(1).toSet()
            // (The script decides before the region: Simplified Chinese set up in Taiwan or Hong Kong, "zh-Hans-TW", is
            // still Simplified.)
            return when {
                "hans" in rest -> "zh-CN"
                "hk" in rest || "mo" in rest -> "zh-HK"
                "hant" in rest || "tw" in rest -> "zh-TW"
                else -> "zh-CN"
            }.takeIf { it in languages }
        }
        if (language == "en") return DEFAULT
        return languages.keys.firstOrNull { it.substringBefore('-').lowercase() == language }
    }

    /** [key]'s text in [language] (English when missing there), "%1$s" … filled with [args]. */
    fun text(language: String, key: String, vararg args: String): String {
        var t = languages[language]?.get(key) ?: languages[DEFAULT]?.get(key) ?: key
        args.forEachIndexed { i, a -> t = t.replace("%${i + 1}\$s", a) }
        // (Texts written with a plain "%s", as Android takes them too: filled in order.)
        var next = 0
        while (next < args.size) {
            val at = t.indexOf("%s")
            if (at < 0) break
            t = t.substring(0, at) + args[next++] + t.substring(at + 2)
        }
        return t
    }

    /** [key]'s text for [n] in [language] (the CLDR form Android uses there; "%d" filled), English when missing. */
    fun plural(language: String, key: String, n: Long): String {
        val forms = plurals[language]?.get(key) ?: plurals[DEFAULT]?.get(key) ?: return n.toString()
        val text = forms[quantity(language, n)] ?: forms["other"] ?: return n.toString()
        return text.replace("%d", n.toString())
    }

    companion object {
        const val DEFAULT = "en"

        /** The CLDR plural category of whole number [n] in [language], for the languages HomeTint has. */
        fun quantity(language: String, n: Long): String {
            val m10 = n % 10
            val m100 = n % 100
            return when (language.substringBefore('-')) {
                "zh", "ja", "ko", "vi", "id" -> "other"
                "fr", "pt" -> if (n == 0L || n == 1L) "one" else if (n != 0L && n % 1_000_000 == 0L) "many" else "other"
                "es" -> if (n == 1L) "one" else if (n != 0L && n % 1_000_000 == 0L) "many" else "other"
                "ru" -> when {
                    m10 == 1L && m100 != 11L -> "one"
                    m10 in 2..4 && m100 !in 12..14 -> "few"
                    else -> "many"
                }
                "ar" -> when {
                    n == 0L -> "zero"
                    n == 1L -> "one"
                    n == 2L -> "two"
                    m100 in 3..10 -> "few"
                    m100 in 11..99 -> "many"
                    else -> "other"
                }
                else -> if (n == 1L) "one" else "other"
            }
        }
        private const val MAX_HEADER = 512
        private const val MAX_TAGS = 16

        /** Languages written right to left. */
        val RTL = setOf("ar")

        /** messages.json from the server's resources (empty when it is missing: every page falls back to its key). */
        fun load(): Messages {
            val raw = Messages::class.java.classLoader.getResourceAsStream("messages.json")?.use { it.readBytes() }
                ?: return Messages(emptyMap())
            val o = Json.obj(raw) ?: return Messages(emptyMap())
            val languages = o["languages"] as? Map<*, *> ?: return Messages(emptyMap())
            fun texts(v: Any?): Map<String, String>? = (v as? Map<*, *>)?.entries?.mapNotNull { (key, text) ->
                if (key is String && text is String) key to text else null
            }?.toMap()
            return Messages(
                languages.entries.mapNotNull { (k, v) -> (k as? String)?.let { tag -> texts(v)?.let { tag to it } } }.toMap(),
                (o["plurals"] as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) ->
                    val tag = k as? String ?: return@mapNotNull null
                    tag to (v as? Map<*, *>).orEmpty().entries.mapNotNull { (key, forms) -> (key as? String)?.let { name -> texts(forms)?.let { name to it } } }.toMap()
                }.toMap(),
            )
        }
    }
}
