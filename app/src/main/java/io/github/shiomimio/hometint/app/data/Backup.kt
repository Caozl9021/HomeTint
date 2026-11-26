// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

import androidx.annotation.WorkerThread
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import io.github.shiomimio.hometint.core.Keys
import io.github.shiomimio.hometint.core.Rules
import org.json.JSONObject

/**
 * Backup zip: config.json, libraries/<id>.json, icons/<id>.png, colors/<id>.png, sources/<id>.png. File names are content hashes,
 * checked on import.
 */
object Backup {
    private const val CONFIG = "config.json"
    private const val MAX_ENTRY = 4 shl 20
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

    /** The file has no HomeTint configuration in it. */
    class NotABackupException : IOException("not a HomeTint backup")

    /** Replaces the whole configuration with the backup's. */
    @WorkerThread
    /** Restores a backup; returns how many custom apps and libraries it brought. */
    fun import(input: InputStream): Int {
        var config: Config? = null
        val libraries = HashMap<String, List<LibIcon>>()
        ZipInputStream(input).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val name = e.name
                val bytes = read(z) ?: continue
                when {
                    name == CONFIG -> config = Config.fromJson(JSONObject(String(bytes)))
                    name.startsWith("libraries/") && name.endsWith(".json") -> {
                        val id = name.removePrefix("libraries/").removeSuffix(".json")
                        if (Config.isLibraryId(id)) libraries[id] = Config.libIconsFromJson(JSONObject(String(bytes)))
                    }
                    name.startsWith("icons/") && name.endsWith(".png") -> {
                        val id = name.removePrefix("icons/").removeSuffix(".png")
                        if (Keys.isFileId(id) && sha1('i', bytes) == id) Store.saveMask(bytes)
                    }
                    name.startsWith("colors/") && name.endsWith(".png") -> {
                        val id = name.removePrefix("colors/").removeSuffix(".png")
                        if (Config.isColorId(id) && sha1('c', bytes) == id) {
                            val f = File(Store.colorsDir, "$id.png")
                            if (!f.isFile) f.writeBytes(bytes)
                        }
                    }
                    name.startsWith("sources/") && name.endsWith(".png") -> {
                        val id = name.removePrefix("sources/").removeSuffix(".png")
                        if (SOURCE_ID.matches(id) && sha1('s', bytes) == id) {
                            val f = File(Store.sourcesDir, "$id.png")
                            if (!f.isFile) f.writeBytes(bytes)
                        }
                    }
                }
            }
        }
        val c = config ?: throw NotABackupException()
        libraries.forEach { (id, icons) -> Store.writeLibrary(id, icons) }
        val kept = c.libraries.filter { it.id in libraries }
        Store.replaceAll(c.copy(libraries = kept))
        return c.rules.size + kept.size
    }

    private fun sha1(prefix: Char, bytes: ByteArray) =
        prefix + MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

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
