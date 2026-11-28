// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

import io.github.shiomimio.hometint.app.data.LauncherOverrides.Icon
import io.github.shiomimio.hometint.app.data.LauncherOverrides.Override
import io.github.shiomimio.hometint.app.data.LauncherOverrides.Parse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Rows as Lawnchair and Kvaesitso store them (their sources, 2026-11) to overrides; anything malformed is left out. */
class LauncherOverridesTest {
    @Test
    fun lawnchairPackIcon() {
        assertEquals(
            Override("com.example/com.example.Main", Icon.Pack("com.pack", "ic_example")),
            Parse.lawnchair("com.example/com.example.Main#0", "com.pack", "ic_example", "Normal", 0),
        )
        // Short activity names are expanded.
        assertEquals("com.example/com.example.Main", Parse.lawnchair("com.example/.Main#0", "com.pack", "x", "Normal", 0)?.target)
    }

    @Test
    fun lawnchairSystemIconBorrowsTheApp() {
        assertEquals(
            Override("com.a/com.a.Main", Icon.App("com.b/com.b.Main")),
            Parse.lawnchair("com.a/com.a.Main#0", "", "com.b/com.b.Main#0", "Normal", 0),
        )
    }

    @Test
    fun lawnchairLeavesOut() {
        // Another user's app, a calendar (changes by the day), a bad pack or drawable, a path or newline anywhere.
        assertNull(Parse.lawnchair("com.example/com.example.Main#10", "com.pack", "x", "Normal", 0))
        assertNull(Parse.lawnchair("com.example/com.example.Main#0", "com.pack", "calendar_", "Calendar", 0))
        assertNull(Parse.lawnchair("com.example/com.example.Main#0", "not a package", "x", "Normal", 0))
        assertNull(Parse.lawnchair("com.example/com.example.Main#0", "com.pack", "../x", "Normal", 0))
        assertNull(Parse.lawnchair("com.example/com.example.Main\n#0", "com.pack", "x", "Normal", 0))
        assertNull(Parse.lawnchair("com.example#0", "com.pack", "x", "Normal", 0))
        assertNull(Parse.lawnchair(null, "com.pack", "x", "Normal", 0))
    }

    private fun kv(key: String, type: String, vararg fields: Pair<String, String>): Override? {
        val m = fields.toMap()
        return Parse.kvaesitso(key, type) { m[it] }
    }

    @Test
    fun kvaesitsoPackIcons() {
        assertEquals(
            Override("com.example/com.example.Main", Icon.Pack("com.pack", "ic_example")),
            kv("app://com.example:com.example.Main", "custom_icon_pack_icon2", "icon_pack" to "com.pack", "icon_type" to "app", "drawable" to "ic_example"),
        )
        assertEquals(
            Icon.Pack("com.pack", "clock"),
            kv("app://com.example:com.example.Main", "custom_icon_pack_icon2", "icon_pack" to "com.pack", "icon_type" to "clock", "drawable" to "clock")?.icon,
        )
        // The old form: found in the pack's list by the app it was mapped to.
        assertEquals(
            Icon.Pack("com.pack", Parse.LEGACY + "com.b/com.b.Main"),
            kv("app://com.example:com.example.Main", "custom_icon_pack_icon", "icon_pack" to "com.pack", "icon" to "com.b/com.b.Main")?.icon,
        )
        assertEquals(
            Icon.Pack("com.pack", Parse.LEGACY + "com.b"),
            kv("app://com.example:com.example.Main", "custom_icon_pack_icon", "icon_pack" to "com.pack", "package" to "com.b")?.icon,
        )
    }

    @Test
    fun kvaesitsoOtherKinds() {
        val key = "app://com.example:com.example.Main"
        assertEquals(Icon.App("com.b"), kv(key, "custom_themed_icon", "icon" to "com.b")?.icon)
        assertEquals(Icon.Generated, kv(key, "force_themed_icon")?.icon)
        assertEquals(Icon.Original, kv(key, "default_icon")?.icon)
    }

    @Test
    fun kvaesitsoLeavesOut() {
        val key = "app://com.example:com.example.Main"
        // Work profile (a third part), not an app, calendar, text and placeholder icons, bad values.
        assertNull(kv("app://com.example:com.example.Main:10", "force_themed_icon"))
        assertNull(kv("contact://42", "force_themed_icon"))
        assertNull(kv(key, "custom_icon_pack_icon2", "icon_pack" to "com.pack", "icon_type" to "calendar", "drawable" to "a,b"))
        assertNull(kv(key, "custom_text_icon", "text" to "A"))
        assertNull(kv(key, "default_placeholder_icon"))
        assertNull(kv(key, "custom_icon_pack_icon2", "icon_pack" to "com.pack", "icon_type" to "app", "drawable" to "a b"))
        assertNull(kv(key, "custom_themed_icon", "icon" to "com.b; rm -rf"))
        assertNull(kv(key, "custom_icon_pack_icon"))
    }
}
