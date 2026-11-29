// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings app's own choices: what a backup writes, what a restore takes from one, and the community switch. */
class UiPrefsTest {
    private val ctx = TestContext()

    @After
    fun tearDown() {
        UiPrefs.setCommunity(ctx, true)
        ctx.delete()
    }

    @Test
    fun everyChoiceComesBack() {
        for (n in NightMode.entries) for (c in ColorMode.entries) for (s in SchemeStyle.entries) for (on in listOf(true, false)) {
            val choices = UiPrefs.Choices(n, c, s, on)
            val text = choices.toJson().toString()
            assertEquals(choices, UiPrefs.Choices.from(JSONObject(text)))
        }
    }

    @Test
    fun backupKeysStayTheSame() {
        // Backups made by this version are read by later ones: the names are part of the format.
        val o = UiPrefs.Choices(NightMode.DARK, ColorMode.SPEC_2025, SchemeStyle.VIBRANT, false).toJson()
        assertEquals("DARK", o.getString("night_mode"))
        assertEquals("2025", o.getString("color_mode"))
        assertEquals("vibrant", o.getString("scheme_style"))
        assertEquals(false, o.getBoolean("community"))
        assertEquals(4, o.length())
    }

    @Test
    fun unknownOrMissingValuesAreLeftAsTheyAre() {
        assertEquals(UiPrefs.Choices(null, null, null, null), UiPrefs.Choices.from(JSONObject()))
        // A newer HomeTint's values, wrong cases and wrong types.
        val o = JSONObject().put("night_mode", "dark").put("color_mode", "2030").put("scheme_style", 3).put("community", "yes")
        assertEquals(UiPrefs.Choices(null, null, null, null), UiPrefs.Choices.from(o))
        // Only a real boolean switches the community: "false", 0 or null don't count either way.
        for (v in listOf<Any>("false", "true", 0, 1, JSONObject.NULL)) {
            assertNull(v.toString(), UiPrefs.Choices.from(JSONObject().put("community", v)).community)
        }
        // A partial backup changes only what it has.
        assertEquals(UiPrefs.Choices(NightMode.LIGHT, null, null, null), UiPrefs.Choices.from(JSONObject().put("night_mode", "LIGHT")))
    }

    @Test
    fun currentChoicesAreWhatABackupWrites() {
        UiPrefs.setCommunity(ctx, false)
        val o = UiPrefs.toJson()
        assertEquals(false, o.getBoolean("community"))
        assertEquals(UiPrefs.night.name, o.getString("night_mode"))
        assertEquals(UiPrefs.colorMode.key, o.getString("color_mode"))
        assertEquals(UiPrefs.style.key, o.getString("scheme_style"))
    }

    @Test
    fun communitySwitchIsOnUntilSwitchedOffAndRemembered() {
        UiPrefs.load(ctx)
        assertTrue(UiPrefs.community)
        assertTrue(CommunityFeature.enabled)
        UiPrefs.setCommunity(ctx, false)
        assertFalse(CommunityFeature.enabled)
        // A new start reads it back (another install's preferences first, so the value really comes from the file).
        val other = TestContext()
        UiPrefs.load(other)
        other.delete()
        assertTrue(UiPrefs.community)
        UiPrefs.load(ctx)
        assertFalse(UiPrefs.community)
    }
}
