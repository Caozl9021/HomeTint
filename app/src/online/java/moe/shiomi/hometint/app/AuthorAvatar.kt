// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.WorkerThread
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import moe.shiomi.hometint.BuildConfig

/**
 * The author's avatar as their GitHub profile shows it. It is someone else's drawing, so it isn't in the APK or the
 * repository: About loads it from GitHub (at most once a week, into the app's cache) and shows the cached copy in
 * between. Nothing is sent but the request itself (docs/PRIVACY.md). The offline build has the same object loading
 * nothing.
 */
object AuthorAvatar {
    private const val SOURCE = "https://github.com/ShiomiMio.png?size=288"

    /** github.com answers with a redirect to its avatar host; nowhere else is followed. */
    private val HOSTS = setOf("github.com", "avatars.githubusercontent.com")
    private const val MAX_BYTES = 1 shl 20
    private const val MAX_SIDE = 1024
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_REDIRECTS = 3

    private fun file(ctx: Context) = File(ctx.cacheDir, "author_avatar")

    /** The copy loaded last time, if any. */
    @WorkerThread
    fun cached(ctx: Context): Bitmap? = runCatching { file(ctx).takeIf { it.isFile }?.readBytes()?.let(::decode) }.getOrNull()

    /** A new copy when the cached one is a week old or missing; null when nothing new was loaded. */
    @WorkerThread
    fun refresh(ctx: Context): Bitmap? {
        val f = file(ctx)
        if (f.isFile && System.currentTimeMillis() - f.lastModified() < MAX_AGE_MS) return null
        return runCatching {
            var url = URL(SOURCE)
            repeat(MAX_REDIRECTS + 1) {
                val c = (url.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty("User-Agent", "HomeTint/${BuildConfig.VERSION_NAME}")
                }
                try {
                    when (c.responseCode) {
                        in 300..399 -> {
                            val next = URL(url, c.getHeaderField("Location") ?: return null)
                            if (next.protocol != "https" || next.host !in HOSTS) return null
                            url = next
                        }
                        HttpURLConnection.HTTP_OK -> {
                            val bytes = c.inputStream.use(::readLimited) ?: return null
                            val bitmap = decode(bytes) ?: return null
                            val tmp = File(f.path + ".tmp")
                            tmp.writeBytes(bytes)
                            if (!tmp.renameTo(f)) tmp.delete()
                            return bitmap
                        }
                        else -> return null
                    }
                } finally {
                    c.disconnect()
                }
            }
            null
        }.getOrNull()
    }

    /** An image of sensible size, else null (whatever the server sent). */
    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..MAX_SIDE || bounds.outHeight !in 1..MAX_SIDE) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun readLimited(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > MAX_BYTES) return null
        }
    }

    private const val TIMEOUT_MS = 10_000
}
