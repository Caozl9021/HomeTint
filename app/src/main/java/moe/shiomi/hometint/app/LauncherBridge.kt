// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.annotation.WorkerThread
import androidx.core.net.toUri
import moe.shiomi.hometint.core.Keys

/**
 * Asks the module inside the launcher how it is doing (and for its ART+ plate, drawer icons and log), through the
 * launcher's own exported provider. Null when the launcher doesn't answer: the module isn't loaded there
 * (or is an older version).
 */
object LauncherBridge {
    data class State(
        val version: Long,
        val installed: Boolean,
        val guardDisabled: Boolean,
        val error: String?,
        val launcherVersion: String?,
        /** Launcher3: whether the launcher themes icons (null: not told). */
        val themed: Boolean?,
    )

    /** The provider of the launcher HomeTint works with that the bridge answers on (see Keys.bridgeAuthority). */
    private fun uri(ctx: Context): Uri = "content://${Keys.bridgeAuthority(Launchers.current(ctx))}".toUri()

    private fun call(ctx: Context, method: String, arg: String?): Bundle? =
        runCatching { ctx.contentResolver.call(uri(ctx), method, arg, null) }.getOrNull()

    @WorkerThread
    fun query(ctx: Context, plateSize: Int = 192): State? {
        val b = call(ctx, Keys.BRIDGE_STATUS, plateSize.toString()) ?: return null
        if (!b.containsKey(Keys.B_VERSION)) return null
        b.getByteArray(Keys.B_PLATE)?.let { LauncherShape.store(ctx, it, b.getFloat(Keys.B_GLYPH_SCALE, 1f)) }
        return State(
            version = b.getLong(Keys.B_VERSION),
            installed = b.getBoolean(Keys.B_INSTALLED),
            guardDisabled = b.getBoolean(Keys.B_GUARD_DISABLED),
            error = b.getString(Keys.B_ERROR),
            launcherVersion = b.getString(Keys.B_LAUNCHER_VERSION),
            themed = if (b.containsKey(Keys.B_THEMED)) b.getBoolean(Keys.B_THEMED) else null,
        )
    }

    /** The drawer icon as the launcher shows it, from its icon cache; [target] is "package/full.ActivityClass". */
    @WorkerThread
    fun drawerIcon(ctx: Context, target: String): Bitmap? =
        call(ctx, Keys.BRIDGE_ICON, target)?.getByteArray(Keys.B_ICON)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    /** The home screen's static wallpaper, at most [width] px wide, as the launcher reads it; null if it can't tell. */
    @WorkerThread
    fun wallpaper(ctx: Context, width: Int): Bitmap? =
        call(ctx, Keys.BRIDGE_WALLPAPER, width.toString())?.getByteArray(Keys.B_WALLPAPER)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    /** The module's state and recent log lines inside the launcher. */
    @WorkerThread
    fun log(ctx: Context): String? = call(ctx, Keys.BRIDGE_LOG, null)?.getString(Keys.B_LOG)

    /** Launcher3: asks the module to turn the launcher's own themed icons on (it restarts); false if nothing answered. */
    @WorkerThread
    fun themedOn(ctx: Context): Boolean = call(ctx, Keys.BRIDGE_THEMED_ON, null) != null

    /** Asks the module in the launcher to restart it; false if no module there answered. */
    fun restart(ctx: Context): Boolean = call(ctx, Keys.BRIDGE_RESTART, null) != null
}
