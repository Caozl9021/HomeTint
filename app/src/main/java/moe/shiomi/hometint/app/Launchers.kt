// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import moe.shiomi.hometint.core.Keys

/**
 * Which launcher HomeTint works with here: the default home app when it is one the module supports (Keys.LAUNCHERS),
 * else the first of those installed (the ColorOS launcher first), else the ColorOS launcher's name (none installed:
 * nothing answers to it). Only the ColorOS launcher has every feature (home-screen-only Monet icons, system icon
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
        return pick(home) { installed(c, it) }
    }

    /**
     * The launcher to work with: [home] when the module supports it, else the first supported one [installed] says is
     * there, else Keys.LAUNCHER.
     */
    internal fun pick(home: String?, installed: (String) -> Boolean): String =
        home?.takeIf { it in Keys.LAUNCHERS } ?: Keys.LAUNCHERS.firstOrNull(installed) ?: Keys.LAUNCHER

    private fun installed(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }

    /** The home app the system starts (none while it asks which one). */
    fun home(ctx: Context): String? = runCatching {
        ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    }.getOrNull()?.takeIf { it != "android" }

    /** The system's screen for choosing the home app (Default apps where it has no screen of its own). */
    fun homeSettings(ctx: Context): Intent? = listOf(android.provider.Settings.ACTION_HOME_SETTINGS, android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        .map { Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        .firstOrNull { runCatching { ctx.packageManager.resolveActivity(it, 0) }.getOrNull() != null }

    /** A launcher here that applies icon packs, and the screen where it does: its settings (ColorOS: the theme editor). */
    class PackLauncher(val pkg: String, val label: String, val open: Intent)

    /**
     * The launchers here that apply icon packs, the default home app first, as a pack's page lists them: those with a
     * settings screen, and ColorOS' through its theme editor; not Pixel's or AOSP's, which read no icon packs.
     */
    fun forPacks(ctx: Context): List<PackLauncher> {
        val pm = ctx.packageManager
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val current = runCatching { pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull()
        val out = ArrayList<PackLauncher>()
        val seen = HashSet<String>()
        for (r in runCatching { pm.queryIntentActivities(home, 0) }.getOrDefault(emptyList())) {
            val p = r.activityInfo.packageName
            // (Settings' FallbackHome answers HOME as well.)
            if (!seen.add(p) || p in Keys.NO_ICON_PACKS || p == "com.android.settings" || p == ctx.packageName) continue
            val open = if (p == Keys.LAUNCHER) {
                val edit = pm.resolveActivity(Intent(Keys.COLOROS_THEME_EDIT), 0) ?: continue
                Intent(Keys.COLOROS_THEME_EDIT).setClassName(edit.activityInfo.packageName, edit.activityInfo.name)
            } else {
                val s = pm.resolveActivity(Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(p), 0) ?: continue
                Intent(Intent.ACTION_APPLICATION_PREFERENCES).setClassName(p, s.activityInfo.name)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val l = PackLauncher(p, r.loadLabel(pm).toString(), open)
            if (p == current) out.add(0, l) else out += l
        }
        return out
    }

    /** The ColorOS launcher, with the features only it has. */
    fun isOplus(ctx: Context? = app): Boolean = current(ctx) == Keys.LAUNCHER

    /** The Xiaomi HyperOS launcher (Flutter + Rust, served via Root sync + Zygisk native hook). */
    fun isMiui(ctx: Context? = app): Boolean = current(ctx) == Keys.MIUI_LAUNCHER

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
