// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import moe.shiomi.hometint.format.Safe
import moe.shiomi.hometint.format.Search
import moe.shiomi.hometint.server.Server.Companion.esc
import java.net.URLEncoder
import java.text.Collator
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The community in a browser (docs/COMMUNITY.md §4.1): the catalog, searched and sorted as in the app; a page for each
 * library with its picture, details and download; a page for each uploader with their libraries and ways to be
 * supported. Read only: uploading,
 * likes and reports stay in the app, which checks an upload before it is sent. Plain HTML and one stylesheet
 * (web.css): no script, nothing from other sites; the text in the browser's language. [base] is the server's own
 * path ("/" usually), so it works below a path too.
 */
internal class Web(private val messages: Messages, private val base: String, private val cssVersion: String = "") {
    /** A page's language: its text (escaped), plurals, dates and the order names sort in. */
    inner class Lang(val tag: String) {
        val locale: Locale = Locale.forLanguageTag(tag)
        val rtl = tag in Messages.RTL
        fun t(key: String, vararg args: String) = esc(messages.text(tag, key, *args))
        fun p(key: String, n: Number) = esc(messages.plural(tag, key, n.toLong()))
        fun date(ms: Long): String =
            esc(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC)))
    }

    /**
     * A library as the pages show it: with its likes, its uploader's ways to be supported and the name they chose
     * ([ownerName], empty: their GitHub user name is shown).
     */
    class Item(val lib: Library, val likes: Int, val support: List<SupportEntry>, val ownerName: String = "")

    private fun title(l: Library, locale: Locale) = Safe.pickLanguage(l.translations.keys, locale)?.let { l.translations[it]?.name } ?: l.name
    private fun about(l: Library, locale: Locale) = Safe.pickLanguage(l.translations.keys, locale)?.let { l.translations[it]?.description } ?: l.description

    /** Who uploaded it, as they are shown: the name they chose, else "@" and their GitHub user name. */
    private fun who(i: Item) = i.ownerName.ifEmpty { "@" + i.lib.owner }

    /** The catalog: [query] searched for (as the app searches), sorted by [sort] ("new", "likes" or "name"). */
    fun catalog(lang: Lang, all: List<Item>, query: String, sort: String): String {
        val terms = Search.terms(query)
        val found = all.filter { i ->
            terms.isEmpty() || Search.matches(terms, Search.haystack(listOf(i.lib.name, i.lib.description, i.lib.author, "@" + i.lib.owner, i.ownerName, i.lib.license) +
                i.lib.translations.values.flatMap { listOf(it.name, it.description) }))
        }
        val collator = Collator.getInstance(lang.locale)
        val sorted = when (sort) {
            "likes" -> found.sortedByDescending { it.likes }
            "name" -> found.sortedWith(compareBy(collator) { title(it.lib, lang.locale) })
            else -> found.sortedByDescending { it.lib.updated }
        }
        val q = query.take(Search.MAX_QUERY)
        fun link(s: String): String {
            val params = listOfNotNull("sort=$s".takeIf { s != "new" }, q.takeIf { it.isNotEmpty() }?.let { "q=" + enc(it) })
            return if (params.isEmpty()) base else base + "?" + params.joinToString("&")
        }
        val chips = listOf("new" to "community_sort_new", "likes" to "community_sort_likes", "name" to "community_sort_name").joinToString("") { (key, label) ->
            val on = key == sort
            """<a class="chip" href="${esc(link(key))}"${if (on) " aria-current=\"true\"" else ""}>${if (on) WebIcons.svg(WebIcons.CHECK) else ""}${lang.t(label)}</a>"""
        }
        val list = if (sorted.isEmpty()) {
            """<p class="empty">${lang.t(if (all.isEmpty()) "community_empty" else "no_matching_libraries")}</p>"""
        } else cards(lang, sorted, showOwner = true)
        return """<main class="page">
<header class="head"><h1 class="title">${lang.t("community")}</h1>
<form class="search" role="search" action="${esc(base)}" method="get"><label>${WebIcons.svg(WebIcons.SEARCH)}<input type="search" name="q" value="${esc(q)}" placeholder="${lang.t("community_search")}" aria-label="${lang.t("community_search")}" maxlength="${Search.MAX_QUERY}" enterkeyhint="search"></label>${if (sort != "new") "<input type=\"hidden\" name=\"sort\" value=\"${esc(sort)}\">" else ""}</form></header>
<nav class="chips" aria-label="${lang.t("libraries")}">$chips</nav>
$list
${footer(lang)}
</main>"""
    }

    private fun cards(lang: Lang, items: List<Item>, showOwner: Boolean) =
        "<ul class=\"libraries\">" + items.joinToString("") { i -> "<li>" + card(lang, i, showOwner) + "</li>" } + "</ul>"

    /** One library in a list: its cover, name, who uploaded it and its likes (the rest is on its page). */
    private fun card(lang: Lang, i: Item, showOwner: Boolean): String {
        val l = i.lib
        val meta = listOfNotNull(esc(who(i)).takeIf { showOwner }, lang.p("community_likes", i.likes)).joinToString(" · ")
        return """<a class="item" href="${esc(base)}library/${esc(l.id)}">${cover(l, "cover")}<span class="text"><span class="name">${esc(title(l, lang.locale))}</span><span class="meta">$meta</span></span></a>"""
    }

    private fun counts(lang: Lang, l: Library): List<String> = buildList {
        if (l.mono > 0 || l.color == 0) add(lang.p("mono_count", l.mono))
        if (l.color > 0) add(lang.p("color_count", l.color))
    }

    /**
     * The library's picture: its cover when it has one, else up to four of its icons in a 2 × 2 grid (as the app makes
     * one); a Monet icon (a white glyph) drawn on a tinted plate as the app themes it.
     */
    private fun cover(l: Library, cls: String): String {
        if (l.previews.isEmpty()) return "<span class=\"$cls\"></span>"
        val kinds = l.previews.indices.map { l.previewKinds.getOrNull(it) ?: "color" }
        fun picture(file: String, kind: String, own: String): String {
            val img = """<img src="${esc(base)}files/${esc(file)}" alt="" loading="lazy" decoding="async">"""
            return if (kind == "mono") "<span class=\"$own mono\">$img</span>" else "<span class=\"$own\">$img</span>"
        }
        if (kinds[0] == "cover" || l.previews.size == 1) return picture(l.previews[0], kinds[0], cls)
        return "<span class=\"$cls grid\">" + l.previews.take(4).zip(kinds).joinToString("") { (f, k) -> picture(f, k, "cell") } + "</span>"
    }

    /** One library's page. */
    fun library(lang: Lang, i: Item): String {
        val l = i.lib
        val name = esc(title(l, lang.locale))
        val description = esc(about(l, lang.locale)).replace("\n", "<br>")
        val rows = buildList {
            add(lang.t("srv_uploader") to """<a href="${esc(base)}user/${esc(l.owner)}">${esc(who(i))}</a>""")
            if (l.author.isNotEmpty()) add(lang.t("library_author") to esc(l.author))
            if (l.version.isNotEmpty()) add(lang.t("library_version") to esc(l.version))
            if (l.license.isNotEmpty()) add(lang.t("library_license") to esc(l.license))
            add(lang.t("srv_icons") to counts(lang, l).joinToString(" · "))
            add(lang.t("srv_size") to size(l.size))
            add(lang.t("srv_updated") to lang.date(l.updated))
            l.homepage?.let { add(lang.t("library_homepage") to """<a href="${esc(it)}" rel="noopener noreferrer nofollow ugc">${esc(it.removePrefix("https://").removeSuffix("/"))}</a>""") }
        }
        val details = rows.joinToString("", "<dl class=\"list\">", "</dl>") { (k, v) -> "<div class=\"row\"><div class=\"pair\"><dt>$k</dt><dd>$v</dd></div></div>" }
        // (Wide windows: the library on the start side, its details beside it.)
        return """<main class="page detail">
<a class="back" href="${esc(base)}" aria-label="${lang.t("back")}">${WebIcons.svg(WebIcons.BACK, mirrored = true)}</a>
<h1 class="title">$name</h1>
<div class="columns"><div class="primary">
<section class="hero">${cover(l, "cover large")}<div><p class="byline">${lang.p("community_likes", i.likes)}</p><p class="about">$description</p></div></section>
<div class="actions"><a class="button" href="${esc(base)}files/${esc(l.sha256)}.zip" download="${esc(fileName(l))}">${WebIcons.svg(WebIcons.DOWNLOAD)}${lang.t("download")} · ${size(l.size)}</a></div>
<p class="hint">${lang.t("srv_import_hint")}</p>
${support(lang, i.support)}
</div><aside class="secondary">
$details
</aside></div>
${footer(lang)}
</main>"""
    }

    /** An uploader's page: the name they chose, their GitHub account, how to support them, their public libraries. */
    fun user(lang: Lang, items: List<Item>): String {
        val first = items.first()
        val login = first.lib.owner
        val title = esc(who(first))
        // (A local account, added by the operator, has no GitHub user to link to.)
        val rows = if (first.lib.ownerId <= 0) "" else
            """<dl class="list"><div class="row"><div class="pair"><dt>GitHub</dt><dd><a href="https://github.com/${esc(login)}" rel="noopener noreferrer nofollow">@${esc(login)}</a></dd></div></div></dl>"""
        val sorted = items.sortedByDescending { it.lib.updated }
        // (Wide windows: who they are and how to support them on the side, their libraries in the main column.)
        return """<main class="page detail">
<a class="back" href="${esc(base)}" aria-label="${lang.t("back")}">${WebIcons.svg(WebIcons.BACK, mirrored = true)}</a>
<h1 class="title">$title</h1>
<div class="columns reverse"><div class="primary">
<h2 class="group">${lang.t("libraries")}</h2>
${cards(lang, sorted, showOwner = false)}
</div><aside class="secondary">
$rows
${support(lang, first.support)}
</aside></div>
${footer(lang)}
</main>"""
    }

    /** How to support an uploader: pages open, addresses can be selected and copied, codes are shown to scan. */
    private fun support(lang: Lang, entries: List<SupportEntry>): String = if (entries.isEmpty()) "" else {
        "<h2 class=\"group\">${lang.t("community_tip")}</h2><ul class=\"list\">" + entries.joinToString("") { e ->
            when (e.kind) {
                "page" -> """<li class="row">${WebIcons.svg(WebIcons.SUPPORT)}<div class="pair"><a class="label" href="${esc(e.value)}" rel="noopener noreferrer nofollow ugc">${esc(e.label)}</a><span class="meta">${esc(host(e.value))}</span></div></li>"""
                "address" -> """<li class="row">${WebIcons.svg(WebIcons.ADDRESS, mirrored = true)}<div class="pair"><span class="label">${esc(e.label)}</span><code>${esc(e.value)}</code></div></li>"""
                else -> """<li class="row code"><span class="label">${esc(e.label)}</span><img src="${esc(base)}files/code-${esc(e.value)}.png" alt="${esc(e.label)}" width="240" height="240" loading="lazy" decoding="async"></li>"""
            }
        } + "</ul>"
    }

    private fun footer(lang: Lang) =
        """<footer class="foot"><p>${lang.t("community_notice")}</p><p><a href="${esc(base)}privacy">${lang.t("community_privacy")}</a></p></footer>"""

    /** The page around [body]: [title], the stylesheet, the language and its direction. */
    fun page(lang: Lang, title: String, body: String): String =
        """<!doctype html><html lang="${esc(lang.tag)}" dir="${if (lang.rtl) "rtl" else "ltr"}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="color-scheme" content="light dark"><meta name="referrer" content="no-referrer"><title>${esc(title)}</title><link rel="stylesheet" href="${esc(base)}web.css?v=${esc(cssVersion)}"></head><body>$body</body></html>"""

    companion object {
        /** A download's file name: the library's name, kept to letters, digits and a few marks. */
        fun fileName(l: Library): String =
            l.name.map { if (it.isLetterOrDigit() || it in " -_().") it else '_' }.joinToString("").trim().take(80).ifEmpty { "library" } + ".zip"

        fun size(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0)
        }

        private fun host(url: String) = runCatching { java.net.URI(url).host }.getOrNull()?.removePrefix("www.").orEmpty()

        private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)
    }
}
