// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import java.security.MessageDigest

/**
 * Icons of a library made here that came from another library (LibIcon.from, recorded by LibraryMaker.create): when
 * that library has a new version whose icon for the same app changed or is gone, the library made here is offered the
 * change (start page and libraries page): previewed, applied (its icons replaced by the new ones, its version raised,
 * with Undo) or ignored (until the other library changes again). Plain logic, no Android: unit-tested.
 */
object Provenance {
    /** Library [own]'s icon [own] whose source icon changed: [now] is the source's icon now, null when it is gone. */
    data class Affected(val icon: LibIcon, val now: LibIcon?)

    /** [own] has [affected] icons from [source] that changed there; [token] is what ignoring them remembers. */
    class Prompt(val own: LibraryRef, val source: LibraryRef, val affected: List<Affected>, val token: String)

    /** The installed library [from] names: the same one, else (installed again) the same community entry or library id. */
    fun source(from: LibFrom, libs: List<LibraryRef>): LibraryRef? =
        libs.firstOrNull { it.id == from.lib }
            ?: from.community?.let { c -> libs.firstOrNull { it.community == c } }
            ?: from.libId?.let { id -> libs.firstOrNull { it.libId == id } }

    /** [from]'s icon in its library's [icons] now: the Monet icon for the same app (by name for one without an app). */
    fun current(from: LibFrom, icons: List<LibIcon>): LibIcon? =
        if (from.target != null) icons.firstOrNull { !it.color && it.target == from.target }
        else icons.firstOrNull { !it.color && it.target == null && it.name == from.name }

    /**
     * Whether [source] may have changed since [from] was taken from it: another version (or one without versions, where
     * only its icons tell).
     */
    private fun newer(from: LibFrom, source: LibraryRef) = source.version.isEmpty() || source.version != from.version

    /** [own]'s icons (a library's list) that came from [source] and changed or went there since ([sourceIcons]: its icons now). */
    fun affected(own: LibraryRef, ownIcons: List<LibIcon>, source: LibraryRef, sourceIcons: List<LibIcon>, libs: List<LibraryRef>): List<Affected> {
        if (own.id == source.id) return emptyList()
        val out = ArrayList<Affected>()
        for (icon in ownIcons) {
            val f = icon.from ?: continue
            if (icon.color || source(f, libs)?.id != source.id || !newer(f, source)) continue
            val now = current(f, sourceIcons)
            if (now == null || now.file != f.file) out += Affected(icon, now)
        }
        return out
    }

    /**
     * What ignoring [affected] of [source] remembers: its version, so a later version is offered again; without one, the
     * changes themselves (a later change differs).
     */
    fun token(source: LibraryRef, affected: List<Affected>): String {
        if (source.version.isNotEmpty()) return source.version.take(64)
        val text = affected.joinToString("\n") { (it.icon.from?.target ?: it.icon.name) + "=" + (it.now?.file ?: "-") }
        return "#" + MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    }

    /**
     * Every library in [libs] with icons from another installed library that changed there, one prompt per pair, without
     * the ones the user ignored ([LibraryRef.skip]). [icons]: a library's icons by id.
     */
    fun prompts(libs: List<LibraryRef>, icons: (String) -> List<LibIcon>): List<Prompt> {
        val out = ArrayList<Prompt>()
        for (own in libs) {
            if (own.saved) continue
            val ownIcons = icons(own.id)
            val sources = LinkedHashSet<LibraryRef>()
            for (icon in ownIcons) icon.from?.let { f -> source(f, libs)?.takeIf { it.id != own.id }?.let(sources::add) }
            for (source in sources) {
                val affected = affected(own, ownIcons, source, icons(source.id), libs)
                if (affected.isEmpty()) continue
                val token = token(source, affected)
                if (own.skip[source.id] == token) continue
                out += Prompt(own, source, affected, token)
            }
        }
        return out
    }

    /**
     * [ownIcons] with [source]'s changes applied: an icon whose source icon changed becomes the new one ([fileFor] makes
     * the file it is stored as), one whose source icon is gone goes too; every icon from [source] then records its
     * current version.
     */
    fun applied(
        own: LibraryRef, ownIcons: List<LibIcon>, source: LibraryRef, sourceIcons: List<LibIcon>, libs: List<LibraryRef>,
        fileFor: (icon: LibIcon, now: LibIcon) -> String,
    ): List<LibIcon> {
        val changed = affected(own, ownIcons, source, sourceIcons, libs).associateBy { it.icon }
        return ownIcons.mapNotNull { icon ->
            val f = icon.from ?: return@mapNotNull icon
            if (source(f, libs)?.id != source.id) return@mapNotNull icon
            val a = changed[icon]
            when {
                a == null -> icon.copy(from = f.copy(lib = source.id, version = source.version))
                a.now == null -> null
                else -> icon.copy(file = fileFor(icon, a.now), from = f.copy(lib = source.id, version = source.version, file = a.now.file,
                    target = a.now.target, name = a.now.name))
            }
        }
    }
}
