// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The avatar follows GitHub's redirect to its avatar host, over https, and nothing else. */
class AuthorAvatarTest {
    private val base = URL("https://github.com/ShiomiMio.png?size=288")

    @Test
    fun followsGitHubsAvatarHost() {
        val next = AuthorAvatar.nextHop(base, "https://avatars.githubusercontent.com/u/1?v=4&size=288")
        assertEquals("avatars.githubusercontent.com", next?.host)
        assertEquals("https://github.com/other.png", AuthorAvatar.nextHop(base, "/other.png").toString())
    }

    @Test
    fun refusesEverythingElse() {
        assertNull(AuthorAvatar.nextHop(base, null))
        assertNull(AuthorAvatar.nextHop(base, ""))
        assertNull(AuthorAvatar.nextHop(base, "http://avatars.githubusercontent.com/u/1"))
        assertNull(AuthorAvatar.nextHop(base, "https://example.org/a.png"))
        assertNull(AuthorAvatar.nextHop(base, "https://avatars.githubusercontent.com.example.org/a.png"))
        assertNull(AuthorAvatar.nextHop(base, "https://user@avatars.githubusercontent.com/a.png"))
        assertNull(AuthorAvatar.nextHop(base, "file:///data/data/x"))
    }
}
