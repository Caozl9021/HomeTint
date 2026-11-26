// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

import io.github.shiomimio.hometint.core.GenMode
import io.github.shiomimio.hometint.core.Keys
import io.github.shiomimio.hometint.core.Rules
import org.json.JSONArray
import org.json.JSONObject

data class StageEntry(val stage: Rules.Stage, val enabled: Boolean)

/** Where a file rule's mask came from, so it can be regenerated with another mode or shown in the UI. */
data class Origin(
    /** [KIND_IMAGE], [KIND_PACK], [KIND_MONO] or [KIND_LIBRARY]. */
    val kind: String,
    /** Source image id ("s…") for image and pack origins. */
    val src: String? = null,
    val pack: String? = null,
    val library: String? = null,
    /** Display name: file, drawable or library icon name. */
    val name: String? = null,
) {
    companion object {
        const val KIND_IMAGE = "image"
        const val KIND_PACK = "pack"
        const val KIND_MONO = "mono"
        const val KIND_LIBRARY = "library"
    }
}

/** One app's rule as edited in the app; [line] is what the launcher hook parses. */
data class AppRule(
    val kind: Rules.Kind,
    /** PKG: "pkg[/act]"; REDRAW: package; FILE: mask id. */
    val arg: String? = null,
    /** GENERATED: null = global mode; FILE from an image or icon pack: the mode the mask was made with. */
    val mode: GenMode? = null,
    val scale: Float = 1f,
    val origin: Origin? = null,
) {
    fun line(): String {
        val src = when (kind) {
            Rules.Kind.GENERATED -> if (mode == null) "generated" else "generated:${mode.id}"
            Rules.Kind.PKG -> "pkg:$arg"
            Rules.Kind.REDRAW -> "redraw:$arg"
            Rules.Kind.FILE -> "file:$arg"
            else -> kind.name.lowercase()
        }
        return if (scale == 1f) src else src + " " + Rules.formatScale(scale)
    }

    /** True when the rule changes nothing (auto source at 100 %). */
    val isNoop get() = kind == Rules.Kind.AUTO && scale == 1f
}

/** An icon library; [saved] marks the one HomeTint fills itself (icons saved from an app page, borrowed icons). */
data class LibraryRef(val id: String, val name: String, val enabled: Boolean, val count: Int, val matched: Int, val saved: Boolean = false)

/**
 * An icon in a library; [target] is the app it is matched to, if any. [source] is set on a copy of a borrowed icon:
 * the rule it was borrowed for ("redraw:pkg", "pkg:pkg/Activity"); the copy only matches while that rule is in place.
 */
data class LibIcon(val name: String, val file: String, val target: String?, val source: String? = null)

data class Config(
    val chain: List<StageEntry> = DEFAULT_CHAIN,
    val scale: Float = 1f,
    val genMode: GenMode = GenMode.AUTO,
    val debug: Boolean = false,
    val rules: Map<String, AppRule> = emptyMap(),
    val libraries: List<LibraryRef> = emptyList(),
) {
    fun chainText() = chain.filter { it.enabled }.joinToString(",") { it.stage.id }

    fun rulesText() = rules.entries.sortedBy { it.key }.joinToString("\n") { "${it.key} = ${it.value.line()}" }

    fun toJson(): JSONObject = JSONObject().apply {
        put("version", 1)
        put("chain", JSONArray().apply {
            chain.forEach { put(JSONObject().put("id", it.stage.id).put("on", it.enabled)) }
        })
        put("scale", scale.toDouble())
        put("gen_mode", genMode.id)
        put("debug", debug)
        put("rules", JSONObject().apply { rules.forEach { (k, v) -> put(k, ruleJson(v)) } })
        put("libraries", JSONArray().apply {
            libraries.forEach {
                put(JSONObject().put("id", it.id).put("name", it.name).put("on", it.enabled)
                    .put("count", it.count).put("matched", it.matched).apply { if (it.saved) put("saved", true) })
            }
        })
    }

    companion object {
        val DEFAULT_CHAIN = listOf(
            StageEntry(Rules.Stage.NATIVE, true),
            StageEntry(Rules.Stage.LIBRARY, true),
            StageEntry(Rules.Stage.SYSTEM, true),
            StageEntry(Rules.Stage.GENERATED, true),
        )

        fun fromJson(o: JSONObject): Config {
            val chain = mutableListOf<StageEntry>()
            o.optJSONArray("chain")?.let { a ->
                for (i in 0 until a.length()) {
                    val e = a.optJSONObject(i) ?: continue
                    val st = Rules.Stage.of(e.optString("id")) ?: continue
                    if (chain.none { it.stage == st }) chain += StageEntry(st, e.optBoolean("on", true))
                }
            }
            // Stages added by later versions go to the end, switched off.
            Rules.Stage.entries.filter { s -> chain.none { it.stage == s } }.forEach { chain += StageEntry(it, false) }
            val rules = LinkedHashMap<String, AppRule>()
            o.optJSONObject("rules")?.let { r ->
                r.keys().forEach { k -> parseRule(r.optJSONObject(k))?.let { rules[Rules.normalizeTarget(k)] = it } }
            }
            val libs = mutableListOf<LibraryRef>()
            o.optJSONArray("libraries")?.let { a ->
                for (i in 0 until a.length()) {
                    val e = a.optJSONObject(i) ?: continue
                    val id = e.optString("id")
                    if (!isLibraryId(id)) continue
                    libs += LibraryRef(id, e.optString("name", id), e.optBoolean("on", true), e.optInt("count"), e.optInt("matched"),
                        saved = e.optBoolean("saved", false) && libs.none { it.saved })
                }
            }
            return Config(
                chain = chain,
                scale = Rules.clampScale(o.optDouble("scale", 1.0).toFloat()),
                genMode = GenMode.of(o.optString("gen_mode")),
                debug = o.optBoolean("debug", false),
                rules = rules,
                libraries = libs,
            )
        }

        fun isLibraryId(s: String?) = s != null && s.length in 2..40 && s[0] == 'L' && s.drop(1).all { it in '0'..'9' || it in 'a'..'f' }

        private fun ruleJson(r: AppRule) = JSONObject().apply {
            put("kind", r.kind.name.lowercase())
            r.arg?.let { put("arg", it) }
            r.mode?.let { put("mode", it.id) }
            if (r.scale != 1f) put("scale", r.scale.toDouble())
            r.origin?.let { o ->
                put("origin", JSONObject().apply {
                    put("kind", o.kind)
                    o.src?.let { put("src", it) }
                    o.pack?.let { put("pack", it) }
                    o.library?.let { put("library", it) }
                    o.name?.let { put("name", it) }
                })
            }
        }

        private fun parseRule(o: JSONObject?): AppRule? {
            if (o == null) return null
            val kind = Rules.Kind.entries.firstOrNull { it.name.equals(o.optString("kind"), true) } ?: return null
            val arg = o.optString("arg").ifEmpty { null }
            val valid = when (kind) {
                Rules.Kind.PKG, Rules.Kind.REDRAW -> !arg.isNullOrBlank()
                Rules.Kind.FILE -> Keys.isFileId(arg)
                else -> true
            }
            if (!valid) return null
            val origin = o.optJSONObject("origin")?.let {
                Origin(
                    kind = it.optString("kind"),
                    src = it.optString("src").ifEmpty { null },
                    pack = it.optString("pack").ifEmpty { null },
                    library = it.optString("library").ifEmpty { null },
                    name = it.optString("name").ifEmpty { null },
                )
            }
            return AppRule(
                kind = kind,
                arg = arg,
                mode = o.optString("mode").ifEmpty { null }?.let { GenMode.of(it) },
                scale = Rules.clampScale(o.optDouble("scale", 1.0).toFloat()),
                origin = origin,
            )
        }

        fun libIconsToJson(icons: List<LibIcon>) = JSONObject().put("icons", JSONArray().apply {
            icons.forEach {
                put(JSONObject().put("n", it.name).put("f", it.file).apply {
                    it.target?.let { t -> put("t", t) }
                    it.source?.let { s -> put("s", s) }
                })
            }
        })

        fun libIconsFromJson(o: JSONObject): List<LibIcon> {
            val a = o.optJSONArray("icons") ?: return emptyList()
            val out = ArrayList<LibIcon>(a.length())
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val f = e.optString("f")
                if (Keys.isFileId(f)) out += LibIcon(e.optString("n"), f, e.optString("t").ifEmpty { null }, e.optString("s").ifEmpty { null })
            }
            return out
        }
    }
}
