// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * A pack's package name and version name, which its author may choose (a store listing needs a lasting name). A pack
 * can't take the name of the system, Google, HomeTint or any app on this phone: it never stands in for another app,
 * and nothing it isn't could be updated as if it were.
 */
object PackNames {
    const val MAX = 100

    /** Lower-case segments, each starting with a letter, at least two (as stores and the platform expect). */
    private val NAME = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$")

    /** Owners' prefixes a pack must not use (HomeTint's own pack names are made by HomeTint only). */
    private val RESERVED = listOf(
        "android", "androidx", "com.android", "com.google", "com.oplus", "com.coloros", "com.oneplus", "com.samsung",
        "com.miui", "com.xiaomi", "com.huawei", "com.hihonor", "com.vivo", "com.heytap", "moe.shiomi", "java", "javax",
        "kotlin", "dalvik", "org.json", "org.apache",
    )

    private val VERSION = Regex("^[0-9A-Za-z][0-9A-Za-z._+-]{0,29}$")

    /** Whether [pkg] may name a pack (HomeTint's generated names, or one of the author's own that isn't reserved). */
    fun valid(pkg: String?): Boolean {
        if (pkg == null || pkg.length > MAX || !NAME.matches(pkg)) return false
        if (pkg.startsWith(IconPackExport.PACKAGE_PREFIX)) return true
        return RESERVED.none { pkg == it || pkg.startsWith("$it.") }
    }

    /** [valid], and no app on this phone has it (only the pack itself, when it was made here: [own]). */
    fun free(ctx: Context, pkg: String, own: Set<String> = emptySet()): Boolean =
        valid(pkg) && (pkg in own || runCatching { ctx.packageManager.getPackageInfo(pkg, 0) }.isFailure)

    /** [s] as a version name ("1.2.0", "2026.1-beta"), or null. */
    fun version(s: String?): String? = s?.trim()?.takeIf { VERSION.matches(it) }

    /** Whether installed app [pkg] is a HomeTint pack (whoever made it): it has the template's page or dialog. */
    fun isHomeTintPack(ctx: Context, pkg: String): Boolean = listOf(IconPackExport.ACTIVITY, IconPackExport.DIALOG_ACTIVITY).any { cls ->
        runCatching {
            ctx.packageManager.getActivityInfo(ComponentName(pkg, cls), PackageManager.MATCH_DISABLED_COMPONENTS)
        }.isSuccess
    }
}
