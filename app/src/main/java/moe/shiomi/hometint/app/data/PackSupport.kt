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
import moe.shiomi.hometint.format.Support

/**
 * What a pack's author may add to its page, both optional: ways to support them ([Entry]: a payment code, an address
 * on a chain, a sponsor page) and an e-mail address that takes icon requests. Everything is checked as typed in and
 * again when read back (the pack shows it to whoever installs it): plain single-line text within limits, https pages
 * only, payment codes kept as the text of their QR Code when it can be read ([Kind.QR]), else decoded and stored as
 * PNGs of our own.
 */
object PackSupport {
    const val MAX_ENTRIES = Support.MAX_ENTRIES
    const val LABEL_MAX = Support.LABEL_MAX
    const val ADDRESS_MAX = Support.ADDRESS_MAX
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
        PAGE("page"),
        /** A payment code kept as its QR Code's text ([Entry.value]), drawn again wherever it is shown ([QrPictures]). */
        QR("qr");

        companion object {
            fun of(id: String?) = entries.firstOrNull { it.id == id }
        }
    }

    /** One way to support the author: what it is called ("WeChat Pay", "USDT (TRC20)", "Ko-fi"), and its code, address or page. */
    data class Entry(val kind: Kind, val label: String, val value: String)

    /** [s] as an entry's name, or "" if nothing is left once cleaned. */
    fun label(s: String?): String = Support.label(s)

    /** [s] as an address: one line of visible characters, no spaces; null if it isn't one. */
    fun address(s: String?): String? = Support.address(s)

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
            Kind.QR -> Support.qr(e.value)
        } ?: return null
        return Entry(e.kind, label, value)
    }

    fun codeFile(ctx: Context, id: String): File = File(ctx.filesDir, "pack_support/$id.png")

    /** A payment code picked from the photo picker: the text of the one QR Code in it, or else the picture, stored. */
    sealed interface Picked {
        data class Text(val text: String) : Picked
        data class Picture(val id: String) : Picked
    }

    /**
     * The payment code at [uri]: as its QR Code's text when the picture holds exactly one that [Support.qr] takes
     * (nothing of the picture is kept then), else stored as a picture ([saveCode]); null if it isn't a picture.
     */
    @WorkerThread
    fun pickCode(ctx: Context, uri: Uri): Picked? {
        val bitmap = readCode(ctx, uri) ?: return null
        Support.qr(QrPictures.single(bitmap))?.let { return Picked.Text(it) }
        return Picked.Picture(saveCode(ctx, bitmap))
    }

    /** The picture at [uri], decoded within limits (at most about [CODE_SIDE] px a side); null if it isn't one. */
    @WorkerThread
    private fun readCode(ctx: Context, uri: Uri): android.graphics.Bitmap? {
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
        return Libraries.decodeSampled(bytes, CODE_SIDE)
    }

    /** Stores [bitmap] as a payment code, written as our own PNG; its id. */
    @WorkerThread
    private fun saveCode(ctx: Context, bitmap: android.graphics.Bitmap): String {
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
