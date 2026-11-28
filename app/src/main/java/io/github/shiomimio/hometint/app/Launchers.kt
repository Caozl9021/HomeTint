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

    /**
     * The system's style picker (Pixel: Wallpaper & style), where themed icons are turned on; null when there is none.
     * The one the launcher itself opens from its menu (Launcher3's wallpaper_picker_package) when it names one: a phone
     * can have more than one (the Pixel emulator has AOSP's ThemePicker too, which closes at once when started).
     */
    @android.annotation.SuppressLint("DiscouragedApi")
    fun stylePicker(ctx: Context? = app): Intent? {
        val c = ctx ?: return null
        val pm = c.packageManager
        val launcher = current(c)
        val named = runCatching {
            val res = pm.getResourcesForApplication(launcher)
            res.getIdentifier("wallpaper_picker_package", "string", launcher).takeIf { it != 0 }?.let(res::getString)
        }.getOrNull()?.takeIf { it.isNotEmpty() }
        val pick = Intent(Intent.ACTION_SET_WALLPAPER)
        val pickers = runCatching { pm.queryIntentActivities(pick, 0) }.getOrNull().orEmpty()
            .filter { it.activityInfo.name.endsWith(".CustomizationPickerActivity") }
        val found = pickers.firstOrNull { it.activityInfo.packageName == named } ?: pickers.firstOrNull() ?: return null
        return pick.setClassName(found.activityInfo.packageName, found.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
