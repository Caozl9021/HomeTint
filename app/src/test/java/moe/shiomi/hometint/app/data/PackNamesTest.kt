// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The names an author may give a pack: never another app's, the system's, Google's or HomeTint's. */
class PackNamesTest {
    @Test
    fun packageNames() {
        for (ok in listOf(IconPackExport.newPackage(), "com.mio.icons", "io.github.mio.monet_icons", "moe.shiomi.hometint.iconpack.pab12cd34")) {
            assertTrue(ok, PackNames.valid(ok))
        }
        for (bad in listOf(
            "", "com", "Com.Mio.Icons", "com..icons", "com.1icons", "com.mio-icons", "com.mio.icons\n", " com.mio.icons",
            "com.mio.icons.", "a".repeat(PackNames.MAX) + ".b", "android", "android.x", "androidx.icons", "com.android.launcher",
            "com.android.settings", "com.google.android.apps.nexuslauncher", "com.oplus.launcher", "com.coloros.x", "com.samsung.x",
            "moe.shiomi.hometint", "moe.shiomi.hometint.noroot", "moe.shiomi.navtint", "java.lang", "kotlin.x",
        )) assertFalse(bad, PackNames.valid(bad))
        // (A prefix is a whole part: "androidicons" is someone's own.)
        assertTrue(PackNames.valid("androidicons.mio"))
        assertTrue(PackNames.valid("com.androidfan.icons"))
    }

    @Test
    fun versionNames() {
        for (ok in listOf("1", "1.0", "2026.1-beta+3", "v2_final")) assertEquals(ok, PackNames.version(" $ok "))
        for (bad in listOf("", " ", "1 0", "v1\nx", "<b>1</b>", "-1", ".1", "1/2", "\u202E1.0", "x".repeat(31), "1.0\u0000")) {
            assertNull(bad, PackNames.version(bad))
        }
    }
}
