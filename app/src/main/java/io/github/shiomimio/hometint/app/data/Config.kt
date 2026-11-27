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

/** How a library's colour icons are drawn: as their author made them, or cut to the system's icon shape. */
enum class ColorShape(val id: String) {
    KEEP("keep"), SYSTEM("system");

    companion object {
        fun of(s: String?) = entries.firstOrNull { it.id == s } ?: KEEP
    }
}

/**
 * Where Monet icons show: only on the home screen, folders and dock (HomeTint's own behaviour), or wherever the
 * system's themed-icon switch puts them (the launcher decides, as without HomeTint).
 */
enum class ThemedScope(val id: String) {
    HOME("home"), SYSTEM("system");

    companion object {
        fun of(s: String?) = entries.firstOrNull { it.id == s } ?: HOME
    }
}

/**
 * An icon library; [saved] marks the one HomeTint fills itself (icons saved from an app page, borrowed icons).
 * [count] is its Monet icons, [color] its colour icons; [author], [description], [version] and [cover] come from a
 * library's info (format 2). [shape] is how its colour icons are drawn, chosen when it is applied.
 */
data class LibraryRef(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val count: Int,
    val matched: Int,
    val saved: Boolean = false,
    val author: String = "",
    val description: String = "",
    val version: String = "",
    val color: Int = 0,
    val cover: String? = null,
    val shape: ColorShape = ColorShape.KEEP,
)

/**
 * An icon in a library; [target] is the app it is matched to, if any. [source] is set on a copy of a borrowed icon:
 * the rule it was borrowed for ("redraw:pkg", "pkg:pkg/Activity"); the copy only matches while that rule is in place.
 */
/**
 * The colour icon chosen for one app: [file] is the icon (null: the system's own icon, even where an applied library
 * has one); [from] says where it was picked ("library", "pack", "image") and [label] names it.
 */
data class ColorRule(val file: String?, val shape: ColorShape = ColorShape.KEEP, val from: String = "", val label: String = "")

data class LibIcon(val name: String, val file: String, val target: String?, val source: String? = null, val color: Boolean = false)

data class Config(
    val chain: List<StageEntry> = DEFAULT_CHAIN,
    val scale: Float = 1f,
    val genMode: GenMode = GenMode.AUTO,
    val debug: Boolean = false,
    val rules: Map<String, AppRule> = emptyMap(),
    val libraries: List<LibraryRef> = emptyList(),
    val scope: ThemedScope = ThemedScope.HOME,
    val colorRules: Map<String, ColorRule> = emptyMap(),
    /** Colour icons also in system screens, through ColorOS' icon files (SystemIcons; needs root). */
    val systemIcons: Boolean = false,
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
        put("scope", scope.id)
        if (systemIcons) put("system_icons", true)
        put("color_rules", JSONObject().apply {
            colorRules.forEach { (k, v) ->
                put(k, JSONObject().put("s", v.shape.id).put("from", v.from).put("n", v.label).apply { v.file?.let { put("f", it) } })
            }
        })
        put("rules", JSONObject().apply { rules.forEach { (k, v) -> put(k, ruleJson(v)) } })
        put("libraries", JSONArray().apply {
            libraries.forEach {
                put(JSONObject().put("id", it.id).put("name", it.name).put("on", it.enabled)
                    .put("count", it.count).put("matched", it.matched).apply {
                        if (it.saved) put("saved", true)
                        if (it.author.isNotEmpty()) put("author", it.author)
                        if (it.description.isNotEmpty()) put("description", it.description)
                        if (it.version.isNotEmpty()) put("lib_version", it.version)
                        if (it.color > 0) put("color", it.color)
                        it.cover?.let { c -> put("cover", c) }
                        if (it.shape != ColorShape.KEEP) put("shape", it.shape.id)
                    })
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
                        saved = e.optBoolean("saved", false) && libs.none { it.saved },
                        author = e.optString("author"), description = e.optString("description"),
                        version = e.optString("lib_version"), color = e.optInt("color"),
                        cover = e.optString("cover").takeIf(::isColorId), shape = ColorShape.of(e.optString("shape")))
                }
            }
            return Config(
                chain = chain,
                scale = Rules.clampScale(o.optDouble("scale", 1.0).toFloat()),
                genMode = GenMode.of(o.optString("gen_mode")),
                debug = o.optBoolean("debug", false),
                rules = rules,
                libraries = libs,
                scope = ThemedScope.of(o.optString("scope")),
                systemIcons = o.optBoolean("system_icons", false),
                colorRules = LinkedHashMap<String, ColorRule>().apply {
                    o.optJSONObject("color_rules")?.let { r ->
                        r.keys().forEach { k ->
                            val e = r.optJSONObject(k) ?: return@forEach
                            val f = e.optString("f").takeIf(::isColorId)
                            put(Rules.normalizeTarget(k), ColorRule(f, ColorShape.of(e.optString("s")), e.optString("from"), e.optString("n")))
                        }
                    }
                },
            )
        }

        /** A colour icon's file id: "c" + SHA-1 of its PNG. */
        fun isColorId(s: String?) = s != null && s.length == 41 && s[0] == 'c' && s.drop(1).all { it in '0'..'9' || it in 'a'..'f' }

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
                    if (it.color) put("k", "c")
                })
            }
        })

        fun libIconsFromJson(o: JSONObject): List<LibIcon> {
            val a = o.optJSONArray("icons") ?: return emptyList()
            val out = ArrayList<LibIcon>(a.length())
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val f = e.optString("f")
                val color = e.optString("k") == "c"
                if (if (color) isColorId(f) else Keys.isFileId(f)) {
                    out += LibIcon(e.optString("n"), f, e.optString("t").ifEmpty { null }, e.optString("s").ifEmpty { null }, color)
                }
            }
            return out
        }
    }
}
