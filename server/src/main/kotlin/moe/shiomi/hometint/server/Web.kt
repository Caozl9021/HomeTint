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

    /** Who is signed in on the web: their name, the form token for their changes, what they like and keep. */
    class Viewer(
        val login: String, val userId: Long, val name: String, val token: String, val liked: Set<String>, val kept: Set<String>,
        val banned: Boolean = false, val admin: Boolean = false,
        /** The authors they follow (user numbers). */
        val following: Set<Long> = emptySet(),
    ) {
        val shown get() = name.ifEmpty { "@$login" }
    }

    /**
     * An author as their page and the authors' list show them: their counts, newest library, and what they chose to say
     * about themselves ([bio], [contacts]: empty while hidden for reports); [reportable]: there is such text to report.
     */
    class Author(
        val userId: Long, val login: String, val name: String, val github: Boolean, val libraries: Int, val likes: Int,
        val downloads: Long, val followers: Int, val newest: Library?, val bio: String, val contacts: List<Contact>, val reportable: Boolean,
    ) {
        val shown get() = name.ifEmpty { "@$login" }
    }

    /** A hidden field and a form posting a change to [action], then back to [back]. */
    private fun form(v: Viewer, action: String, back: String, fields: Map<String, String>, button: String, cls: String = "button tonal"): String =
        """<form method="post" action="${esc(base)}web/${esc(action)}"><input type="hidden" name="token" value="${esc(v.token)}"><input type="hidden" name="back" value="${esc(back)}">""" +
            fields.entries.joinToString("") { (k, value) -> """<input type="hidden" name="${esc(k)}" value="${esc(value)}">""" } +
            """<button class="$cls" type="submit"${if (cls == "mi") " role=\"menuitem\"" else ""}>$button</button></form>"""

    /**
     * A library as the pages show it: with its likes, its uploader's ways to be supported and the name they chose
     * ([ownerName], empty: their GitHub user name is shown).
     */
    class Item(val lib: Library, val likes: Int, val support: List<SupportEntry>, val ownerName: String = "", val downloads: Long = 0)

    private fun title(l: Library, locale: Locale) = Safe.pickLanguage(l.translations.keys, locale)?.let { l.translations[it]?.name } ?: l.name
    private fun about(l: Library, locale: Locale) = Safe.pickLanguage(l.translations.keys, locale)?.let { l.translations[it]?.description } ?: l.description

    /** Who uploaded it, as they are shown: the name they chose, else "@" and their GitHub user name. */
    private fun who(i: Item) = i.ownerName.ifEmpty { "@" + i.lib.owner }

    /** The catalog: [query] searched for (as the app searches), sorted by [sort] ("new", "likes", "downloads" or "name"). */
    fun catalog(lang: Lang, all: List<Item>, query: String, sort: String, notice: String? = null): String {
        val terms = Search.terms(query)
        val found = all.filter { i ->
            terms.isEmpty() || Search.matches(terms, Search.haystack(listOf(i.lib.name, i.lib.description, i.lib.author, "@" + i.lib.owner, i.ownerName, i.lib.license) +
                i.lib.translations.values.flatMap { listOf(it.name, it.description) }))
        }
        val collator = Collator.getInstance(lang.locale)
        val sorted = when (sort) {
            "likes" -> found.sortedByDescending { it.likes }
            "downloads" -> found.sortedByDescending { it.downloads }
            "name" -> found.sortedWith(compareBy(collator) { title(it.lib, lang.locale) })
            else -> found.sortedByDescending { it.lib.updated }
        }
        val q = query.take(Search.MAX_QUERY)
        fun link(s: String): String {
            val params = listOfNotNull("sort=$s".takeIf { s != "new" }, q.takeIf { it.isNotEmpty() }?.let { "q=" + enc(it) })
            return if (params.isEmpty()) base else base + "?" + params.joinToString("&")
        }
        val chips = listOf("new" to "community_sort_new", "likes" to "community_sort_likes", "downloads" to "community_sort_downloads", "name" to "community_sort_name").joinToString("") { (key, label) ->
            val on = key == sort
            """<a class="chip" href="${esc(link(key))}"${if (on) " aria-current=\"true\"" else ""}>${if (on) WebIcons.svg(WebIcons.CHECK) else ""}${lang.t(label)}</a>"""
        }
        val list = if (sorted.isEmpty()) {
            """<p class="empty">${lang.t(if (all.isEmpty()) "community_empty" else "no_matching_libraries")}</p>"""
        } else cards(lang, sorted, showOwner = true)
        return """<main class="page">
<header class="head"><h1 class="title">${lang.t("community")}</h1>
<form class="search" role="search" action="${esc(base)}" method="get"><label>${WebIcons.svg(WebIcons.SEARCH)}<input type="search" name="q" value="${esc(q)}" placeholder="${lang.t("community_search")}" aria-label="${lang.t("community_search")}" maxlength="${Search.MAX_QUERY}" enterkeyhint="search"></label>${if (sort != "new") "<input type=\"hidden\" name=\"sort\" value=\"${esc(sort)}\">" else ""}</form></header>
${if (notice != null) """<p class="banner" role="note">${esc(notice).replace("\n", "<br>")}</p>""" else ""}
<nav class="chips" aria-label="${lang.t("libraries")}">$chips</nav>
<div class="actions"><a class="button tonal" href="${esc(base)}authors">${WebIcons.svg(WebIcons.PERSON)}${lang.t("community_authors")}</a></div>
$list
${footer(lang)}
</main>"""
    }

    /** The authors: [query] searched for in their names, ranked by [sort]. */
    fun authors(lang: Lang, found: List<Author>, query: String, sort: String): String {
        val q = query.take(Search.MAX_QUERY)
        fun link(s: String): String {
            val params = listOfNotNull("sort=$s".takeIf { s != "popular" }, q.takeIf { it.isNotEmpty() }?.let { "q=" + enc(it) })
            return base + "authors" + if (params.isEmpty()) "" else "?" + params.joinToString("&")
        }
        val chips = listOf("popular" to "community_sort_popular", "likes" to "community_sort_likes", "downloads" to "community_sort_downloads",
            "followers" to "community_sort_followers", "libraries" to "community_sort_libraries", "new" to "community_sort_new").joinToString("") { (key, label) ->
            val on = key == sort
            """<a class="chip" href="${esc(link(key))}"${if (on) " aria-current=\"true\"" else ""}>${if (on) WebIcons.svg(WebIcons.CHECK) else ""}${lang.t(label)}</a>"""
        }
        val list = if (found.isEmpty()) """<p class="empty">${lang.t("no_matching_authors")}</p>""" else
            "<ul class=\"libraries\">" + found.joinToString("") { a ->
                val meta = listOf("@" + esc(a.login), lang.p("library_count", a.libraries), lang.p("community_likes", a.likes), lang.p("community_downloads", a.downloads)).joinToString(" · ")
                """<li><a class="item" href="${esc(base)}user/${esc(a.login)}">${avatar(a.shown)}<span class="text"><span class="name">${esc(a.shown)}</span><span class="meta">$meta</span></span></a></li>"""
            } + "</ul>"
        return """<main class="page">
<a class="back" href="${esc(base)}" aria-label="${lang.t("back")}">${WebIcons.svg(WebIcons.BACK, mirrored = true)}</a>
<header class="head"><h1 class="title">${lang.t("community_authors")}</h1>
<form class="search" role="search" action="${esc(base)}authors" method="get"><label>${WebIcons.svg(WebIcons.SEARCH)}<input type="search" name="q" value="${esc(q)}" placeholder="${lang.t("community_authors_search")}" aria-label="${lang.t("community_authors_search")}" maxlength="${Search.MAX_QUERY}" enterkeyhint="search"></label>${if (sort != "popular") "<input type=\"hidden\" name=\"sort\" value=\"${esc(sort)}\">" else ""}</form></header>
<nav class="chips" aria-label="${lang.t("community_authors")}">$chips</nav>
$list
${footer(lang)}
</main>"""
    }

    /** A person's picture: the first letter of how they are shown, on a tinted circle (no pictures of people are kept). */
    private fun avatar(shown: String, cls: String = "avatar"): String {
        val first = shown.removePrefix("@").codePoints().findFirst().let { if (it.isPresent) String(Character.toChars(it.asInt)).uppercase() else "?" }
        return """<span class="$cls" aria-hidden="true">${esc(first)}</span>"""
    }

    /** Where the service is not offered: said plainly; the policies stay readable. */
    fun unavailable(lang: Lang): String = """<main class="page narrow">
<h1 class="title">${lang.t("err_region_unsupported")}</h1>
<p class="hint"><a href="https://db-ip.com" rel="noopener noreferrer">IP Geolocation by DB-IP</a></p>
${footer(lang)}
</main>"""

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
        val kinds = l.previews.indices.map(l::kind)
        fun picture(file: String, kind: String, own: String): String {
            val img = """<img src="${esc(base)}files/${esc(file)}" alt="" loading="lazy" decoding="async">"""
            return if (kind == "mono") "<span class=\"$own mono\">$img</span>" else "<span class=\"$own\">$img</span>"
        }
        if (kinds[0] == "cover" || l.previews.size == 1) return picture(l.previews[0], kinds[0], cls)
        return "<span class=\"$cls grid\">" + l.previews.take(4).zip(kinds).joinToString("") { (f, k) -> picture(f, k, "cell") } + "</span>"
    }

    /** One library's page. */
    fun library(lang: Lang, i: Item, viewer: Viewer? = null): String {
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
            add(lang.t("srv_downloads") to lang.p("community_downloads", i.downloads))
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
<div class="actions">${actions(lang, i, viewer)}</div>
<p class="hint">${lang.t("srv_import_hint")}</p>
${if (viewer != null && !viewer.banned && viewer.userId != l.ownerId) reportForm(lang, viewer, "report/${l.id}", "/library/${l.id}", lang.t("community_report"), listOf("copyright", "inappropriate", "broken", "other")) else ""}
${support(lang, i.support)}
</div><aside class="secondary">
$details
</aside></div>
${footer(lang)}
</main>"""
    }

    /** What a visitor can do with library [i]: download, like and keep once signed in; sign in otherwise. */
    private fun actions(lang: Lang, i: Item, v: Viewer?): String {
        val l = i.lib
        val back = "/library/${l.id}"
        val download = """<a class="button" href="${esc(base)}files/${esc(l.sha256)}.zip" download="${esc(fileName(l))}">${WebIcons.svg(WebIcons.DOWNLOAD)}${lang.t("download")} · ${size(l.size)}</a>"""
        // (Liking and keeping are for signed-in users.)
        // (Banned: reading and downloading only.)
        if (v == null || v.banned) return download
        val liked = l.id in v.liked
        val kept = l.id in v.kept
        return download +
            (if (l.ownerId == v.userId) "" else form(v, "like/${l.id}", back, mapOf("on" to if (liked) "0" else "1"), lang.t(if (liked) "community_unlike" else "community_like"))) +
            form(v, "keep/${l.id}", back, mapOf("on" to if (kept) "0" else "1"), lang.t(if (kept) "community_unfavorite" else "community_favorite"))
    }

    /**
     * "My uploads": uploading (the page's script sends the zip, with progress), and for each library its state, a new
     * version, who sees it and deleting it (asked on a page of its own).
     */
    /** A decision as its user reads it: whether it may still be appealed and until when; [warned]: see Server.me. */
    class Notice(val d: Decision, val canAppeal: Boolean, val until: Long, val warned: Boolean)

    /** Text someone wrote, escaped, its lines kept. */
    private fun lines(s: String) = esc(s).replace("\n", "<br>")

    /** What a decision is about, as its title. */
    private fun decisionTitle(lang: Lang, d: Decision) = when (d.kind) {
        "account" -> lang.t("mod_account_banned")
        "name" -> lang.t("mod_name_removed").replace("%s", esc(d.name))
        else -> lang.t("mod_library_banned").replace("%s", esc(d.name))
    }

    /** What a decision says to its user: what and why, the admin's note, the appeal (or the way to make it) and its answer. */
    private fun notice(lang: Lang, v: Viewer, n: Notice): String {
        val d = n.d
        val title = decisionTitle(lang, d)
        val status = when (d.status) {
            "pending" -> lang.t("mod_appeal_pending")
            "upheld" -> lang.t("mod_appeal_upheld")
            "overturned" -> lang.t("mod_appeal_overturned")
            else -> if (n.canAppeal) lang.t("mod_appeal_until").replace("%s", lang.date(n.until)) else lang.t("mod_appeal_closed")
        }
        val sb = StringBuilder("""<section class="notice${if (d.standing) "" else " reversed"}"><h2 class="notice-title">$title</h2>""")
        // (What happened and against what; which part of the policy is not said, nor how it was found.)
        sb.append("""<p>${lang.t("mod_policy_violation")}</p><p class="meta">${lang.date(d.at)}</p>""")
        if (d.note.isNotEmpty()) sb.append("""<p class="label">${lang.t("mod_note")}</p><p>${lines(d.note)}</p>""")
        if (d.appeal.isNotEmpty()) sb.append("""<p class="label">${lang.t("mod_your_appeal")}</p><p>${lines(d.appeal)}</p>""")
        if (d.answeredAt > 0 && d.answer.isNotEmpty()) sb.append("""<p class="label">${lang.t("mod_answer")}</p><p>${lines(d.answer)}</p>""")
        sb.append("""<p class="status">$status</p>""")
        if (n.warned && d.kind == "library" && d.standing) sb.append("""<p class="hint">${lang.t("mod_warning")}</p>""")
        if (n.canAppeal) sb.append("""<form class="stack" method="post" action="${esc(base)}web/appeal/${esc(d.id)}"><input type="hidden" name="token" value="${esc(v.token)}"><input type="hidden" name="back" value="/me">""" +
            """<p class="hint">${lang.t("mod_appeal_hint")}</p>""" +
            """<label class="field"><span class="label">${lang.t("mod_appeal")}</span><textarea name="text" rows="4" maxlength="2000" required></textarea></label>""" +
            """<div><button class="button tonal" type="submit">${lang.t("mod_appeal")}</button></div></form>""")
        sb.append("""<p><a href="${esc(base)}rules">${lang.t("community_rules")}</a></p></section>""")
        return sb.toString()
    }

    /**
     * Moderation, for admins: hidden libraries not decided yet (their reports; take down or put back), appeals (uphold
     * or reverse, with an answer), accounts with repeated take-downs (ban). [rules] / [accountRules]: what may be named.
     */
    fun admin(lang: Lang, v: Viewer, q: Server.Queue, rules: Collection<String>, accountRules: Collection<String>, nameRules: Collection<String>,
              audit: List<AdminAction> = emptyList()): String {
        val review = q.review
        val appeals = q.appeals
        val accounts = q.accounts
        val names = q.names
        fun select(options: Collection<String>) = """<select name="rule" required><option value="" disabled selected>${lang.t("srv_admin_choose")}</option>""" +
            options.joinToString("") { """<option value="${esc(it)}">${lang.t("reason_$it")}</option>""" } + "</select>"
        fun field(name: String, label: String) = """<label class="field"><span class="label">$label</span><textarea name="$name" rows="2" maxlength="1000"></textarea></label>"""
        fun post(action: String, inner: String, buttons: String) =
            """<form class="stack" method="post" action="${esc(base)}web/$action"><input type="hidden" name="token" value="${esc(v.token)}"><input type="hidden" name="back" value="/admin">$inner<div class="row-actions">$buttons</div></form>"""
        val sb = StringBuilder("""<main class="page narrow">
<a class="back" href="${esc(base)}me" aria-label="${lang.t("back")}">${WebIcons.svg(WebIcons.BACK, mirrored = true)}</a>
<h1 class="title">${lang.t("srv_admin")}</h1>""")
        if (review.isEmpty() && appeals.isEmpty() && accounts.isEmpty() && names.isEmpty() && q.reported.isEmpty() && q.done.isEmpty()) sb.append("""<p class="empty">${lang.t("srv_admin_empty")}</p>""")
        // A library to decide on: what it is, who sent it and what speaks against them, its reports; take down or leave.
        fun case(k: Server.Case, hidden: Boolean) {
            val l = k.lib
            sb.append("""<section class="notice plain"><div class="case">${cover(l, "cover")}<div><h2 class="notice-title">${esc(l.name)}</h2>""")
            sb.append("""<p class="meta">@${esc(l.owner)} · ${esc(l.license)} · ${lang.date(l.updated)} · <a href="${esc(base)}files/${esc(l.sha256)}.zip">${lang.t("download")}</a></p></div></div>""")
            if (l.description.isNotEmpty()) sb.append("<p>${lines(l.description)}</p>")
            if (k.risk.reasons.isNotEmpty()) sb.append("<ul class=\"reports\">" + k.risk.reasons.joinToString("") { (key, n) -> "<li>${lang.t(key).replace("%s", n.toString())}</li>" } + "</ul>")
            if (k.reports.isNotEmpty()) sb.append("<ul class=\"reports\">" + k.reports.joinToString("") { r ->
                "<li>${lang.t("reason_" + r.reason)}${if (r.note.isNotEmpty()) " · " + lines(r.note) else ""}</li>" } + "</ul>")
            sb.append(post("admin-ban/${l.id}", select(rules) + field("note", lang.t("srv_admin_note")),
                """<button class="button" type="submit">${lang.t("srv_admin_ban")}</button>"""))
            if (hidden) sb.append(post("admin-show/${l.id}", "", """<button class="button text" type="submit">${lang.t("srv_admin_restore")}</button>"""))
            sb.append("</section>")
        }
        if (review.isNotEmpty()) {
            sb.append("""<h2 class="group">${lang.t("srv_admin_review")}</h2>""")
            review.forEach { case(it, hidden = true) }
        }
        if (appeals.isNotEmpty()) {
            sb.append("""<h2 class="group">${lang.t("srv_admin_appeals")}</h2>""")
            for (d in appeals) {
                val title = decisionTitle(lang, d)
                sb.append("""<section class="notice"><h2 class="notice-title">$title</h2><p class="meta">@${esc(d.login)} · ${lang.t("mod_rule").replace("%s", lang.t("reason_" + d.rule))} · ${lang.date(d.at)}</p>""")
                if (d.note.isNotEmpty()) sb.append("""<p class="label">${lang.t("mod_note")}</p><p>${lines(d.note)}</p>""")
                sb.append("""<p class="label">${lang.t("mod_appeal")}</p><p>${lines(d.appeal)}</p>""")
                sb.append(post("admin-decide/${d.id}", field("answer", lang.t("mod_answer")),
                    """<button class="button tonal" type="submit" name="action" value="uphold">${lang.t("srv_admin_uphold")}</button>""" +
                        """<button class="button text" type="submit" name="action" value="overturn">${lang.t("srv_admin_overturn")}</button>"""))
                sb.append("</section>")
            }
        }
        if (accounts.isNotEmpty()) {
            sb.append("""<h2 class="group">${lang.t("srv_admin_accounts")}</h2>""")
            for ((uid, login, risk) in accounts) {
                sb.append("""<section class="notice"><h2 class="notice-title">@${esc(login)}</h2>""")
                sb.append("<ul class=\"reports\">" + risk.reasons.joinToString("") { (key, n) -> "<li>${lang.t(key).replace("%s", n.toString())}</li>" } + "</ul>")
                sb.append(post("admin-ban-user/$uid", select(accountRules) + field("note", lang.t("srv_admin_note")),
                    """<button class="button" type="submit">${lang.t("srv_admin_ban_account")}</button>"""))
                sb.append("</section>")
            }
        }
        if (q.reported.isNotEmpty()) {
            sb.append("""<h2 class="group">${lang.t("srv_admin_reported")}</h2>""")
            q.reported.forEach { case(it, hidden = false) }
        }
        // What was decided in the last month: to look up, and to reverse when it was wrong.
        if (q.done.isNotEmpty()) {
            sb.append("""<h2 class="group">${lang.t("srv_admin_done")}</h2>""")
            for (d in q.done) {
                val status = when (d.status) {
                    "upheld" -> lang.t("mod_appeal_upheld")
                    "overturned" -> lang.t("mod_appeal_overturned")
                    else -> ""
                }
                sb.append("""<section class="notice${if (d.standing) " plain" else " reversed"}"><h2 class="notice-title">${decisionTitle(lang, d)}</h2><p class="meta">@${esc(d.login)} · ${lang.t("mod_rule").replace("%s", lang.t("reason_" + d.rule))} · ${lang.date(d.at)}${if (status.isEmpty()) "" else " · $status"}</p>""")
                if (d.note.isNotEmpty()) sb.append("<p>${lines(d.note)}</p>")
                if (d.standing) sb.append(post("admin-decide/${d.id}", """<input type="hidden" name="action" value="overturn">""",
                    """<button class="button text" type="submit">${lang.t("srv_admin_overturn")}</button>"""))
                sb.append("</section>")
            }
        }
        if (names.isNotEmpty()) {
            sb.append("""<h2 class="group">${lang.t("srv_admin_names")}</h2>""")
            for (n in names) {
                val uid = n.userId
                val rs = n.reports
                sb.append("""<section class="notice"><h2 class="notice-title">@${esc(n.login)}</h2><p>${lines(n.text)}</p>""")
                sb.append("<ul class=\"reports\">" + rs.joinToString("") { r ->
                    "<li>${lang.t("reason_" + r.reason)}${if (r.note.isNotEmpty()) " · " + lines(r.note) else ""}</li>" } + "</ul>")
                sb.append(post("admin-name-remove/$uid", select(nameRules) + field("note", lang.t("srv_admin_note")),
                    """<button class="button" type="submit">${lang.t("srv_admin_remove_name")}</button>"""))
                sb.append(post("admin-name-show/$uid", "", """<button class="button text" type="submit">${lang.t("srv_admin_restore")}</button>"""))
                sb.append("</section>")
            }
        }
        // What admins did, newest first (a year is kept).
        if (audit.isNotEmpty()) {
            sb.append("""<details class="report"><summary>${lang.t("srv_admin_audit")}</summary><ul class="reports">""")
            audit.forEach { a -> sb.append("<li>${esc(java.time.Instant.ofEpochMilli(a.at).toString().take(16).replace('T', ' '))} UTC · #${a.admin} · ${esc(a.action)} · ${esc(a.target)}</li>") }
            sb.append("</ul></details>")
        }
        sb.append("</main>")
        return sb.toString()
    }

    fun me(lang: Lang, v: Viewer, mine: List<Item>, privateDays: Int, notices: List<Notice> = emptyList(), down: Set<String> = emptySet(),
           repos: Map<String, RepoLink> = emptyMap()): String {
        // (Dialogs go at the end of the page, outside the lists: one to publish from a repository, one per library to link one.)
        val dialogs = StringBuilder()
        val rows = mine.joinToString("") { mineRow(lang, v, it, it.lib.id in down, repos[it.lib.id], dialogs) }
        val admin = if (!v.admin) "" else
            """<ul class="seg"><li><a class="li" href="${esc(base)}admin">${WebIcons.svg(WebIcons.GAVEL)}<span class="body"><span class="headline">${lang.t("srv_admin")}</span></span></a></li></ul>"""
        val upload = if (v.banned) "" else {
            dialogs.append(repoDialog(lang, v, "repo-publish", "repo-publish/new", lang.t("repo_publish"), private = true))
            """<section class="upload" id="upload" data-token="${esc(v.token)}" data-error="${lang.t("err_server")}" data-checking="${lang.t("upload_checking")}" data-sending="${lang.t("uploading")}">
<h2 class="group">${lang.t("upload")}</h2>
<ul class="seg">
<li><label class="li">${WebIcons.svg(WebIcons.UPLOAD)}<span class="body"><span class="headline">${lang.t("srv_upload_library")}</span></span><input type="file" accept=".zip,application/zip" hidden></label></li>
<li><label class="li">${WebIcons.svg(WebIcons.HIDE)}<span class="body"><span class="headline">${lang.t("upload_private")}</span><span class="supporting">${lang.p("upload_private_summary", privateDays)}</span></span><input class="switch" type="checkbox" name="private"></label></li>
<li><button class="li" type="button" data-dialog="repo-publish">${WebIcons.svg(WebIcons.REPO)}<span class="body"><span class="headline">${lang.t("repo_publish")}</span></span></button></li>
</ul>
<div class="progress" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-label="${lang.t("uploading")}" hidden><span class="active"></span><span class="track"></span><span class="stop"></span></div>
<p class="hint status" role="status"></p>
<p class="hint">${lang.t("upload_rules")} <a href="${esc(base)}rules">${lang.t("community_rules")}</a></p>
</section>"""
        }
        val list = if (mine.isEmpty()) """<p class="hint">${lang.t("community_empty")}</p>""" else """<ul class="seg">$rows</ul>"""
        val signOut = form(v, "../sign-out", "/", emptyMap(),
            WebIcons.svg(WebIcons.LOGOUT) + """<span class="body"><span class="headline">${lang.t("community_sign_out")}</span><span class="supporting">${lang.t("community_signed_in_as", v.login)}</span></span>""", "li")
        return """<main class="page narrow">
<a class="back" href="${esc(base)}" aria-label="${lang.t("back")}">${WebIcons.svg(WebIcons.BACK, mirrored = true)}</a>
<h1 class="title">${lang.t("community_mine")}</h1>
$admin
${if (notices.isEmpty()) "" else "<div class=\"notices\">" + notices.joinToString("") { notice(lang, v, it) } + "</div>"}
$upload
<h2 class="group">${lang.t("libraries")}</h2>
$list
<h2 class="group">${lang.t("community_account")}</h2>
<ul class="seg"><li>$signOut</li></ul>
${footer(lang)}
</main>
$dialogs<script src="${esc(base)}web.js?v=4" defer></script>"""
    }

    /**
     * One of the user's libraries: its picture, name (a link while others can see it), version and counts, its state as
     * labels; what can be done with it in a menu (a new version, who sees it, its GitHub repository, deleting it).
     */
    private fun mineRow(lang: Lang, v: Viewer, i: Item, taken: Boolean, repo: RepoLink?, dialogs: StringBuilder): String {
        val l = i.lib
        val name = if (!l.private && !l.hidden && !v.banned && !taken) """<a class="headline" href="${esc(base)}library/${esc(l.id)}">${esc(l.name)}</a>"""
            else """<span class="headline">${esc(l.name)}</span>"""
        val line = listOfNotNull(l.version.takeIf { it.isNotEmpty() }?.let { lang.t("version_value", it) }, lang.p("community_likes", i.likes),
            lang.p("community_downloads", i.downloads)).joinToString(" · ")
        val tags = buildList {
            if (l.private) add("tertiary" to lang.t("mine_private_until").replace("%s", lang.date(l.expires)))
            if (taken) add("error" to lang.t("mod_taken_down")) else if (l.hidden) add("error" to lang.t("community_hidden"))
            if (repo != null) {
                add("" to lang.t("repo_linked").replace("%1${'$'}s", esc(repo.repo)))
                if (repo.error.isNotEmpty()) add("error" to lang.t(errorKey(repo.error)))
            }
        }.joinToString("") { (cls, text) -> """<span class="tag${if (cls.isEmpty()) "" else " $cls"}">$text</span>""" }
        val items = StringBuilder()
        if (!v.banned) {
            items.append("""<label class="mi" role="menuitem">${WebIcons.svg(WebIcons.UPLOAD)}${lang.t("srv_upload_new_version")}<input type="file" accept=".zip,application/zip" data-replace="${esc(l.id)}" hidden></label>""")
            if (!taken) {
                items.append(form(v, "visibility/${l.id}", "/me", mapOf("private" to if (l.private) "0" else "1"),
                    WebIcons.svg(if (l.private) WebIcons.PUBLIC else WebIcons.HIDE) + lang.t(if (l.private) "mine_make_public" else "mine_make_private"), "mi"))
                if (repo != null) {
                    items.append(form(v, "repo-sync/${l.id}", "/me", emptyMap(), WebIcons.svg(WebIcons.SYNC) + lang.t("repo_check"), "mi"))
                    items.append(form(v, "repo-unlink/${l.id}", "/me", emptyMap(), WebIcons.svg(WebIcons.CHAIN) + lang.t("repo_unlink"), "mi"))
                } else {
                    items.append("""<button class="mi" type="button" role="menuitem" data-dialog="repo-${esc(l.id)}">${WebIcons.svg(WebIcons.CHAIN)}${lang.t("repo_link")}</button>""")
                    dialogs.append(repoDialog(lang, v, "repo-${l.id}", "repo-link/${l.id}", lang.t("repo_link"), private = false))
                }
            }
        }
        items.append("""<a class="mi danger" role="menuitem" href="${esc(base)}me/delete/${esc(l.id)}">${WebIcons.svg(WebIcons.DELETE)}${lang.t("delete")}</a>""")
        val more = lang.t("more_choices")
        return """<li><div class="li two">${cover(l, "cover")}<span class="body">$name<span class="supporting">$line</span>${if (tags.isEmpty()) "" else "<span class=\"labels\">$tags</span>"}</span>""" +
            """<details class="menu-anchor"><summary class="icon-button" aria-label="$more" title="$more">${WebIcons.svg(WebIcons.MORE)}</summary><div class="menu" role="menu">$items</div></details></div></li>"""
    }

    /** Linking a GitHub repository (to library or a new one): what it lets the server do, what a repository must hold, its name. */
    private fun repoDialog(lang: Lang, v: Viewer, id: String, action: String, title: String, private: Boolean): String =
        """<dialog class="dialog" id="${esc(id)}" aria-labelledby="${esc(id)}-title"><form method="post" action="${esc(base)}web/${esc(action)}">
<input type="hidden" name="token" value="${esc(v.token)}"><input type="hidden" name="back" value="/me">
<h2 id="${esc(id)}-title">$title</h2>
<p>${lang.t("repo_authorize_body")}</p>
<p>${lang.t("repo_rules")}</p>
<label class="outlined"><input name="repo" required maxlength="140" pattern="[A-Za-z0-9][A-Za-z0-9\-]*/[A-Za-z0-9._\-]+" placeholder=" " autocapitalize="off" autocomplete="off" spellcheck="false"><span>${lang.t("repo_name")}</span></label>
${if (private) """<label class="check-row"><input class="checkbox" type="checkbox" name="private" value="1"><span>${lang.t("upload_private")}</span></label>""" else ""}
<div class="dialog-actions"><button class="button text" type="button" data-close>${lang.t("srv_cancel")}</button><button class="button text" type="submit">${lang.t("repo_authorize")}</button></div>
</form></dialog>
"""

    /** (Unused since the dialogs: kept out of the pages.) */
    @Suppress("unused")
    private fun repoFormUnused(lang: Lang, v: Viewer, action: String, label: String, private: Boolean): String =
        """<details class="report"><summary>$label</summary>
<form class="stack" method="post" action="${esc(base)}web/${esc(action)}"><input type="hidden" name="token" value="${esc(v.token)}"><input type="hidden" name="back" value="/me">
<label class="field"><span class="label">${lang.t("repo_name")}</span><input class="text" name="repo" required maxlength="140" pattern="[A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9._-]+" placeholder="owner/name" autocapitalize="off" spellcheck="false"></label>
<p class="hint">${lang.t("repo_rules")}</p>
${if (private) """<label class="choice"><input type="checkbox" name="private" value="1"> ${lang.t("upload_private")}</label>""" else ""}
<div><button class="button tonal" type="submit">$label</button></div></form></details>"""

    /** The pages' language: following the browser, or one chosen (each named in its own language). */
    fun languages(lang: Lang, tags: List<String>, chosen: Boolean): String {
        val rows = (listOf("auto") + tags).joinToString("") { t ->
            val name = if (t == "auto") lang.t("srv_language_auto")
                else esc(OWN_NAMES[t] ?: Locale.forLanguageTag(t).let { l -> l.getDisplayName(l).replaceFirstChar { it.titlecase(l) } })
            val current = if (t == "auto") !chosen else chosen && t == lang.tag
            val mark = if (current) WebIcons.svg(WebIcons.CHECK) else "<span class=\"icon\"></span>"
            """<li><a class="row" href="${esc(base)}language?set=${esc(t)}"${if (current) " aria-current=\"true\"" else ""}>$mark<span class="label" lang="${if (t == "auto") esc(lang.tag) else esc(t)}">$name</span></a></li>"""
        }
        return """<main class="page narrow">
<a class="back" href="${esc(base)}" aria-label="${lang.t("back")}">${WebIcons.svg(WebIcons.BACK, mirrored = true)}</a>
<h1 class="title">${lang.t("language")}</h1>
<ul class="list">$rows</ul>
</main>"""
    }

    /** Languages as their speakers name them where the system's names say it otherwise. */
    private val OWN_NAMES = mapOf("zh-CN" to "简体中文", "zh-TW" to "繁體中文（台灣）", "zh-HK" to "繁體中文（香港）", "id" to "Bahasa Indonesia")

    /** Asked before a library is deleted. */
    fun deleteAsk(lang: Lang, v: Viewer, l: Library): String = """<main class="page narrow">
<h1 class="title">${lang.t("community_delete_title").replace("%s", esc(l.name))}</h1>
<p class="about">${lang.t("community_delete_body")}</p>
<div class="actions">${form(v, "delete/${l.id}", "/me", emptyMap(), lang.t("delete"), "button")}<a class="button text" href="${esc(base)}me">${lang.t("srv_cancel")}</a></div>
</main>"""

    /** Something refused, said plainly, with the way back. */
    fun problem(lang: Lang, message: String, back: String = "/me"): String = """<main class="page narrow">
<h1 class="title">${esc(message)}</h1>
<div class="actions"><a class="button tonal" href="${esc(base)}${esc(back.removePrefix("/"))}">${lang.t("back")}</a></div>
</main>"""

    /** An uploader's page: the name they chose, their GitHub account, how to support them, their public libraries. */
    /** Reporting, folded away until asked for: why ([reasons]) and a note. */
    private fun reportForm(lang: Lang, v: Viewer, action: String, back: String, label: String, reasons: List<String>): String =
        """<details class="report"><summary>$label</summary>
<form class="stack" method="post" action="${esc(base)}web/${esc(action)}"><input type="hidden" name="token" value="${esc(v.token)}"><input type="hidden" name="back" value="${esc(back)}">
<select name="reason" required aria-label="${lang.t("community_report_reason")}"><option value="" disabled selected>${lang.t("community_report_reason")}</option>${reasons.joinToString("") { """<option value="$it">${lang.t("reason_$it")}</option>""" }}</select>
<label class="field"><span class="label">${lang.t("community_report_note")}</span><textarea name="note" rows="2" maxlength="500"></textarea></label>
<div><button class="button tonal" type="submit">${lang.t("community_report")}</button></div></form></details>"""

    fun user(lang: Lang, items: List<Item>, viewer: Viewer? = null, author: Author): String {
        val first = items.first()
        val login = first.lib.owner
        val title = esc(who(first))
        val stats = listOf(lang.p("library_count", author.libraries), lang.p("community_likes", author.likes),
            lang.p("community_downloads", author.downloads), lang.p("community_followers", author.followers)).joinToString(" · ")
        // (Following: signed in, someone else, a GitHub account; their count either way.)
        val follow = if (viewer == null || viewer.banned || viewer.userId == author.userId || author.userId <= 0) "" else {
            val on = author.userId in viewer.following
            form(viewer, "follow/$login", "/user/$login", mapOf("on" to if (on) "0" else "1"), lang.t(if (on) "community_unfollow" else "community_follow"), if (on) "button tonal" else "button")
        }
        val contacts = author.contacts.joinToString("") { c ->
            val href = if (c.kind == "email") "mailto:" + c.value else c.value
            val label = c.label.ifEmpty { if (c.kind == "email") lang.t("community_contact_email") else esc(host(c.value)) }
            """<li class="row">${WebIcons.svg(if (c.kind == "email") WebIcons.MAIL else WebIcons.CHAIN)}<div class="pair"><a class="label" href="${esc(href)}" rel="noopener noreferrer nofollow ugc">${if (c.label.isEmpty()) label else esc(c.label)}</a><span class="meta">${esc(if (c.kind == "email") c.value else c.value.removePrefix("https://").removeSuffix("/"))}</span></div></li>"""
        }
        // (A local account, added by the operator, has no GitHub user to link to.)
        val rows = (if (first.lib.ownerId <= 0) "" else
            """<li class="row">${WebIcons.svg(WebIcons.LINK)}<div class="pair"><a class="label" href="https://github.com/${esc(login)}" rel="noopener noreferrer nofollow">GitHub</a><span class="meta">@${esc(login)}</span></div></li>""") + contacts
        val sorted = items.sortedByDescending { it.lib.updated }
        // (Wide windows: who they are and how to support them on the side, their libraries in the main column.)
        return """<main class="page detail">
<a class="back" href="${esc(base)}" aria-label="${lang.t("back")}">${WebIcons.svg(WebIcons.BACK, mirrored = true)}</a>
<section class="hero">${avatar(author.shown, "avatar large")}<div><h1 class="title inline">$title</h1><p class="byline">$stats</p>${if (author.bio.isNotEmpty()) "<p class=\"about\">${lines(author.bio)}</p>" else ""}</div></section>
${if (follow.isNotEmpty()) "<div class=\"actions\">$follow</div>" else ""}
<div class="columns reverse"><div class="primary">
<h2 class="group">${lang.t("libraries")}</h2>
${cards(lang, sorted, showOwner = false)}
</div><aside class="secondary">
${if (rows.isNotEmpty()) "<h2 class=\"group\">${lang.t("community_contacts")}</h2><ul class=\"list\">$rows</ul>" else ""}
${support(lang, first.support)}
${if (viewer != null && !viewer.banned && viewer.userId != first.lib.ownerId && author.reportable) reportForm(lang, viewer, "report-name/$login", "/user/$login", lang.t("community_report_profile"), listOf("inappropriate", "other")) else ""}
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
        """<footer class="foot"><p>${lang.t("community_notice")}</p><p><a href="${esc(base)}rules">${lang.t("community_rules")}</a> · <a href="${esc(base)}privacy">${lang.t("community_privacy")}</a></p></footer>"""

    /** The page around [body]: [title], the stylesheet, the language and its direction. */
    fun page(lang: Lang, title: String, body: String, viewer: Viewer? = null, bare: Boolean = false): String {
        // (Uploading shows signed out too: it signs in, then goes to one's libraries.)
        // (On a phone the bar holds icons and short words: uploading is an icon button, the account a short label.)
        val upload = lang.t("srv_upload_library")
        val account = if (viewer == null) """<span class="bar-actions"><a class="button text squeeze" href="${esc(base)}sign-in?next=/me" aria-label="$upload" title="$upload">${WebIcons.svg(WebIcons.UPLOAD)}<span class="wide">$upload</span></a><a class="button tonal" href="${esc(base)}sign-in">${lang.t("community_sign_in_short")}</a></span>"""
            else """<span class="bar-actions"><a class="button tonal" href="${esc(base)}me">${WebIcons.svg(WebIcons.UPLOAD)}${lang.t("community_mine")}<span class="wide"> · ${esc(viewer.shown)}</span></a></span>"""
        val language = """<a class="icon-button" href="${esc(base)}language" aria-label="${lang.t("language")}" title="${lang.t("language")}">${WebIcons.svg(WebIcons.LINK)}</a>"""
        // (Signing in and the policies: the site and the language only.)
        val actions = if (bare) """<span class="bar-actions">$language</span>""" else account.replaceFirst(">", ">$language")
        val bar = """<nav class="bar"><a class="brand" href="${esc(base)}">HomeTint</a>$actions</nav>"""
        return """<!doctype html><html lang="${esc(lang.tag)}" dir="${if (lang.rtl) "rtl" else "ltr"}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta name="color-scheme" content="light dark"><meta name="referrer" content="same-origin"><title>${esc(title)}</title><link rel="stylesheet" href="${esc(base)}web.css?v=${esc(cssVersion)}"></head><body>$bar$body</body></html>"""
    }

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

        /** The text for an error code of the API, as the app words it. */
        fun errorKey(code: String): String = when (code) {
            "signed_out" -> "err_signed_out"
            "no_license" -> "err_no_license"
            "no_info", "no_name" -> "err_incomplete"
            "no_icons" -> "import_no_icons"
            "unsafe_paths" -> "unsafe_zip"
            "not_a_zip" -> "import_failed"
            "too_large" -> "err_too_large"
            "quota" -> "err_quota"
            "rate_limited" -> "err_rate_limited"
            "duplicate" -> "err_duplicate"
            "not_owner" -> "err_not_owner"
            "not_found" -> "err_not_found"
            "version_not_higher" -> "srv_version_not_higher"
            "account_deleting" -> "srv_account_deleting"
            "bad_token", "bad_origin", "already_banned", "not_pending" -> "srv_try_again"
            "banned" -> "err_banned"
            "note_required" -> "srv_note_required"
            "admin_reauth" -> "err_admin_reauth"
            "taken_down" -> "err_taken_down"
            "already_appealed" -> "err_already_appealed"
            "appeal_closed" -> "mod_appeal_closed"
            "region_unsupported" -> "err_region_unsupported"
            "repo_not_found" -> "err_repo_not_found"
            "repo_not_yours" -> "err_repo_not_yours"
            "repo_private" -> "err_repo_private"
            "repo_linked" -> "err_repo_linked"
            "no_release" -> "err_no_release"
            "no_library_asset" -> "err_no_library_asset"
            "github_unavailable" -> "err_github_unavailable"
            "bad_email" -> "err_bad_email"
            "bad_link" -> "community_source_invalid"
            else -> "err_server"
        }
    }
}
