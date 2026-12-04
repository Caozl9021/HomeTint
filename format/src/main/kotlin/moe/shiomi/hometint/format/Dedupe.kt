// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

/**
 * Aliases for a library being written (docs/LIBRARY_FORMAT.md §4.3): an app whose icons (Monet and colour, as many as it
 * has) are all the same as an earlier app's is written as an alias of that app instead of a second copy of its files.
 * One rule for every writer: the app's export and the library tool (libtools) both use it.
 */
object Dedupe {
    /** Bytes the aliases may take in the info file, leaving room for the rest of it. */
    const val INFO_BUDGET = LibraryZip.MAX_INFO_BYTES - (64 shl 10)

    /** One picture of the library: its path in the zip, whether it is a colour icon, its content (the same picture, the same key). */
    data class Picture(val path: String, val color: Boolean, val key: String)

    /** The app [p] is for as readers find it from its path in the package-folder layout ([LibraryZip.target]); null for any other. */
    fun appOf(p: Picture): String? =
        LibraryZip.target(LibraryZip.Item(p.path, p.path, if (p.color) LibraryZip.Kind.COLOR else LibraryZip.Kind.MONO))

    /**
     * The aliases for [pictures]: app -> the first app (in [pictures]' order) with exactly the same icons. An alias uses
     * all of its app's icons, so only apps alike in every icon qualify. [fixed]: apps that keep their own files whatever
     * they hold (an alias already names them, and aliases don't chain). Aliases stop where they would take more than
     * [budget] bytes of the info file (compact JSON): the remaining apps keep their own files.
     */
    fun aliases(pictures: List<Picture>, fixed: Set<String> = emptySet(), budget: Int = INFO_BUDGET): Map<String, String> {
        val icons = LinkedHashMap<String, Array<String?>>() // app -> [Monet key, colour key]
        for (p in pictures) {
            val app = appOf(p) ?: continue
            icons.getOrPut(app) { arrayOfNulls(2) }[if (p.color) 1 else 0] = p.key
        }
        val first = HashMap<String, String>() // the same icons -> the first app with them
        val aliases = java.util.TreeMap<String, String>()
        var left = budget
        for ((app, keys) in icons) {
            val key = keys[0] + "|" + keys[1]
            val of = first.putIfAbsent(key, app) ?: continue
            if (app in fixed) continue
            // ("app":"of", in the compact JSON's UTF-8.)
            left -= app.toByteArray().size + of.toByteArray().size + 6
            if (left < 0) break
            aliases[app] = of
        }
        return aliases
    }

    /** [pictures] without those of the apps [aliases] replaces. */
    fun kept(pictures: List<Picture>, aliases: Map<String, String>): List<Picture> =
        if (aliases.isEmpty()) pictures else pictures.filter { p -> appOf(p).let { it == null || it !in aliases } }
}
