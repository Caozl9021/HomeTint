// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.content.Context
import android.net.Uri
import androidx.annotation.WorkerThread
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import moe.shiomi.hometint.format.Safe

/**
 * What a pack's author may add to its page, both optional: ways to support them ([Entry]: a payment code, an address
 * on a chain, a sponsor page) and an e-mail address that takes icon requests. Everything is checked as typed in and
 * again when read back (the pack shows it to whoever installs it): plain single-line text within limits, https pages
 * only, payment codes decoded and stored as PNGs of our own.
 */
object PackSupport {
    const val MAX_ENTRIES = 8
    const val LABEL_MAX = 40
    const val ADDRESS_MAX = 200
    const val EMAIL_MAX = 254

    /** Largest side of a stored payment code (plenty to scan, small in the pack). */
    private const val CODE_SIDE = 1024
    private const val CODE_BYTES_MAX = 16 shl 20
    private val CODE_ID = Regex("q[0-9a-f]{40}")
    /** Plain addresses only (no quoting, no "?" or other URL parts, ASCII domain): nothing a mail link could read more into. */
    private val EMAIL = Regex("^[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+$")

    enum class Kind(val id: String) {
        /** A payment code to scan ([Entry.value]: the image's id, see [codeFile]). */
        CODE("code"),
        /** An address on a chain ([Entry.label] names the chain and coin). */
        ADDRESS("address"),
        /** A sponsor or donation page (https). */
        PAGE("page");

        companion object {
            fun of(id: String?) = entries.firstOrNull { it.id == id }
        }
    }

    /** One way to support the author: what it is called ("WeChat Pay", "USDT (TRC20)", "Ko-fi"), and its code, address or page. */
    data class Entry(val kind: Kind, val label: String, val value: String)

    /** [s] as an entry's name, or "" if nothing is left once cleaned. */
    fun label(s: String?): String = Safe.text(s, LABEL_MAX)

    /** [s] as an address: one line of visible characters, no spaces; null if it isn't one. */
    fun address(s: String?): String? = s?.trim()?.takeIf { a ->
        a.isNotEmpty() && a.length <= ADDRESS_MAX && a.none { it.isWhitespace() || it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
    }

    /** [s] as an e-mail address for icon requests, or null. */
    fun email(s: String?): String? = s?.trim()?.takeIf { e ->
        e.length <= EMAIL_MAX && EMAIL.matches(e) && e.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
    }

    /** [e] as it may be stored and shown: every part checked again (null drops it). */
    fun clean(ctx: Context?, e: Entry): Entry? {
        val label = label(e.label).ifEmpty { return null }
        val value = when (e.kind) {
            Kind.CODE -> e.value.takeIf { CODE_ID.matches(it) && (ctx == null || codeFile(ctx, it).isFile) }
            Kind.ADDRESS -> address(e.value)
            Kind.PAGE -> Safe.https(e.value)
        } ?: return null
        return Entry(e.kind, label, value)
    }

    fun codeFile(ctx: Context, id: String): File = File(ctx.filesDir, "pack_support/$id.png")

    /** Stores the picture at [uri] as a payment code: decoded within limits and written as our own PNG; its id, or null. */
    @WorkerThread
    fun saveCode(ctx: Context, uri: Uri): String? {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (out.size() + n > CODE_BYTES_MAX) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: return null
        val bitmap = Libraries.decodeSampled(bytes, CODE_SIDE) ?: return null
        val png = Store.png(bitmap)
        val id = "q" + MessageDigest.getInstance("SHA-1").digest(png).joinToString("") { "%02x".format(it) }
        val f = codeFile(ctx, id)
        if (!f.isFile) {
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp")
            tmp.writeBytes(png)
            tmp.renameTo(f)
        }
        return id
    }

    /** Deletes stored codes no pack refers to any more ([keep]), once a day old (a form may hold one not saved yet). */
    @WorkerThread
    fun prune(ctx: Context, keep: Set<String>) {
        val old = System.currentTimeMillis() - 24 * 3600_000L
        File(ctx.filesDir, "pack_support").listFiles()?.forEach { f ->
            if (f.nameWithoutExtension !in keep && f.lastModified() < old) f.delete()
        }
    }
}
