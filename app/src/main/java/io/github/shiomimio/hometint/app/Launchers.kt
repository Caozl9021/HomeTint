// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import io.github.shiomimio.hometint.core.Keys

/**
 * Which launcher HomeTint works with here: the default home app when it is one the module supports (Keys.LAUNCHERS),
 * else the ColorOS launcher. Only the ColorOS launcher has every feature (home-screen-only Monet icons, system icon
 * files); Launcher3-based ones (Pixel, AOSP) take Monet and colour icons through their own themed icons.
 */
// (Holds the application context only, which lives as long as the process.)
@android.annotation.SuppressLint("StaticFieldLeak")
object Launchers {
    @Volatile
    private var app: Context? = null

    fun init(ctx: Context) {
        app = ctx.applicationContext
    }

    fun current(ctx: Context? = app): String {
        val c = ctx ?: return Keys.LAUNCHER
        val home = runCatching {
            c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()
        return home?.takeIf { it in Keys.LAUNCHERS } ?: Keys.LAUNCHER
    }

    /** The ColorOS launcher, with the features only it has. */
    fun isOplus(ctx: Context? = app): Boolean = current(ctx) == Keys.LAUNCHER
}
