// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import moe.shiomi.hometint.format.Contacts.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactsTest {
    @Test
    fun userNamesComeFromWhateverWasPasted() {
        for (s in listOf("shiomi_mio", "@shiomi_mio", "t.me/shiomi_mio", "https://t.me/shiomi_mio", "https://telegram.me/shiomi_mio/", " @shiomi_mio "))
            assertEquals(s, "shiomi_mio", Contacts.clean(Kind.TELEGRAM, s))
        for (s in listOf("ShiomiMio", "@ShiomiMio", "x.com/ShiomiMio", "https://twitter.com/ShiomiMio?s=21", "https://www.x.com/ShiomiMio"))
            assertEquals(s, "ShiomiMio", Contacts.clean(Kind.X, s))
        assertEquals("12345678", Contacts.clean(Kind.COOLAPK, "https://www.coolapk.com/u/12345678"))
        assertEquals("12345678", Contacts.clean(Kind.COOLAPK, "12345678"))
    }

    @Test
    fun valuesThatAreNotOneAreRefused() {
        assertNull(Contacts.clean(Kind.TELEGRAM, "abc"))           // Telegram: 5 to 32 characters
        assertNull(Contacts.clean(Kind.TELEGRAM, "1abcdef"))       // starting with a letter
        assertNull(Contacts.clean(Kind.TELEGRAM, "t.me/joinchat/x y"))
        assertNull(Contacts.clean(Kind.X, "this_name_is_too_long"))
        assertNull(Contacts.clean(Kind.QQ, "01234"))
        assertNull(Contacts.clean(Kind.QQ, "12a45"))
        assertNull(Contacts.clean(Kind.WECHAT, "wx id"))
        assertNull(Contacts.clean(Kind.COOLAPK, "someone"))
        assertNull(Contacts.clean(Kind.EMAIL, "not an address"))
        assertNull(Contacts.clean(Kind.LINK, "http://example.org"))
        assertNull(Contacts.clean(Kind.LINK, "javascript:alert(1)"))
        assertNull(Contacts.clean(Kind.TEXT, " ​ "))
        assertNull(Contacts.clean(Kind.EMAIL, null))
    }

    @Test
    fun shownAndOpenedAsEachKindIs() {
        assertEquals("@shiomi_mio", Contacts.shown(Kind.TELEGRAM, "shiomi_mio"))
        assertEquals("https://t.me/shiomi_mio", Contacts.link(Kind.TELEGRAM, "shiomi_mio"))
        assertEquals("@ShiomiMio", Contacts.shown(Kind.X, "ShiomiMio"))
        assertEquals("https://x.com/ShiomiMio", Contacts.link(Kind.X, "ShiomiMio"))
        assertEquals("https://www.coolapk.com/u/12345678", Contacts.link(Kind.COOLAPK, "12345678"))
        assertEquals("mailto:mio@shiomi.moe", Contacts.link(Kind.EMAIL, Contacts.clean(Kind.EMAIL, "mailto:mio@shiomi.moe")!!))
        assertEquals("shiomi.moe/about", Contacts.shown(Kind.LINK, "https://shiomi.moe/about/"))
        // Copied, not opened: there is no page to open for them.
        assertNull(Contacts.link(Kind.WECHAT, "shiomi_mio"))
        assertNull(Contacts.link(Kind.QQ, "12345"))
        assertNull(Contacts.link(Kind.TEXT, "@mio:matrix.org"))
        assertEquals(Kind.LINK, Contacts.customKind(" https://example.org"))
        assertEquals(Kind.TEXT, Contacts.customKind("@mio:matrix.org"))
        assertEquals(Kind.WECHAT, Kind.of("wechat"))
        assertNull(Kind.of("phone"))
    }

    @Test
    fun entriesNeedWhatTheirKindNeeds() {
        assertEquals(Contacts.Entry(Kind.TELEGRAM, "", "shiomi_mio"), Contacts.entry("telegram", "ignored", "@shiomi_mio"))
        assertEquals(Contacts.Entry(Kind.LINK, "", "https://shiomi.moe/"), Contacts.entry("link", null, "https://shiomi.moe/"))
        assertEquals(Contacts.Entry(Kind.TEXT, "Matrix", "@mio:matrix.org"), Contacts.entry("text", " Matrix ", "@mio:matrix.org"))
        // Text says nothing without its name; unknown kinds and bad values are dropped.
        assertNull(Contacts.entry("text", "", "@mio:matrix.org"))
        assertNull(Contacts.entry("phone", "", "123"))
        assertNull(Contacts.entry("qq", "", "abc"))
    }

    @Test
    fun aLineSaysWhatItCan() {
        assertEquals(Contacts.Entry(Kind.TELEGRAM, "", "shiomi_mio"), Contacts.guess("https://t.me/shiomi_mio"))
        assertEquals(Contacts.Entry(Kind.X, "", "ShiomiMio"), Contacts.guess("twitter.com/ShiomiMio"))
        assertEquals(Contacts.Entry(Kind.COOLAPK, "", "123"), Contacts.guess("https://www.coolapk.com/u/123"))
        assertEquals(Contacts.Entry(Kind.LINK, "", "https://shiomi.moe/"), Contacts.guess("https://shiomi.moe/"))
        assertEquals(Contacts.Entry(Kind.EMAIL, "", "mio@shiomi.moe"), Contacts.guess("mio@shiomi.moe"))
        assertNull(Contacts.guess("wxid_12345"))
        assertNull(Contacts.guess("http://example.org"))
        assertNull(Contacts.guess("https://t.me/ab"))
    }
}
