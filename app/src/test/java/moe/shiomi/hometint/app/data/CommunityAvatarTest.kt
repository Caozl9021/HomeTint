// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import moe.shiomi.hometint.format.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Profile pictures and payment codes kept as text, as a server sends them (docs/COMMUNITY.md): only an avatar file's id
 * is kept (the picture is always fetched from the source in use and checked against it), and anything else is dropped.
 */
class CommunityAvatarTest {
    private val source = "https://icons.example.org/"
    private val sha = "0b7d" + "a1".repeat(30)
    private val other = "c0ffee" + "0".repeat(58)
    private fun url(id: String) = source + "files/avatar-$id.png"

    @Test
    fun avatarAddresses() {
        assertEquals(sha, Community.avatarId(source, url(sha)))
        // (A catalog may name https files elsewhere, a CDN: only the id is kept; the picture comes from the source.)
        assertEquals(sha, Community.avatarId(source, "https://cdn.example.net/hometint/files/avatar-$sha.png"))
        // (A local test server over http: its own files only.)
        assertEquals(sha, Community.avatarId("http://127.0.0.1:8788/", "http://127.0.0.1:8788/files/avatar-$sha.png"))
        for (bad in listOf(
            null, "", "http://evil.example/files/avatar-$sha.png", source + "files/code-$sha.png", source + "files/$sha.zip",
            source + "files/avatar-${sha.uppercase()}.png", source + "files/avatar-$sha.png.exe", source + "files/avatar-${sha.take(63)}.png",
            "https://user@icons.example.org/files/avatar-$sha.png", url(sha) + "\n", "javascript:alert(1)", "files/avatar-$sha.png",
        )) assertNull(bad, Community.avatarId(source, bad))
        assertEquals(url(sha), Community.avatarUrl(source, sha))
    }

    @Test
    fun catalogEntries() {
        fun entry(id: String, avatar: Any?) = mapOf(
            "id" to id, "name" to "Library $id", "sha256" to "f".repeat(64), "size" to 1000, "url" to source + "files/${"f".repeat(64)}.zip",
            "owner" to "mio", "ownerAvatar" to avatar,
            "support" to listOf(
                mapOf("kind" to "qr", "label" to "Alipay", "value" to "https://qr.alipay.com/fkx12345 merchant"),
                mapOf("kind" to "qr", "label" to "Broken", "value" to "line\nbreak"),
                mapOf("kind" to "qr", "label" to "Long", "value" to "x".repeat(1025)),
                mapOf("kind" to "code", "label" to "WeChat", "value" to sha),
            ),
        )
        val catalog = Json.write(mapOf("format" to 1, "name" to "Test", "libraries" to listOf(
            entry("a", url(sha)), entry("b", null), entry("c", "http://evil.example/files/avatar-$sha.png"),
        )))
        val c = Community.parse(source, catalog.toByteArray())
        assertEquals(listOf(sha, null, null), c.entries.map { it.ownerAvatar })
        val support = c.entries.first().support
        assertEquals(listOf(PackSupport.Entry(PackSupport.Kind.QR, "Alipay", "https://qr.alipay.com/fkx12345 merchant"),
            PackSupport.Entry(PackSupport.Kind.CODE, "WeChat", sha)), support)
    }

    @Test
    fun authors() {
        val a = Community.author(source, mapOf("login" to "mio", "name" to "Mio", "libraries" to 3, "avatar" to url(sha)))!!
        assertEquals(sha, a.avatar)
        assertNull(Community.author(source, mapOf("login" to "mio", "avatar" to null))!!.avatar)
        assertNull(Community.author(source, mapOf("login" to "mio"))!!.avatar)
        assertNull(Community.author(source, mapOf("login" to "mio", "avatar" to 42))!!.avatar)
    }

    @Test
    fun ownPicture() {
        val a = Community.avatarOf(source, mapOf(
            "avatar" to url(sha), "avatarChoice" to "custom", "githubAvatar" to url(other), "customAvatar" to url(sha),
            "avatarLocked" to false, "avatarHidden" to false,
        ))
        assertEquals(Community.Avatar(shown = sha, choice = "custom", github = other, custom = sha), a)
        assertEquals(sha, a.chosen)
        assertEquals(other, a.copy(choice = "github").chosen)
        assertNull(a.copy(choice = "none").chosen)
        // Hidden after reports: none shown to others, the user still sees what they chose.
        val hidden = Community.avatarOf(source, mapOf("avatar" to null, "avatarChoice" to "github", "githubAvatar" to url(other), "avatarHidden" to true))
        assertNull(hidden.shown)
        assertTrue(hidden.hidden)
        assertEquals(other, hidden.chosen)
        // Removed by an administrator: nothing, whatever was chosen.
        val locked = Community.avatarOf(source, mapOf("avatar" to null, "avatarChoice" to "github", "githubAvatar" to url(other), "avatarLocked" to true))
        assertTrue(locked.locked)
        assertNull(locked.chosen)
        // From a server before pictures, or an unknown choice: GitHub's (the default), nothing else.
        assertEquals(Community.Avatar(), Community.avatarOf(source, emptyMap()))
        val odd = Community.avatarOf(source, mapOf("avatarChoice" to "javascript", "avatarLocked" to "yes", "customAvatar" to "https://evil.example/x.png"))
        assertEquals("github", odd.choice)
        assertFalse(odd.locked)
        assertNull(odd.custom)
    }
}
