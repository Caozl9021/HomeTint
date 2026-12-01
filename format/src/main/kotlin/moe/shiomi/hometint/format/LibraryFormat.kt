// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** A name and description in one language (a library's "translations"). */
data class LocalText(val name: String? = null, val description: String? = null)

/** Text limits of a library's info, the same wherever it is read (docs/LIBRARY_FORMAT.md §4.1). */
object Limits {
    const val NAME_MAX = 80
    const val AUTHOR_MAX = 80
    const val DESCRIPTION_MAX = 500
    const val VERSION_MAX = 20
    const val LICENSE_MAX = 80
    const val LANGUAGES_MAX = 40
}

/**
 * A library's info file (hometint-library.json, docs/LIBRARY_FORMAT.md §4) as read: every value checked and cleaned,
 * an invalid one left out on its own, unknown fields ignored. [shape] is the id ("keep" / "system").
 */
data class LibraryInfo(
    val format: Int,
    val name: String?,
    /** The library's own id: a newer version carries the same one (§4.4). */
    val id: String? = null,
    val author: String = "",
    val description: String = "",
    val version: String = "",
    val license: String = "",
    val homepage: String? = null,
    val shape: String = "keep",
    val translations: Map<String, LocalText> = emptyMap(),
    /** App -> the app whose folder it uses ("aliases"). */
    val aliases: Map<String, String> = emptyMap(),
    /** The zip has an info file that is not valid JSON: read as format 2 anyway, and the preview says so. */
    val broken: Boolean = false,
) {
    companion object {
        /** A zip without an info file (the older layout: Monet icons only). */
        val PLAIN = LibraryInfo(0, null)

        /** An info file that could not be read. */
        val BROKEN = LibraryInfo(2, null, broken = true)

        /** [bytes] read as an info file; null if it is not a JSON object. */
        fun parse(bytes: ByteArray): LibraryInfo? = Json.obj(bytes)?.let(::from)

        fun from(o: Map<String, Any?>): LibraryInfo {
            fun text(key: String, max: Int, multiline: Boolean = false) = Safe.text(o.str(key), max, multiline)
            val aliases = LinkedHashMap<String, String>()
            o.obj("aliases")?.let { m ->
                for ((key, value) in m) {
                    if (aliases.size >= LibraryZip.MAX_ALIASES) break
                    val alias = Safe.target(key) ?: continue
                    val of = Safe.target(value as? String) ?: continue
                    if (of != alias) aliases.putIfAbsent(alias, of)
                }
            }
            return LibraryInfo(
                format = o.int("format", 1),
                name = text("name", Limits.NAME_MAX).ifEmpty { null },
                id = Safe.libraryId(o.str("id")),
                author = text("author", Limits.AUTHOR_MAX),
                description = text("description", Limits.DESCRIPTION_MAX, multiline = true),
                version = text("version", Limits.VERSION_MAX),
                license = text("license", Limits.LICENSE_MAX),
                homepage = Safe.https(o.str("homepage")),
                shape = if (o.str("shape") == "system") "system" else "keep",
                translations = translations(o.obj("translations")),
                aliases = aliases,
            )
        }

        /** "translations": valid language tags, cleaned non-empty text, at most [Limits.LANGUAGES_MAX] languages. */
        fun translations(o: Map<String, Any?>?, name: String = "name", description: String = "description"): Map<String, LocalText> {
            if (o == null) return emptyMap()
            val out = LinkedHashMap<String, LocalText>()
            for ((key, value) in o) {
                if (out.size >= Limits.LANGUAGES_MAX) break
                val tag = Safe.languageTag(key) ?: continue
                val e = value.asObject() ?: continue
                val n = Safe.text(e.str(name), Limits.NAME_MAX).ifEmpty { null }
                val d = Safe.text(e.str(description), Limits.DESCRIPTION_MAX, multiline = true).ifEmpty { null }
                if (n != null || d != null) out.putIfAbsent(tag, LocalText(n, d))
            }
            return out
        }
    }
}

/**
 * Library versions (docs/LIBRARY_FORMAT.md §4.4): the leading numbers are compared one by one ("1.10" is newer than
 * "1.9", "2" equals "2.0"); with the same numbers, one without a suffix is newer than one with ("1.2" > "1.2-beta"), two
 * suffixes compare as text. A leading "v" is ignored.
 */
object Versions {
    private val LEADING = Regex("^[vV]?(\\d{1,18}(?:\\.\\d{1,18})*)(.*)$")

    /** Negative when [a] is older than [b], 0 when the same, positive when newer; null when either has no numbers. */
    fun compare(a: String, b: String): Int? {
        val x = LEADING.matchEntire(a.trim()) ?: return null
        val y = LEADING.matchEntire(b.trim()) ?: return null
        val nx = x.groupValues[1].split('.').map(String::toLong)
        val ny = y.groupValues[1].split('.').map(String::toLong)
        for (i in 0 until maxOf(nx.size, ny.size)) {
            val c = nx.getOrElse(i) { 0L }.compareTo(ny.getOrElse(i) { 0L })
            if (c != 0) return c
        }
        val sx = x.groupValues[2].trim()
        val sy = y.groupValues[2].trim()
        return when {
            sx == sy -> 0
            sx.isEmpty() -> 1
            sy.isEmpty() -> -1
            else -> sx.compareTo(sy).coerceIn(-1, 1)
        }
    }

    /** The version after [v] for an update the user makes: its last number plus one ("1.2" -> "1.3"); "1.1" for none. */
    fun next(v: String): String {
        val m = LEADING.matchEntire(v.trim()) ?: return if (v.isBlank()) "1.1" else v
        val nums = m.groupValues[1].split('.').toMutableList()
        nums[nums.lastIndex] = (nums.last().toLong() + 1).toString()
        return (if (v.trim().startsWith("v", ignoreCase = true)) v.trim().take(1) else "") + nums.joinToString(".")
    }
}

/**
 * The layout of a library zip (docs/LIBRARY_FORMAT.md §2) and the checks every reader applies before decoding anything:
 * entries outside the archive refuse the whole zip, other bad names are skipped, image counts and sizes are limited.
 */
object LibraryZip {
    const val INFO = "hometint-library.json"
    const val FORMAT = 2
    const val MAX_ENTRIES = 20_000
    const val MAX_ENTRY_BYTES = 2 shl 20
    /** The info file: room for an alias for every image (HomeTint writes one for each app sharing another's icons). */
    const val MAX_INFO_BYTES = 1 shl 20
    const val MAX_ALIASES = MAX_ENTRIES
    /** Images declaring a larger side are refused unread (a small file can declare an enormous picture). */
    const val MAX_IMAGE_SIDE = 4096
    const val MIN_IMAGE_SIDE = 16

    /** Widget-size variants of the redraw layout, e.g. icon_1x2.png. */
    private val SIZE_VARIANT = Regex("_\\d+x\\d+")

    enum class Kind { MONO, COLOR, COVER }

    /** One image of a library: its name in the zip ([raw], to read it), its path from the library's top, its kind. */
    data class Item(val raw: String, val path: String, val kind: Kind)

    class Scan(val base: String, val info: LibraryInfo, val items: List<Item>)

    /**
     * Reads [zip]'s layout (nothing is decoded): an entry outside the archive refuses it ([Safe.UnsafeZipException]),
     * the top folder is found, the info file read, the images classified. [usable] decides whether an image entry may
     * be used (its size and header).
     */
    fun scan(zip: ZipFile, usable: (ZipEntry) -> Boolean): Scan {
        if (zip.entries().asSequence().any { Safe.escapes(it.name) }) throw Safe.UnsafeZipException()
        val base = baseFolder(zip)
        val infoEntry = zip.getEntry(base + INFO)
        // (An info file that is there but unreadable means a format 2 library with a typo: not a plain zip.)
        val info = if (infoEntry == null) LibraryInfo.PLAIN
        else zip.getInputStream(infoEntry).use { readLimited(it, MAX_INFO_BYTES) }?.let(LibraryInfo::parse) ?: LibraryInfo.BROKEN
        val v2 = info.format >= 2
        val items = ArrayList<Item>()
        var images = 0
        for (e in zip.entries()) {
            if (e.isDirectory) continue
            // Classified by its path with "/" (zips made on Windows may use "\\"); read later by its own name.
            val path = Safe.zipPath(e.name.replace('\\', '/').removePrefix(base)) ?: continue
            val kind = kind(path, v2) ?: continue
            if (++images > MAX_ENTRIES) break
            if (e.size > MAX_ENTRY_BYTES || !usable(e)) continue
            items += Item(e.name, path, kind)
        }
        return Scan(base, info, items)
    }

    /** The app an image is for, as aliases name apps (§4.3): its package folder's file names say it; null otherwise. */
    fun target(item: Item): String? = when (item.kind) {
        Kind.COLOR -> colorTarget(item.path)
        Kind.MONO -> item.path.split('/').filter { it.isNotEmpty() }.takeIf { it.size == 2 && Safe.PACKAGE.matches(it[0]) }
            ?.let { monoTarget(item.path) }
        Kind.COVER -> null
    }

    /**
     * What [scan]'s aliases add (§4.3): for each alias whose app has images, those images again under the alias (the
     * same [Item] and the alias as its app). An alias names an app by its exact spelling; one naming an app without
     * images adds nothing.
     */
    fun aliased(scan: Scan): List<Pair<String, Item>> {
        if (scan.info.aliases.isEmpty()) return emptyList()
        val byTarget = HashMap<String, MutableList<Item>>()
        for (item in scan.items) target(item)?.let { byTarget.getOrPut(it) { ArrayList() } += item }
        return scan.info.aliases.flatMap { (alias, of) -> byTarget[of].orEmpty().map { alias to it } }
    }

    /** Opens [file] as a zip, turning Android's own refusal of entries outside the archive into ours. */
    fun open(file: java.io.File): ZipFile = try {
        ZipFile(file)
    } catch (e: ZipException) {
        throw Safe.zipError(e)
    }

    /** "<folder>/" when every entry of [z] is in that one folder and the info file is in it; "" otherwise. */
    fun baseFolder(z: ZipFile): String {
        if (z.getEntry(INFO) != null) return ""
        var folder: String? = null
        for (e in z.entries()) {
            val name = e.name.replace('\\', '/')
            val first = name.substringBefore('/', "")
            if (first.isEmpty() || first == "__MACOSX") {
                if (first.isEmpty() && !e.isDirectory) return ""
                continue
            }
            if (folder == null) folder = first else if (folder != first) return ""
        }
        val f = folder ?: return ""
        return if (z.getEntry("$f/$INFO") != null) "$f/" else ""
    }

    /** What the file at [path] is in a library ([v2]: the zip has an info file), or null if it is not one of its images. */
    fun kind(path: String, v2: Boolean): Kind? {
        val file = path.substringAfterLast('/')
        if (path.contains("__MACOSX") || file.startsWith(".")) return null
        val lower = file.lowercase()
        if (!lower.endsWith(".png") && !lower.endsWith(".webp")) return null
        if (SIZE_VARIANT.containsMatchIn(file.substringBeforeLast('.'))) return null
        if (v2 && (path == "cover.png" || path == "cover.webp")) return Kind.COVER
        return if (v2 && colorTarget(path) != null) Kind.COLOR else Kind.MONO
    }

    /** The app a colour icon belongs to ("<package>/icon.png", "<package>/<Activity>_icon.png"); null for any other path. */
    fun colorTarget(path: String): String? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        val dir = parts[0]
        val base = parts[1].substringBeforeLast('.')
        if (!Safe.PACKAGE.matches(dir)) return null
        if (base == "icon") return dir
        if (base.endsWith("_icon")) return Safe.target("$dir/${base.removeSuffix("_icon")}")
        return null
    }

    /**
     * The app a Monet icon belongs to, from its path; null if the name says nothing. [dialer]: the Contacts package's
     * dialer activity on this device (the redraw layout names it "dialer"), if known.
     */
    fun monoTarget(path: String, dialer: (String) -> String? = { null }): String? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        val base = parts.last().substringBeforeLast('.')
        val dir = parts.getOrNull(parts.size - 2)
        if (dir != null && Safe.PACKAGE.matches(dir)) {
            if (base == "monochrome") return dir
            if (base.endsWith("_monochrome")) {
                val prefix = base.removeSuffix("_monochrome")
                if (prefix == "dialer" && dir == "com.android.contacts") return dialer(dir)?.let { "$dir/$it" }
                return Safe.target("$dir/$prefix")
            }
            return null
        }
        return Safe.target(base.removeSuffix("_monochrome"))?.takeIf { '/' !in it }
    }

    /** A short name for an icon at [path]: "<package>/<file>" in a package folder, else the file name. */
    fun displayName(path: String): String {
        val parts = path.split('/').filter { it.isNotEmpty() }
        val file = parts.last().substringBeforeLast('.')
        val dir = parts.getOrNull(parts.size - 2)
        return Safe.text(if (dir != null && Safe.PACKAGE.matches(dir)) "$dir/$file" else file, 120)
    }

    /** At most [max] bytes of [input]; null if there are more. */
    fun readLimited(input: InputStream, max: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) return out.toByteArray()
            total += n
            if (total > max) return null
            out.write(buf, 0, n)
        }
    }
}

/** Image sizes from file headers, without decoding: PNG and WebP (the formats a library may hold). */
object ImageHeader {
    /** (width, height) from [b], the first bytes of a PNG or WebP file (32 are enough); null for anything else. */
    fun size(b: ByteArray): Pair<Int, Int>? {
        fun u8(i: Int) = b[i].toInt() and 0xff
        fun be32(i: Int) = (u8(i) shl 24) or (u8(i + 1) shl 16) or (u8(i + 2) shl 8) or u8(i + 3)
        fun le16(i: Int) = u8(i) or (u8(i + 1) shl 8)
        fun le24(i: Int) = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16)
        fun ascii(i: Int, s: String) = b.size >= i + s.length && s.indices.all { u8(i + it) == s[it].code }
        if (b.size >= 24 && u8(0) == 0x89 && ascii(1, "PNG\r\n\u001a\n") && ascii(12, "IHDR")) {
            val w = be32(16)
            val h = be32(20)
            return if (w > 0 && h > 0) w to h else null
        }
        if (b.size >= 30 && ascii(0, "RIFF") && ascii(8, "WEBP")) {
            return when {
                ascii(12, "VP8X") -> (1 + le24(24)) to (1 + le24(27))
                ascii(12, "VP8L") && u8(20) == 0x2f -> {
                    val bits = u8(21) or (u8(22) shl 8) or (u8(23) shl 16) or (u8(24) shl 24)
                    (1 + (bits and 0x3fff)) to (1 + ((bits shr 14) and 0x3fff))
                }
                ascii(12, "VP8 ") && u8(23) == 0x9d && u8(24) == 0x01 && u8(25) == 0x2a -> (le16(26) and 0x3fff) to (le16(28) and 0x3fff)
                else -> null
            }
        }
        return null
    }

    /** The size from the start of [input] (reads at most 32 bytes). */
    fun read(input: InputStream): Pair<Int, Int>? {
        val b = ByteArray(32)
        var n = 0
        while (n < b.size) {
            val r = input.read(b, n, b.size - n)
            if (r < 0) break
            n += r
        }
        return size(if (n == b.size) b else b.copyOf(n))
    }

    /** True when the image at the start of [input] is a PNG or WebP of [LibraryZip.MIN_IMAGE_SIDE]..[LibraryZip.MAX_IMAGE_SIDE] px. */
    fun usable(input: InputStream): Boolean {
        val (w, h) = read(input) ?: return false
        val range = LibraryZip.MIN_IMAGE_SIDE..LibraryZip.MAX_IMAGE_SIDE
        return w in range && h in range
    }
}
