// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import moe.shiomi.hometint.format.ImageHeader
import moe.shiomi.hometint.format.LibraryInfo
import moe.shiomi.hometint.format.LibraryZip
import moe.shiomi.hometint.format.Safe
import java.io.File
import java.io.IOException

/** An upload that is refused; [code] is what the API returns (docs/COMMUNITY.md §4). */
class Rejected(val code: String, val status: Int = 400) : Exception(code)

/**
 * What an accepted upload holds. [previews]: (file extension, bytes), cover first; [kinds] says what each one is:
 * "cover", "color" (a colour icon) or "mono" (a Monet icon: a white glyph on transparency, to be drawn in colours).
 */
class Checked(val info: LibraryInfo, val mono: Int, val color: Int, val previews: List<Pair<String, ByteArray>>, val kinds: List<String> = emptyList())

/**
 * Checks an uploaded zip with the same code the app imports with (":format"): entries outside the archive, names,
 * sizes and image headers. On top, a community library must be format 2 with a name and a license, and hold at least
 * one icon. Nothing is decoded or run; the zip is kept byte for byte, and every app checks it again when importing.
 */
object Validator {
    private const val MAX_PREVIEW_BYTES = 512 shl 10
    private const val MAX_PREVIEWS = 4
    /** Sum of the sizes the entries declare (a zip bomb declares, or turns out, much larger than its file). */
    private const val MAX_UNPACKED = 512L shl 20

    fun check(file: File): Checked {
        val zip = try {
            LibraryZip.open(file)
        } catch (e: Safe.UnsafeZipException) {
            throw Rejected("unsafe_paths")
        } catch (e: IOException) {
            throw Rejected("not_a_zip")
        }
        zip.use { z ->
            if (z.entries().asSequence().sumOf { it.size.coerceAtLeast(0) } > MAX_UNPACKED) throw Rejected("too_large", 413)
            val scan = try {
                LibraryZip.scan(z) { e -> runCatching { z.getInputStream(e).use(ImageHeader::usable) }.getOrDefault(false) }
            } catch (e: Safe.UnsafeZipException) {
                throw Rejected("unsafe_paths")
            }
            val info = scan.info
            if (info.format < 2 || info.broken) throw Rejected("no_info")
            if (info.name == null) throw Rejected("no_name")
            if (info.license.isEmpty()) throw Rejected("no_license")
            // (Apps sharing another's icons through aliases count as icons too, as the app counts them.)
            val aliased = LibraryZip.aliased(scan)
            val mono = scan.items.count { it.kind == LibraryZip.Kind.MONO } + aliased.count { it.second.kind == LibraryZip.Kind.MONO }
            val color = scan.items.count { it.kind == LibraryZip.Kind.COLOR } + aliased.count { it.second.kind == LibraryZip.Kind.COLOR }
            if (mono + color == 0) throw Rejected("no_icons")
            // Previews for the catalog: the cover, else the first colour icons, then Monet icons (the app's own order).
            val order = scan.items.filter { it.kind == LibraryZip.Kind.COVER } +
                scan.items.filter { it.kind == LibraryZip.Kind.COLOR } + scan.items.filter { it.kind == LibraryZip.Kind.MONO }
            val previews = ArrayList<Pair<String, ByteArray>>()
            val kinds = ArrayList<String>()
            for (item in order) {
                if (previews.size >= (if (item.kind == LibraryZip.Kind.COVER) 1 else MAX_PREVIEWS)) break
                val bytes = z.getInputStream(z.getEntry(item.raw)).use { LibraryZip.readLimited(it, MAX_PREVIEW_BYTES) } ?: continue
                previews += item.path.substringAfterLast('.').lowercase() to bytes
                kinds += when (item.kind) {
                    LibraryZip.Kind.COVER -> "cover"
                    LibraryZip.Kind.MONO -> "mono"
                    else -> "color"
                }
                if (item.kind == LibraryZip.Kind.COVER) break
            }
            return Checked(info, mono, color, previews, kinds)
        }
    }
}
