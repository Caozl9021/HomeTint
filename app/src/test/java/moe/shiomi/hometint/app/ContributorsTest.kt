// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import java.io.File
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * About's contributors: only a GitHub repository's address is asked about, GitHub's answer without the author and bots,
 * avatars from GitHub's avatar host only, and GitHub asked at most once a week (a request without an answer doesn't
 * count).
 */
class ContributorsTest {
    private val repo = "https://github.com/ShiomiMio/HomeTint"
    private val ctx = TestContext()

    @After
    fun cleanUp() {
        ctx.delete()
    }

    @Test
    fun repositoryAddresses() {
        assertEquals("ShiomiMio/HomeTint", Contributors.repoPath(repo))
        assertEquals("ShiomiMio/HomeTint", Contributors.repoPath("$repo/"))
        assertEquals("ShiomiMio/HomeTint", Contributors.repoPath("$repo.git"))
        assertEquals("a-b/c.d_e", Contributors.repoPath("https://github.com/a-b/c.d_e"))
        for (bad in listOf(
            "", " ", "github.com/a/b", "http://github.com/a/b", "https://gitlab.com/a/b", "https://github.com.example.org/a/b",
            "https://github.com/a", "https://github.com/a/b/c", "https://github.com//b", "https://user@github.com/a/b",
            "https://github.com:8443/a/b", "https://github.com/a/b?tab=x", "https://github.com/a/b#x", "https://github.com/-a/b",
            "https://github.com/a/..", "https://github.com/a%2Fb/c", "https://github.com/${"a".repeat(40)}/b", "file:///a/b",
        )) assertNull(bad, Contributors.repoPath(bad))
    }

    @Test
    fun answerWithoutAuthorAndBots() {
        val people = Contributors.parse(
            """[
              {"login":"ShiomiMio","id":1,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/1?v=4"},
              {"login":"alice","id":2,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/2?v=4"},
              {"login":"dependabot[bot]","id":3,"type":"Bot","avatar_url":"https://avatars.githubusercontent.com/in/29110?v=4"},
              {"login":"renovate-bot","id":4,"type":"Bot","avatar_url":"https://avatars.githubusercontent.com/u/4?v=4"},
              {"login":"shiomimio","id":5,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/5?v=4"},
              {"login":"bob-2","id":6,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/6?v=4"},
              {"login":"alice","id":2,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/2?v=4"},
              {"login":"evil","id":7,"type":"User","avatar_url":"https://example.org/u/7.png"},
              {"login":"<script>","id":8,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/8?v=4"},
              {"login":"noid","type":"User","avatar_url":"https://avatars.githubusercontent.com/u/9?v=4"},
              {"login":"plain","id":10,"type":"User","avatar_url":"http://avatars.githubusercontent.com/u/10?v=4"},
              "not an object",
              {"login":"carol","id":11,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/11?v=4"}
            ]""",
            author = "ShiomiMio",
        )
        assertEquals(listOf("alice", "bob-2", "carol"), people.map { it.login })
        assertEquals("https://github.com/bob-2", people[1].profile)
        assertTrue(Contributors.parse("{\"message\":\"Not Found\"}", "ShiomiMio").isEmpty())
        assertTrue(Contributors.parse("", "ShiomiMio").isEmpty())
        assertTrue(Contributors.parse("[]", "ShiomiMio").isEmpty())
        assertFalse(Contributors.listed("someone[bot]", "User", "ShiomiMio"))
        assertFalse(Contributors.listed("helper", "bot", "ShiomiMio"))
        assertTrue(Contributors.listed("helper", "User", "ShiomiMio"))
    }

    @Test
    fun aPageAtMost() {
        val json = (1..150).joinToString(",", "[", "]") {
            """{"login":"user$it","id":$it,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/$it?v=4"}"""
        }
        assertEquals(100, Contributors.parse(json, "ShiomiMio").size)
    }

    @Test
    fun avatarsFromGitHubsAvatarHostOnly() {
        assertEquals("https://avatars.githubusercontent.com/u/2?v=4&s=160", Contributors.avatarUrl("https://avatars.githubusercontent.com/u/2?v=4").toString())
        assertEquals("https://avatars.githubusercontent.com/u/2?v=4&s=96", Contributors.avatarUrl("https://avatars.githubusercontent.com/u/2?s=460&v=4", 96).toString())
        assertEquals("https://avatars.githubusercontent.com/u/2?s=160", Contributors.avatarUrl("https://avatars.githubusercontent.com/u/2").toString())
        assertEquals("https://github.com/alice.png?s=160", Contributors.avatarUrl("https://github.com/alice.png?size=40").toString())
        for (bad in listOf(
            "", "http://avatars.githubusercontent.com/u/2", "https://example.org/u/2", "https://avatars.githubusercontent.com.example.org/u/2",
            "https://user@avatars.githubusercontent.com/u/2", "https://avatars.githubusercontent.com:8443/u/2", "file:///data/data/x",
            "https://avatars.githubusercontent.com/u/2#x",
        )) assertNull(bad, Contributors.avatarUrl(bad))
        val api = URL("https://api.github.com/repos/a/b/contributors")
        assertEquals("https://api.github.com/repositories/1/contributors", Contributors.nextHop(api, "/repositories/1/contributors", setOf("api.github.com")).toString())
        assertNull(Contributors.nextHop(api, "https://example.org/x", setOf("api.github.com")))
        assertNull(Contributors.nextHop(api, null, setOf("api.github.com")))
    }

    @Test
    fun weekly() {
        val week = 7L * 24 * 60 * 60 * 1000
        assertTrue(Contributors.due(1_000, null))
        assertFalse(Contributors.due(1_000 + week - 1, 1_000))
        assertTrue(Contributors.due(1_000 + week, 1_000))
        // (The clock set back before the last time: asked again, then a week from then.)
        assertTrue(Contributors.due(500, 1_000))
    }

    /** GitHub as a map of answers by address; every request is recorded with the ETag it carried. */
    private class FakeGitHub : Contributors.Get {
        val answers = HashMap<String, (String?) -> Contributors.Answer?>()
        val asked = ArrayList<Pair<String, String?>>()

        override fun get(url: URL, etag: String?, maxBytes: Int): Contributors.Answer? {
            asked += url.toString() to etag
            val answer = answers[url.toString()] ?: return Contributors.Answer(404, null, null, null)
            return answer(etag)
        }
    }

    private val list = "https://api.github.com/repos/ShiomiMio/HomeTint/contributors?per_page=100"
    private val people = """[
      {"login":"ShiomiMio","id":1,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/1?v=4"},
      {"login":"alice","id":2,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/2?v=4"},
      {"login":"github-actions[bot]","id":3,"type":"Bot","avatar_url":"https://avatars.githubusercontent.com/in/15368?v=4"},
      {"login":"bob","id":6,"type":"User","avatar_url":"https://avatars.githubusercontent.com/u/6?v=4"}
    ]"""

    private fun ok(body: String, etag: String) = Contributors.Answer(200, etag, null, body.toByteArray())
    private fun cache() = File(ctx.cacheDir, "contributors")
    private fun refresh(github: FakeGitHub, now: Long, url: String = repo) =
        Contributors.refresh(ctx, "ShiomiMio", url, now, github, isImage = { true })

    @Test
    fun onlyGitHubRepositoriesAreAskedAbout() {
        val github = FakeGitHub()
        assertFalse(refresh(github, 1_000, url = ""))
        assertFalse(refresh(github, 1_000, url = "https://gitlab.com/ShiomiMio/HomeTint"))
        assertTrue(github.asked.isEmpty())
        assertTrue(Contributors.cached(ctx, "ShiomiMio", "").isEmpty())
    }

    @Test
    fun loadedOnceAWeekWithETags() {
        val day = 24L * 60 * 60 * 1000
        val github = FakeGitHub()
        github.answers[list] = { tag -> if (tag == "\"l1\"") Contributors.Answer(304, null, null, null) else ok(people, "\"l1\"") }
        github.answers["https://avatars.githubusercontent.com/u/2?v=4&s=160"] = { tag -> if (tag == "\"a2\"") Contributors.Answer(304, null, null, null) else ok("png2", "\"a2\"") }
        github.answers["https://avatars.githubusercontent.com/u/6?v=4&s=160"] = { tag -> if (tag == "\"a6\"") Contributors.Answer(304, null, null, null) else ok("png6", "\"a6\"") }

        // First time: the list, then each listed person's avatar (not the author's, not the bot's).
        assertTrue(refresh(github, 10 * day))
        assertEquals(listOf(list, "https://avatars.githubusercontent.com/u/2?v=4&s=160", "https://avatars.githubusercontent.com/u/6?v=4&s=160"), github.asked.map { it.first })
        assertEquals(listOf("alice", "bob"), Contributors.cached(ctx, "ShiomiMio", repo).map { it.login })
        assertEquals("png2", File(cache(), "2").readText())

        // Within the week: shown from the cache, GitHub not asked.
        github.asked.clear()
        assertFalse(refresh(github, 16 * day))
        assertTrue(github.asked.isEmpty())

        // A week on: asked again with the ETags; nothing changed.
        assertFalse(refresh(github, 17 * day))
        assertEquals(listOf(list to "\"l1\"", "https://avatars.githubusercontent.com/u/2?v=4&s=160" to "\"a2\"", "https://avatars.githubusercontent.com/u/6?v=4&s=160" to "\"a6\""), github.asked)
        assertEquals(17 * day, Contributors.read(ctx)?.checked)
        assertEquals(listOf("alice", "bob"), Contributors.cached(ctx, "ShiomiMio", repo).map { it.login })

        // Another repository's list isn't shown for this one.
        assertTrue(Contributors.cached(ctx, "ShiomiMio", "https://github.com/ShiomiMio/Other").isEmpty())
    }

    @Test
    fun noAnswerIsTriedAgainAnyAnswerCounts() {
        val day = 24L * 60 * 60 * 1000
        val github = FakeGitHub()
        val avatar2 = "https://avatars.githubusercontent.com/u/2?v=4&s=160"
        val avatar6 = "https://avatars.githubusercontent.com/u/6?v=4&s=160"
        github.answers[list] = { null }
        assertFalse(refresh(github, day))
        assertNull(Contributors.read(ctx))
        assertEquals(1, github.asked.size)

        // (Answered at last; the avatar host doesn't answer: the list is kept, and the week doesn't count yet.)
        github.answers[list] = { tag -> if (tag == "\"l1\"") Contributors.Answer(304, null, null, null) else ok(people, "\"l1\"") }
        github.answers[avatar2] = { null }
        assertTrue(refresh(github, 2 * day))
        assertEquals(listOf("alice", "bob"), Contributors.cached(ctx, "ShiomiMio", repo).map { it.login })
        assertEquals(3, github.asked.size)
        assertFalse(File(cache(), "2").exists())

        // The avatars are asked for again the next time, not a week later.
        github.answers[avatar2] = { tag -> if (tag == "\"a2\"") Contributors.Answer(304, null, null, null) else ok("png2", "\"a2\"") }
        github.answers[avatar6] = { tag -> if (tag == "\"a6\"") Contributors.Answer(304, null, null, null) else ok("png6", "\"a6\"") }
        github.asked.clear()
        assertTrue(refresh(github, 3 * day))
        assertEquals(listOf(list, avatar2, avatar6), github.asked.map { it.first })
        assertEquals("png2", File(cache(), "2").readText())
        assertEquals(3 * day, Contributors.read(ctx)?.checked)

        // A rate limit is an answer: the list stays, asked again in a week.
        github.answers[list] = { Contributors.Answer(403, null, null, null) }
        assertFalse(refresh(github, 10 * day))
        assertEquals(listOf("alice", "bob"), Contributors.cached(ctx, "ShiomiMio", repo).map { it.login })
        github.asked.clear()
        assertFalse(refresh(github, 11 * day))
        assertTrue(github.asked.isEmpty())
    }

    /** A cache that can't be written (here: its folder is a file) leaves what was there; refresh never throws. */
    @Test
    fun aFullDiskEndsNothing() {
        val github = FakeGitHub()
        github.answers[list] = { ok(people, "\"l1\"") }
        github.answers["https://avatars.githubusercontent.com/u/2?v=4&s=160"] = { ok("png2", "\"a2\"") }
        github.answers["https://avatars.githubusercontent.com/u/6?v=4&s=160"] = { ok("png6", "\"a6\"") }
        cache().writeText("not a folder")
        assertFalse(refresh(github, 0))
        assertNull(Contributors.read(ctx))
        assertEquals("not a folder", cache().readText())
    }

    @Test
    fun goneRepositoryEmptiesTheList() {
        val github = FakeGitHub()
        github.answers[list] = { ok(people, "\"l1\"") }
        github.answers["https://avatars.githubusercontent.com/u/2?v=4&s=160"] = { ok("png2", "\"a2\"") }
        github.answers["https://avatars.githubusercontent.com/u/6?v=4&s=160"] = { ok("png6", "\"a6\"") }
        assertTrue(refresh(github, 0))
        github.answers[list] = { Contributors.Answer(404, null, null, null) }
        assertTrue(refresh(github, 8L * 24 * 60 * 60 * 1000))
        assertTrue(Contributors.cached(ctx, "ShiomiMio", repo).isEmpty())
        assertEquals(listOf("list.json"), cache().list()?.toList())
    }

    @Test
    fun redirectsStayOnGitHub() {
        val github = FakeGitHub()
        github.answers[list] = { Contributors.Answer(301, null, "https://example.org/contributors", null) }
        assertFalse(refresh(github, 0))
        assertEquals(1, github.asked.size)
        assertTrue(Contributors.cached(ctx, "ShiomiMio", repo).isEmpty())

        // (A renamed repository: GitHub's own redirect is followed.)
        val moved = "https://api.github.com/repositories/42/contributors?per_page=100"
        github.answers[list] = { Contributors.Answer(301, null, moved, null) }
        github.answers[moved] = { ok(people, "\"l2\"") }
        assertTrue(refresh(github, 8L * 24 * 60 * 60 * 1000))
        assertEquals(listOf("alice", "bob"), Contributors.cached(ctx, "ShiomiMio", repo).map { it.login })
    }

    @Test
    fun cacheFileIsCheckedAgain() {
        val text = Contributors.encode(Contributors.Cached("ShiomiMio/HomeTint", 5, "\"e\"", listOf(
            Contributors.Person("alice", 2, "https://avatars.githubusercontent.com/u/2?v=4", "\"a\""),
            Contributors.Person("bad name", 3, "https://avatars.githubusercontent.com/u/3?v=4"),
            Contributors.Person("eve", 4, "https://example.org/4.png"),
        )))
        val back = Contributors.decode(text)!!
        assertEquals(listOf("alice"), back.people.map { it.login })
        assertEquals("\"a\"", back.people[0].etag)
        assertEquals(5L, back.checked)
        assertNull(Contributors.decode(text.replace("ShiomiMio/HomeTint", "../etc")))
        assertNull(Contributors.decode("not json"))
    }
}
