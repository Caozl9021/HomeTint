// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import moe.shiomi.hometint.core.Keys
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which launcher HomeTint works with, and the stamps that ask the module in it to act. */
class LaunchersTest {
    @Test
    fun theHomeAppWhenSupportedElseAnInstalledOne() {
        assertEquals(Keys.PIXEL_LAUNCHER, Launchers.pick(Keys.PIXEL_LAUNCHER) { false })
        // (Another home app, or none: the first supported launcher that is installed, not one that isn't.)
        assertEquals(Keys.AOSP_LAUNCHER, Launchers.pick("com.example.home") { it == Keys.AOSP_LAUNCHER })
        assertEquals(Keys.PIXEL_LAUNCHER, Launchers.pick(null) { it != Keys.LAUNCHER })
        assertEquals(Keys.MIUI_LAUNCHER, Launchers.pick(Keys.MIUI_LAUNCHER) { false })
        assertEquals(Keys.MIUI_LAUNCHER, Launchers.pick("com.example.home") { it == Keys.MIUI_LAUNCHER })
        assertEquals(Keys.LAUNCHER, Launchers.pick(null) { true })
        // Nothing supported installed: the ColorOS launcher's name, which nothing answers to.
        assertEquals(Keys.LAUNCHER, Launchers.pick("com.example.home") { false })
    }

    @Test
    fun restartStampAlwaysGrows() {
        assertEquals(5_000L, LauncherControl.nextStamp(1_000, 5_000))
        // (The clock set back: still above the last one, which the launcher compares with.)
        assertEquals(9_001L, LauncherControl.nextStamp(9_000, 5_000))
        assertEquals(9_001L, LauncherControl.nextStamp(9_000, 9_000))
    }
}
