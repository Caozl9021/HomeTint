// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One list of languages everywhere: the app's string folders (tools/strings_gen.py), locales_config.xml (the system's
 * per-app language list), Settings › Language, and the localeFilters of the app and the icon pack template (which keep
 * the libraries' own translations for exactly these languages).
 */
class LanguagesTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "iconpack").isDirectory }

    /** "values-zh-rCN" -> "zh-CN", "values-in" -> "in", "values" -> "en-US". */
    private fun tagOf(folder: String): String {
        val q = folder.removePrefix("values").removePrefix("-")
        if (q.isEmpty()) return "en-US"
        val parts = q.split("-r")
        val language = parts[0]
        return if (parts.size > 1) "$language-${parts[1]}" else language
    }

    private fun stringFolders(res: String) = File(root, res).listFiles().orEmpty()
        .filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }.map { it.name }.toSet()

    @Test
    fun everyListHasTheSameLanguages() {
        val config = Regex("""android:name="([^"]+)"""").findAll(File(root, "app/src/main/res/xml/locales_config.xml").readText())
            .map { it.groupValues[1] }.toList()
        assertEquals(config, LANGUAGES.map { it.first })
        val folders = stringFolders("app/src/main/res")
        assertEquals(config.toSet(), folders.map(::tagOf).toSet())
        assertEquals(folders, stringFolders("app/src/online/res"))
        for (gradle in listOf("app/build.gradle.kts", "iconpack/build.gradle.kts")) {
            val text = File(root, gradle).readText()
            val filters = Regex("""localeFilters \+= listOf\(([^)]*)\)""").find(text)!!.groupValues[1]
                .split(',').map { it.trim().trim('"') }.filter { it.isNotEmpty() }.toSet()
            val qualifiers = folders.map { it.removePrefix("values").removePrefix("-").ifEmpty { "en" } }.toSet()
            assertEquals(gradle, qualifiers, filters)
        }
        // The icon pack template has every language too (its page is translated with the app's text).
        assertTrue(stringFolders("iconpack/src/main/res").containsAll(folders - "values-en-rGB"))
    }
}
