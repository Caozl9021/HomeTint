// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.content.edit
import java.io.File
import io.github.shiomimio.hometint.app.data.Previews
import io.github.shiomimio.hometint.core.IconRender

/**
 * The ART+ plate and glyph scale as the launcher renders them. This app can't call the ColorOS icon builder
 * (hidden API at target SDK 37), so the hook reports both and previews use them; until then previews use the
 * system icon mask.
 */
object LauncherShape {
    private const val FILE = "launcher_plate.png"
    @Volatile
    private var plate: Bitmap? = null
    @Volatile
    private var loaded = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("shape", Context.MODE_PRIVATE)

    fun store(ctx: Context, png: ByteArray, glyphScale: Float) {
        // (Called from status refreshes: an I/O error here must not end the app.)
        runCatching { storeLocked(ctx, png, glyphScale) }
    }

    private fun storeLocked(ctx: Context, png: ByteArray, glyphScale: Float) {
        val f = File(ctx.filesDir, FILE)
        // Unchanged since the last query: keep the caches.
        if (f.isFile && f.length() == png.size.toLong() && f.readBytes().contentEquals(png) &&
            prefs(ctx).getFloat("glyph_scale", 1f) == glyphScale
        ) {
            return
        }
        val b = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return
        if (b.width != b.height || b.width !in 32..1024) return
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(png)
        tmp.renameTo(f)
        prefs(ctx).edit { putFloat("glyph_scale", glyphScale) }
        plate = b
        loaded = true
        IconRender.setFallbackGlyphScale(glyphScale)
        Previews.clear()
    }

    /** The launcher's plate, or null before the launcher has reported one. */
    fun plate(ctx: Context): Bitmap? {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    plate = BitmapFactory.decodeFile(File(ctx.filesDir, FILE).path)
                    IconRender.setFallbackGlyphScale(prefs(ctx).getFloat("glyph_scale", 1f))
                    loaded = true
                }
            }
        }
        return plate
    }
}
