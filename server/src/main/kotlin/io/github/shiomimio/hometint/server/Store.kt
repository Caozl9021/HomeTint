// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.server

import io.github.shiomimio.hometint.format.Json
import io.github.shiomimio.hometint.format.LibraryInfo
import io.github.shiomimio.hometint.format.LocalText
import io.github.shiomimio.hometint.format.asObject
import io.github.shiomimio.hometint.format.bool
import io.github.shiomimio.hometint.format.int
import io.github.shiomimio.hometint.format.list
import io.github.shiomimio.hometint.format.long
import io.github.shiomimio.hometint.format.obj
import io.github.shiomimio.hometint.format.str
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** A published library: its info as the zip states it, who uploaded it, and its files. */
data class Library(
    val id: String,
    val owner: String,
    val ownerId: Long,
    val name: String,
    val author: String,
    val description: String,
    val translations: Map<String, LocalText>,
    val license: String,
    val homepage: String?,
    val version: String,
    val mono: Int,
    val color: Int,
    val size: Long,
    val sha256: String,
    /** Preview image files (up to four, cover first), served from /files/. */
    val previews: List<String>,
    val created: Long,
    val updated: Long,
    val hidden: Boolean = false,
)

data class Report(val library: String, val by: String, val reason: String, val note: String, val at: Long)

/** A signed-in user's session; only its hash is kept. */
data class Session(val hash: String, val login: String, val userId: Long, val expires: Long)

/**
 * Everything the server keeps, in [dir]: state.json (libraries, reports, sessions) written whole and atomically on
 * every change, and files/ with the zips (named by SHA-256, byte for byte what was uploaded) and previews. Small
 * communities only need this; all access is synchronized.
 */
class Store(private val dir: File) {
    val files = File(dir, "files").apply { mkdirs() }
    private val stateFile = File(dir, "state.json")
    private val libraries = LinkedHashMap<String, Library>()
    private val reports = ArrayList<Report>()
    private val sessions = HashMap<String, Session>()
    private val random = SecureRandom()

    init {
        dir.mkdirs()
        if (stateFile.isFile) load(Json.obj(stateFile.readBytes()) ?: error("state.json is not readable"))
    }

    @Synchronized
    fun all(): List<Library> = libraries.values.toList()

    @Synchronized
    fun get(id: String): Library? = libraries[id]

    @Synchronized
    fun byOwner(login: String): List<Library> = libraries.values.filter { it.owner.equals(login, ignoreCase = true) }

    @Synchronized
    fun bySha(sha: String): Library? = libraries.values.firstOrNull { it.sha256 == sha }

    @Synchronized
    fun put(l: Library) {
        libraries[l.id] = l
        save()
    }

    /** Removes [id] and the files no other library uses. */
    @Synchronized
    fun remove(id: String): Library? {
        val l = libraries.remove(id) ?: return null
        reports.removeAll { it.library == id }
        save()
        val used = libraries.values.flatMap { listOf("${it.sha256}.zip") + it.previews }.toSet()
        (listOf("${l.sha256}.zip") + l.previews).filter { it !in used }.forEach { File(files, it).delete() }
        return l
    }

    @Synchronized
    fun reports(): List<Report> = reports.toList()

    /** Adds [r] unless that user already reported that library; returns the number of different reporters. */
    @Synchronized
    fun report(r: Report): Int {
        if (reports.none { it.library == r.library && it.by.equals(r.by, ignoreCase = true) }) {
            reports += r
            save()
        }
        return reports.filter { it.library == r.library }.map { it.by.lowercase() }.distinct().size
    }

    @Synchronized
    fun clearReports(id: String) {
        reports.removeAll { it.library == id }
        save()
    }

    /** A new session for [login]; returns the secret (kept only as a hash). */
    @Synchronized
    fun newSession(login: String, userId: Long, days: Int): Pair<String, Long> {
        val secret = token(32)
        val expires = System.currentTimeMillis() + days * 86_400_000L
        sessions[hash(secret)] = Session(hash(secret), login, userId, expires)
        save()
        return secret to expires
    }

    @Synchronized
    fun session(secret: String): Session? {
        val s = sessions[hash(secret)] ?: return null
        if (s.expires < System.currentTimeMillis()) {
            sessions.remove(s.hash)
            save()
            return null
        }
        return s
    }

    @Synchronized
    fun endSession(secret: String) {
        if (sessions.remove(hash(secret)) != null) save()
    }

    /** A new library id: 12 random hex digits. */
    @Synchronized
    fun newId(): String {
        while (true) {
            val id = ByteArray(6).also(random::nextBytes).joinToString("") { "%02x".format(it) }
            if (id !in libraries) return id
        }
    }

    fun token(bytes: Int): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also(random::nextBytes))

    /** Moves [tmp] into files/ as [name] (replacing nothing that exists: same name = same content). */
    fun keep(tmp: File, name: String) {
        val f = File(files, name)
        if (f.exists()) tmp.delete() else Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE)
    }

    private fun save() {
        val now = System.currentTimeMillis()
        val o = linkedMapOf<String, Any?>(
            "version" to 1,
            "libraries" to libraries.values.map(::libraryJson),
            "reports" to reports.map { mapOf("library" to it.library, "by" to it.by, "reason" to it.reason, "note" to it.note, "at" to it.at) },
            "sessions" to sessions.values.filter { it.expires > now }
                .map { mapOf("hash" to it.hash, "login" to it.login, "user" to it.userId, "expires" to it.expires) },
        )
        val tmp = File(dir, "state.json.tmp")
        tmp.writeText(Json.write(o))
        Files.move(tmp.toPath(), stateFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun load(o: Map<String, Any?>) {
        for (v in o.list("libraries")) {
            val m = v.asObject() ?: continue
            val l = Library(
                id = m.str("id"), owner = m.str("owner"), ownerId = m.long("ownerId"), name = m.str("name"),
                author = m.str("author"), description = m.str("description"),
                translations = LibraryInfo.translations(m.obj("translations")), license = m.str("license"),
                homepage = m.str("homepage").ifEmpty { null }, version = m.str("version"), mono = m.int("mono"),
                color = m.int("color"), size = m.long("size"), sha256 = m.str("sha256"),
                previews = m.list("previews").filterIsInstance<String>(), created = m.long("created"),
                updated = m.long("updated"), hidden = m.bool("hidden"),
            )
            if (l.id.isNotEmpty()) libraries[l.id] = l
        }
        for (v in o.list("reports")) {
            val m = v.asObject() ?: continue
            reports += Report(m.str("library"), m.str("by"), m.str("reason"), m.str("note"), m.long("at"))
        }
        for (v in o.list("sessions")) {
            val m = v.asObject() ?: continue
            val s = Session(m.str("hash"), m.str("login"), m.long("user"), m.long("expires"))
            if (s.hash.isNotEmpty()) sessions[s.hash] = s
        }
    }

    companion object {
        fun hash(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        fun libraryJson(l: Library): Map<String, Any?> = linkedMapOf(
            "id" to l.id, "owner" to l.owner, "ownerId" to l.ownerId, "name" to l.name, "author" to l.author,
            "description" to l.description,
            "translations" to l.translations.mapValues { (_, t) -> linkedMapOf<String, Any?>().apply { t.name?.let { put("name", it) }; t.description?.let { put("description", it) } } },
            "license" to l.license, "homepage" to l.homepage, "version" to l.version, "mono" to l.mono, "color" to l.color,
            "size" to l.size, "sha256" to l.sha256, "previews" to l.previews, "created" to l.created, "updated" to l.updated,
            "hidden" to l.hidden,
        )
    }
}
