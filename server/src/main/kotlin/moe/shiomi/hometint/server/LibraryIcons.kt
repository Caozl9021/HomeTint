// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import moe.shiomi.hometint.format.LibraryZip
import java.io.File

/**
 * Every icon of a library, read from its kept zip when a page asks (nothing is unpacked or kept besides it, so libraries
 * uploaded before this show all their icons too). The list is the app's import preview's: Monet icons, then colour
 * icons, each as the zip orders them, an app sharing another's icon through an alias listed with that icon again.
 * Images are the entries the upload check takes ([Validator.usable], the same size cap as the catalog's previews).
 */
internal class LibraryIcons(private val files: File, private val max: Int = 32) {
    /** One icon shown: "mono" or "color", the image it shows ([Index.images]) and the app it is for (null: none named). */
    class Cell(val kind: String, val image: Int, val app: String?)

    /** A zip's images ([LibraryZip.Item]s, each served once) and the icons shown with them, Monet first. */
    class Index(val images: List<LibraryZip.Item>, val cells: List<Cell>)

    // (A few libraries' lists, the latest used kept: a page asks for one list and then each of its images.)
    private val cache = object : LinkedHashMap<String, Index>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Index>) = size > max
    }

    /** The icons of the zip named [sha] (its SHA-256); null when it isn't kept or can't be read. */
    fun index(sha: String): Index? {
        synchronized(cache) { cache[sha]?.let { return it } }
        val built = runCatching { build(File(files, "$sha.zip")) }.getOrNull() ?: return null
        synchronized(cache) { cache[sha] = built }
        return built
    }

    /** Image [n] of the zip named [sha]: its type and bytes; null when there is none. */
    fun image(sha: String, n: Int): Pair<String, ByteArray>? {
        val item = index(sha)?.images?.getOrNull(n) ?: return null
        val file = File(files, "$sha.zip")
        if (!file.isFile) return null
        return runCatching {
            LibraryZip.open(file).use { z ->
                val e = z.getEntry(item.raw) ?: return null
                val bytes = z.getInputStream(e).use { LibraryZip.readLimited(it, Validator.MAX_PREVIEW_BYTES) } ?: return null
                (if (item.path.lowercase().endsWith(".webp")) "image/webp" else "image/png") to bytes
            }
        }.getOrNull()
    }

    private fun build(file: File): Index? {
        if (!file.isFile) return null
        LibraryZip.open(file).use { z ->
            val scan = LibraryZip.scan(z, Validator.usable(z))
            val mono = scan.items.filter { it.kind == LibraryZip.Kind.MONO }
            val color = scan.items.filter { it.kind == LibraryZip.Kind.COLOR }
            val images = mono + color
            val at = images.withIndex().associate { (i, item) -> item.raw to i }
            val aliased = LibraryZip.aliased(scan)
            fun cells(kind: LibraryZip.Kind, own: List<LibraryZip.Item>, name: String) =
                own.map { Cell(name, at.getValue(it.raw), LibraryZip.appOf(it)) } +
                    aliased.filter { it.second.kind == kind }.mapNotNull { (app, item) -> at[item.raw]?.let { Cell(name, it, app) } }
            return Index(images, cells(LibraryZip.Kind.MONO, mono, "mono") + cells(LibraryZip.Kind.COLOR, color, "color"))
        }
    }
}
