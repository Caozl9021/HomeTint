// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import androidx.annotation.WorkerThread
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import moe.shiomi.hometint.app.UiPrefs
import moe.shiomi.hometint.core.Keys
import moe.shiomi.hometint.core.Rules
import moe.shiomi.hometint.format.Safe
import org.json.JSONObject

/**
 * Backup zip: config.json, libraries/<id>.json, icons/<id>.png, colors/<id>.png, sources/<id>.png, and ui.json (the
 * settings app's own choices: UiPrefs.toJson). File names are content hashes.
 *
 * A backup may come from anywhere, so a restore trusts none of it: the configuration goes through the same checks as
 * any loaded one (Config.fromJson: plain targets, cleaned text), every image is decoded within limits and drawn again
 * as a PNG of our own (the references follow the new ids), entries and sizes are capped, and it never switches on
 * what needs root (system icon files): that stays as it is here. Old backups read the same way; fields a newer
 * HomeTint adds are ignored by an older one.
 */
object Backup {
    private const val CONFIG = "config.json"
    private const val UI = "ui.json"
    private const val MAX_ENTRY = 4 shl 20
    private const val MAX_ENTRIES = 50_000
    private const val MAX_TOTAL = 512L shl 20
    /** Largest side of a restored source image (they are only re-read to make a mask again). */
    private const val SOURCE_MAX = 1024

    /** ui.json holds four short values. */
    private const val UI_MAX = 4096
    private val SOURCE_ID = Regex("s[0-9a-f]{40}")

    @WorkerThread
    fun export(out: OutputStream) {
        val c = Store.config
        val icons = HashSet<String>()
        val sources = HashSet<String>()
        c.rules.values.forEach { r ->
            if (r.kind == Rules.Kind.FILE) r.arg?.let(icons::add)
            r.origin?.src?.let(sources::add)
        }
        ZipOutputStream(out).use { z ->
            fun put(name: String, bytes: ByteArray) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
            put(CONFIG, c.toJson().toString(1).toByteArray())
            put(UI, UiPrefs.toJson().toString(1).toByteArray())
            val colors = HashSet<String>()
            for (lib in c.libraries) {
                val list = Store.libraryIcons(lib.id)
                put("libraries/${lib.id}.json", Config.libIconsToJson(list).toString().toByteArray())
                list.forEach { if (it.color) colors += it.file else icons += it.file }
                lib.cover?.let(colors::add)
            }
            c.colorRules.values.forEach { r -> r.file?.let(colors::add) }
            colors.forEach { id -> File(Store.colorsDir, "$id.png").takeIf { it.isFile }?.let { put("colors/$id.png", it.readBytes()) } }
            icons.forEach { id -> File(Store.iconsDir, "$id.png").takeIf { it.isFile }?.let { put("icons/$id.png", it.readBytes()) } }
            sources.forEach { id -> File(Store.sourcesDir, "$id.png").takeIf { it.isFile }?.let { put("sources/$id.png", it.readBytes()) } }
        }
    }

    /** Whether [input] is a HomeTint backup: its configuration among the first entries (export writes it first). */
    fun isBackup(input: InputStream): Boolean = runCatching {
        ZipInputStream(input).use { z -> generateSequence { z.nextEntry }.take(8).any { it.name == CONFIG } }
    }.getOrDefault(false)

    /** The file has no HomeTint configuration in it. */
    class NotABackupException : IOException("not a HomeTint backup")

    /**
     * Restores a backup, replacing the whole configuration; returns how many custom apps and libraries it brought. The
     * settings app's own choices, when the backup has them, go to [ui] (UiPrefs.fromJson checks each). [progress] hears
     * how far the images are (0 to 1): decoding each again is what takes long.
     */
    @WorkerThread
    fun import(input: InputStream, progress: (Float) -> Unit = {}, ui: (JSONObject) -> Unit = {}): Int {
        var config: Config? = null
        var uiJson: JSONObject? = null
        val libraries = HashMap<String, List<LibIcon>>()
        val masks = HashMap<String, ByteArray>()
        val colors = HashMap<String, ByteArray>()
        val sources = HashMap<String, ByteArray>()
        var entries = 0
        var total = 0L
        ZipInputStream(input).use { z ->
            while (true) {
                val e = (try { z.nextEntry } catch (x: java.util.zip.ZipException) { throw Safe.zipError(x) }) ?: break
                if (Safe.escapes(e.name)) throw Safe.UnsafeZipException()
                if (e.isDirectory) continue
                if (++entries > MAX_ENTRIES) break
                val name = e.name
                val bytes = read(z) ?: continue
                total += bytes.size
                if (total > MAX_TOTAL) break
                when {
                    name == CONFIG -> config = Config.fromJson(JSONObject(String(bytes, Charsets.UTF_8)))
                    name == UI && bytes.size <= UI_MAX -> uiJson = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
                    name.startsWith("libraries/") && name.endsWith(".json") -> {
                        val id = name.removePrefix("libraries/").removeSuffix(".json")
                        if (Config.isLibraryId(id)) libraries[id] = Config.libIconsFromJson(JSONObject(String(bytes, Charsets.UTF_8)))
                    }
                    name.startsWith("icons/") && name.endsWith(".png") -> {
                        val id = name.removePrefix("icons/").removeSuffix(".png")
                        if (Keys.isFileId(id)) masks[id] = bytes
                    }
                    name.startsWith("colors/") && name.endsWith(".png") -> {
                        val id = name.removePrefix("colors/").removeSuffix(".png")
                        if (Config.isColorId(id)) colors[id] = bytes
                    }
                    name.startsWith("sources/") && name.endsWith(".png") -> {
                        val id = name.removePrefix("sources/").removeSuffix(".png")
                        if (SOURCE_ID.matches(id)) sources[id] = bytes
                    }
                }
            }
        }
        val c = config ?: throw NotABackupException()

        // Every image decoded within limits and stored as a PNG of our own: old id -> new id (the same for HomeTint's
        // own files, which come out byte for byte the same).
        val ids = HashMap<String, String>()
        val images = masks.size + colors.size + sources.size
        var decoded = 0
        fun step() {
            decoded++
            progress(decoded.toFloat() / images)
        }
        masks.forEach { (id, b) -> Libraries.decodeSampled(b, Keys.MASK_MAX)?.let { ids[id] = Store.saveMask(it) }; step() }
        colors.forEach { (id, b) -> Libraries.normalizeColor(b)?.let { ids[id] = Store.saveColor(it) }; step() }
        sources.forEach { (id, b) -> Libraries.decodeSampled(b, SOURCE_MAX)?.let { ids[id] = Store.saveSource(it) }; step() }
        // A file the backup doesn't carry may already be here (the backup was made on this phone).
        fun id(old: String?): String? = old?.let { ids[it] ?: it.takeIf(::isHere) }

        val rules = LinkedHashMap<String, AppRule>()
        c.rules.forEach { (target, r) ->
            val arg = if (r.kind == Rules.Kind.FILE) id(r.arg) ?: return@forEach else r.arg
            rules[target] = r.copy(arg = arg, origin = r.origin?.let { o -> o.copy(src = id(o.src)) })
        }
        libraries.forEach { (lib, icons) -> Store.writeLibrary(lib, icons.mapNotNull { i -> id(i.file)?.let { i.copy(file = it) } }) }
        val kept = c.libraries.filter { it.id in libraries }.map { it.copy(cover = id(it.cover)) }
        val colorRules = LinkedHashMap<String, ColorRule>()
        c.colorRules.forEach { (target, r) ->
            if (r.file == null) colorRules[target] = r else id(r.file)?.let { colorRules[target] = r.copy(file = it) }
        }
        // (System icon files need root and write outside the app: only the user turns them on, never a restore.)
        Store.replaceAll(c.copy(rules = rules, libraries = kept, colorRules = colorRules, systemIcons = Store.config.systemIcons))
        uiJson?.let(ui)
        return rules.size + kept.size
    }

    private fun isHere(id: String): Boolean = when {
        Keys.isFileId(id) -> File(Store.iconsDir, "$id.png").isFile
        Config.isColorId(id) -> File(Store.colorsDir, "$id.png").isFile
        SOURCE_ID.matches(id) -> File(Store.sourcesDir, "$id.png").isFile
        else -> false
    }

    private fun read(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > MAX_ENTRY) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
