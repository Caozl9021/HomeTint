// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

/**
 * The little Markdown the privacy policy uses, as HTML: headings, paragraphs, lists, rules, tables, **bold**, `code` and
 * links (https and mailto only). Everything is escaped first, so the text can't add markup of its own.
 */
object Markdown {
    fun toHtml(md: String): String {
        val out = StringBuilder()
        var list: String? = null
        val para = StringBuilder()
        var table = false
        fun flushPara() {
            // (A line break in a paragraph stays one: the policies' date lines, say. Their paragraphs are one line each.)
            if (para.isNotEmpty()) out.append("<p>").append(para.toString().trim().lines().joinToString("<br>") { inline(it.trim()) }).append("</p>\n")
            para.setLength(0)
        }
        fun closeList() {
            list?.let { out.append("</").append(it).append(">\n") }
            list = null
        }
        fun closeTable() {
            if (table) out.append("</table>\n")
            table = false
        }
        for (raw in md.lines()) {
            val line = raw.trimEnd()
            val t = line.trimStart()
            when {
                t.isEmpty() -> { flushPara(); closeList(); closeTable() }
                t.startsWith("#") -> {
                    flushPara(); closeList(); closeTable()
                    val level = t.takeWhile { it == '#' }.length.coerceIn(1, 4)
                    out.append("<h$level>").append(inline(t.drop(level).trim())).append("</h$level>\n")
                }
                t == "---" -> { flushPara(); closeList(); closeTable(); out.append("<hr>\n") }
                t.startsWith("|") -> {
                    flushPara(); closeList()
                    val cells = t.trim('|').split('|').map { it.trim() }
                    if (cells.all { c -> c.isNotEmpty() && c.all { it == '-' || it == ':' } }) continue
                    if (!table) out.append("<table>\n")
                    out.append("<tr>").append(cells.joinToString("") { "<td>" + inline(it) + "</td>" }).append("</tr>\n")
                    table = true
                }
                t.startsWith("- ") || Regex("^\\d+\\. ").containsMatchIn(t) -> {
                    flushPara(); closeTable()
                    val kind = if (t.startsWith("- ")) "ul" else "ol"
                    if (list != kind) { closeList(); out.append("<").append(kind).append(">\n"); list = kind }
                    out.append("<li>").append(inline(t.substringAfter(' ').trim())).append("</li>\n")
                }
                list != null && raw.startsWith("  ") -> {
                    // A list item's continuation line.
                    val i = out.lastIndexOf("</li>")
                    if (i >= 0) out.insert(i, " " + inline(t))
                }
                else -> { closeList(); closeTable(); para.append(t).append('\n') }
            }
        }
        flushPara(); closeList(); closeTable()
        return out.toString()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private val LINK = Regex("\\[([^\\]]+)]\\(((?:https://|mailto:)[^)\\s]+)\\)")
    private val BOLD = Regex("\\*\\*([^*]+)\\*\\*")
    private val CODE = Regex("`([^`]+)`")

    private fun inline(s: String): String {
        var h = esc(s)
        h = LINK.replace(h) { "<a href=\"${it.groupValues[2]}\">${it.groupValues[1]}</a>" }
        h = BOLD.replace(h) { "<b>${it.groupValues[1]}</b>" }
        h = CODE.replace(h) { "<code>${it.groupValues[1]}</code>" }
        return h
    }
}
