// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** A config change must change the icon state of the apps it touches, and only theirs (or every app's for global settings). */
class IconStampsTest {
    private fun stamps(
        rules: String = "com.a=generated\ncom.b/com.b.Main=native",
        library: String = "com.c=0123456789abcdef0123456789abcdef",
        colors: String = "com.d=fedcba9876543210fedcba9876543210:system",
        chain: String = "native,library,generated",
        scale: Float = 1f,
        mode: String = "auto",
        version: Int = 1,
    ) = IconStamps.of(version, rules, library, colors, chain, scale, mode, "home", false)

    @Test
    fun oneAppsRuleChangesOnlyThatApp() {
        val before = stamps()
        val after = stamps(rules = "com.a=native\ncom.b/com.b.Main=native")
        assertNotEquals(before.forPackage("com.a"), after.forPackage("com.a"))
        for (pkg in listOf("com.b", "com.c", "com.d", "com.untouched")) assertEquals(pkg, before.forPackage(pkg), after.forPackage(pkg))
    }

    @Test
    fun activityRulesBelongToTheirPackage() {
        val before = stamps()
        val after = stamps(rules = "com.a=generated\ncom.b/.Main=generated")
        assertNotEquals(before.forPackage("com.b"), after.forPackage("com.b"))
        assertEquals(before.forPackage("com.a"), after.forPackage("com.a"))
    }

    @Test
    fun librariesAndColourIconsCountPerApp() {
        val before = stamps()
        assertNotEquals(before.forPackage("com.c"), stamps(library = "com.c=00000000000000000000000000000000").forPackage("com.c"))
        assertNotEquals(before.forPackage("com.d"), stamps(colors = "com.d=-").forPackage("com.d"))
        assertEquals(before.forPackage("com.a"), stamps(colors = "com.d=-").forPackage("com.a"))
    }

    @Test
    fun globalSettingsChangeEveryApp() {
        val before = stamps()
        for (after in listOf(stamps(chain = "library,native,generated"), stamps(scale = 0.9f), stamps(mode = "outline"), stamps(version = 2))) {
            for (pkg in listOf("com.a", "com.untouched")) assertNotEquals(before.forPackage(pkg), after.forPackage(pkg))
        }
    }

    @Test
    fun aForcedRebuildChangesEveryApp() {
        val before = IconStamps.of(1, "com.a=generated", "", "", "native", 1f, "auto", "home", false, 1L)
        val after = IconStamps.of(1, "com.a=generated", "", "", "native", 1f, "auto", "home", false, 2L)
        for (pkg in listOf("com.a", "com.untouched")) assertNotEquals(before.forPackage(pkg), after.forPackage(pkg))
    }

    @Test
    fun lineOrderAndSpacesDontMatter() {
        assertEquals(
            stamps(rules = "com.a=generated\ncom.a/com.a.X=native").forPackage("com.a"),
            stamps(rules = " com.a/com.a.X = native \ncom.a=generated").forPackage("com.a"),
        )
    }

    @Test
    fun unnamedAppsHaveTheGlobalState() {
        val s = stamps()
        assertEquals(s.global, s.forPackage("com.untouched"))
        assertEquals("", s.appPart("com.untouched"))
    }
}
