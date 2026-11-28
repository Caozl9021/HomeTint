// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.scale
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import moe.shiomi.hometint.BuildConfig
import moe.shiomi.hometint.core.GenMode
import moe.shiomi.hometint.core.Keys
import moe.shiomi.hometint.core.MonoGenerator
import moe.shiomi.hometint.core.Resolver
import moe.shiomi.hometint.core.Rules
import moe.shiomi.hometint.format.ImageHeader
import moe.shiomi.hometint.format.LibraryInfo
import moe.shiomi.hometint.format.LibraryZip
import moe.shiomi.hometint.format.Safe

/**
 * Icon libraries (format: docs/LIBRARY_FORMAT.md, for authors docs/CREATING_LIBRARIES.md). A library can hold Monet
 * icons (monochrome glyphs, the home-screen kind) and colour icons (like an icon pack's), matched to apps by package
 * name: "<package>/monochrome.png" and "<package>/icon.png", "<package>/<Activity>_monochrome.png" and "_icon.png" for
 * one entry point; "aliases" let another app use a folder's files. Its info (name, author, description, version,
 * license, homepage, suggested shape, translations) is in "hometint-library.json". Fields are only ever added (an
 * older HomeTint ignores the ones it doesn't know) and a higher "format" is read as far as it is understood. Zips without it import as before: Monet
 * icons only, matched by the system-redraw layout or a file named after the package; the rest can be picked by hand.
 *
 * Everything in a zip is someone else's: paths and targets are checked (Safe), text is cleaned, images larger than
 * [MAX_IMAGE_SIDE] are refused before they are decoded, and every image is drawn again as a PNG of our own, so
 * nothing of the original file reaches the launcher or the system.
 */
object Libraries {
    /** The zip holds no usable PNG / WebP image. */
    class NoIconsException : IllegalArgumentException("no icons")

    /**
     * The running job, outside any screen: leaving the page, rotating or switching panes doesn't cancel it. Compose
     * reads the state; [finished] holds the last outcome, with what it was and which page says it, until that page has
     * shown it (a new job drops an outcome nobody saw).
     */
    object Task {
        var running by mutableStateOf(false)
            private set
        var progress by mutableIntStateOf(0)
            private set
        enum class Kind { INSTALL, CREATE, CONVERT, UPDATE }

        /**
         * What the running (or last) job does: install a zip, make a library of apps' icons, convert an icon pack, or
         * update an installed library in place.
         */
        var kind by mutableStateOf(Kind.INSTALL)
            private set

        /** The installed library the running job updates, if it updates one. */
        var replacing by mutableStateOf<String?>(null)
            private set

        /**
         * A job's outcome: [kind], the library it updated ([replace]) and the page that says how it went ([owner]:
         * [OWNER_START] for an update started on the start page, else null: the libraries page, which says it for every
         * other job; both can be on screen side by side).
         */
        class Finished(val result: Result<LibraryRef>, val kind: Kind, val owner: String?, val replace: String?)

        var finished by mutableStateOf<Finished?>(null)
        const val OWNER_START = "start"

        /** What the last update changed, for its Undo. */
        @Volatile
        var undo: UpdateUndo? = null

        private val main = Handler(Looper.getMainLooper())

        /**
         * [community]: the catalog entry the zip came from (docs/COMMUNITY.md), recorded on the library. [replace]: the
         * installed library this zip updates (its icons replaced, its place, switch and choices kept).
         */
        fun install(ctx: Context, inspection: Inspection, community: String? = null, replace: String? = null) {
            val app = ctx.applicationContext
            val id = Safe.communityId(community)
            run(if (replace != null) Kind.UPDATE else Kind.INSTALL, replace) { p -> fromZip(app, inspection, id, p).copy(zip = true) }
        }

        /** A library of [apps]' icons: as HomeTint shows them now, or from icon pack [pack]; [replace]: updates that library. */
        fun create(ctx: Context, info: NewLibrary, content: Content, apps: List<AppEntry>, pack: PackOptions? = null, replace: String? = null,
                   from: String? = null) {
            val app = ctx.applicationContext
            val what = if (replace != null) Kind.UPDATE else if (pack == null) Kind.CREATE else Kind.CONVERT
            // (A new version made on the create page: its name and shape are what the user left there.)
            if (pack == null) run(what, replace, from) { p -> Libraries.create(app, info, content, apps, p).copy(edited = true) }
            else run(what, replace, from) { p -> createFromPack(app, info, content, pack, apps, p).copy(edited = true) }
        }

        /**
         * A new version of converted library [lib], made at once from its pack as it is now with the choices it was made
         * with (packUpdate, worked out on the job's thread). [from]: the page that says how it went.
         */
        fun updateFromPack(ctx: Context, lib: LibraryRef, from: String? = null) {
            val app = ctx.applicationContext
            run(Kind.UPDATE, lib.id, from) { p ->
                val plan = packUpdate(app, lib) ?: throw NoIconsException()
                createFromPack(app, plan.info, plan.content, plan.options, plan.apps, p).copy(edited = true)
            }
        }

        private fun run(what: Kind, replace: String?, from: String? = null, job: ((Int) -> Unit) -> Made) {
            if (running) return
            running = true
            kind = what
            replacing = replace
            finished = null
            progress = 0
            Thread({
                val r = runCatching {
                    val made = job { n -> main.post { progress = n } }
                    if (made.icons.isEmpty()) throw NoIconsException()
                    if (replace != null) replaceLibrary(replace, made)
                    else {
                        val id = newId()
                        Store.writeLibrary(id, made.icons)
                        made.entry(id, null).also { ref -> Store.update { it.copy(libraries = it.libraries + ref) } }
                    }
                }
                main.post {
                    running = false
                    replacing = null
                    finished = Finished(r, what, from, replace)
                }
            }, "HomeTintLibrary").start()
        }
    }

    /**
     * What a job made: its icons, and the library entry for them ([old]: the library it updates, or null). [zip]: from a
     * zip (an update drops how the library was made here); [edited]: made on the create page, whose name and shape win.
     */
    data class Made(
        val icons: List<LibIcon>,
        val zip: Boolean = false,
        val edited: Boolean = false,
        val entry: (id: String, old: LibraryRef?) -> LibraryRef,
    )

    /** Undo of an update: the entry and icons before, and per-app settings it moved (key -> before and after). */
    class UpdateUndo(
        val lib: LibraryRef,
        val icons: List<LibIcon>,
        val rules: Map<String, Pair<AppRule?, AppRule?>>,
        val colorRules: Map<String, Pair<ColorRule?, ColorRule?>>,
    )

    /**
     * Replaces library [id]'s icons with [made]'s: its place in the list, its switch, the shape chosen when it was applied
     * and a name the user gave stay (see [merged]); per-app settings that use its icons move to the same app's (or
     * name's) new icon. What changed is kept for [Task.undo].
     */
    @WorkerThread
    private fun replaceLibrary(id: String, made: Made): LibraryRef {
        if (Store.config.libraries.none { it.id == id }) throw IllegalStateException("library removed")
        val oldIcons = Store.libraryIcons(id)
        Store.keepFilesForUndo()
        Store.writeLibrary(id, made.icons)
        var ref: LibraryRef? = null
        var undo: UpdateUndo? = null
        Store.update { c ->
            val old = c.libraries.firstOrNull { it.id == id } ?: return@update c
            val r = merged(old, made.entry(id, old), made.zip, made.edited)
            val m = remap(c, id, oldIcons, made.icons)
            ref = r
            undo = UpdateUndo(old, oldIcons, diff(c.rules, m.rules), diff(c.colorRules, m.colorRules))
            m.copy(libraries = c.libraries.map { if (it.id == id) r else it })
        }
        // The icons changed even when the entry didn't: previews and the launcher read them again.
        Store.touched()
        val result = ref ?: throw IllegalStateException("library removed")
        Task.undo = undo
        return result
    }

    private fun <V> diff(before: Map<String, V>, after: Map<String, V>): Map<String, Pair<V?, V?>> =
        (before.keys + after.keys).filter { before[it] != after[it] }.associateWith { before[it] to after[it] }

    /** Puts back what update [u] changed; per-app settings changed again since stay as they are now. */
    @WorkerThread
    fun undo(u: UpdateUndo) {
        Store.keepFilesForUndo()
        Store.writeLibrary(u.lib.id, u.icons)
        Store.update { c ->
            if (c.libraries.none { it.id == u.lib.id }) return@update c
            val rules = LinkedHashMap(c.rules)
            for ((k, v) in u.rules) if (rules[k] == v.second) { if (v.first == null) rules.remove(k) else rules[k] = v.first!! }
            val colors = LinkedHashMap(c.colorRules)
            for ((k, v) in u.colorRules) if (colors[k] == v.second) { if (v.first == null) colors.remove(k) else colors[k] = v.first!! }
            c.copy(libraries = c.libraries.map { if (it.id == u.lib.id) u.lib else it }, rules = rules, colorRules = colors)
        }
        Store.touched()
    }

    /**
     * [new] (an update's entry) with what belongs to the user from [old]: its place and switch, the shape chosen when it
     * was applied and a name the user gave (unless [edited]: made on the create page, where both were shown). An update
     * bringing colour icons the library didn't have is switched off, so turning it on asks how they are drawn. From a
     * [zip], how it was made here no longer applies.
     */
    internal fun merged(old: LibraryRef, new: LibraryRef, zip: Boolean = false, edited: Boolean = false): LibraryRef {
        val keepName = old.renamed && !edited
        return new.copy(
            id = old.id,
            enabled = old.enabled && !(old.color == 0 && new.color > 0),
            saved = old.saved,
            shape = if (edited || !old.enabled) new.shape else old.shape,
            name = if (keepName) old.name else new.name,
            renamed = keepName,
            translations = if (keepName) new.translations.mapValues { (_, t) -> t.copy(name = null) }.filterValues { it.description != null }
            else new.translations,
            community = new.community ?: old.community,
            libId = new.libId ?: old.libId,
            source = if (zip) null else new.source ?: old.source,
        )
    }

    /**
     * Per-app settings that use [old] icons of library [libId] (Monet rules made from it, colour icons picked from it)
     * pointed at the icon for the same app in [new], else the one with the same name; left as they are when it has none.
     */
    internal fun remap(c: Config, libId: String, old: List<LibIcon>, new: List<LibIcon>): Config {
        fun match(o: LibIcon) = new.firstOrNull { it.color == o.color && o.target != null && it.target == o.target }
            ?: new.firstOrNull { it.color == o.color && it.name == o.name }
        // The old icon a setting of [key] used: the file is a content hash, so several apps may share it; the one for
        // that app (or its package) first.
        fun oldIcon(key: String, file: String?, color: Boolean): LibIcon? {
            val same = old.filter { it.color == color && it.file == file }
            return same.firstOrNull { it.target == key } ?: same.firstOrNull { it.target == key.substringBefore('/') } ?: same.firstOrNull()
        }
        val rules = c.rules.mapValues { (key, r) ->
            val origin = r.origin
            if (r.kind != Rules.Kind.FILE || origin?.kind != Origin.KIND_LIBRARY || origin.library != libId) return@mapValues r
            val o = oldIcon(key, r.arg, false) ?: return@mapValues r
            val n = match(o) ?: return@mapValues r
            r.copy(arg = n.file, origin = origin.copy(name = n.name))
        }
        val colors = c.colorRules.mapValues { (key, r) ->
            if (r.from != "library" || r.file == null) return@mapValues r
            val o = oldIcon(key, r.file, true) ?: return@mapValues r
            val n = match(o) ?: return@mapValues r
            r.copy(file = n.file)
        }
        return c.copy(rules = rules, colorRules = colors)
    }

    /**
     * The installed library [meta] (a zip being imported) is a version of: the same id, else the one from the same
     * community entry; null when none. [sure] is false for a guess (same name and author, no id), offered but not chosen.
     */
    fun existing(meta: Meta, name: String, community: String?): Pair<LibraryRef, Boolean>? {
        val libs = Store.config.libraries.filter { !it.saved }
        // The same community entry: the server lets only its uploader replace it.
        community?.let { c -> libs.firstOrNull { it.community == c }?.let { return it to true } }
        meta.id?.let { id ->
            libs.firstOrNull { it.libId == id }?.let { lib ->
                // Anyone can write an id: another author, or another community entry, makes it a guess.
                val sameAuthor = lib.author.isEmpty() || meta.author.isEmpty() || lib.author.equals(meta.author, ignoreCase = true)
                val sameEntry = community == null || lib.community == null || lib.community == community
                return lib to (sameAuthor && sameEntry)
            }
        }
        if (meta.id != null) return null
        val guess = libs.firstOrNull { it.libId == null && it.name.equals(name, ignoreCase = true) && it.author.equals(meta.author, ignoreCase = true) }
        return guess?.let { it to false }
    }

    // Layout and limits of a library zip: the shared format module (the community server checks the same).
    private const val MAX_ENTRY_BYTES = LibraryZip.MAX_ENTRY_BYTES
    private const val MAX_TOTAL_BYTES = 256L shl 20
    /** Images declaring a larger side are refused unread (a small file can declare an enormous picture). */
    const val MAX_IMAGE_SIDE = LibraryZip.MAX_IMAGE_SIDE
    /** Largest side of a stored colour icon. */
    private const val COLOR_MAX = 512
    private val PACKAGE = Safe.PACKAGE
    private const val INFO = LibraryZip.INFO
    private const val FORMAT = LibraryZip.FORMAT
    private val UNSAFE = Regex("[\\\\/:*?\"<>|\\x00-\\x1f]")

    // ---- reading a zip ---------------------------------------------------------------------------------------------

    /** A library's info as its zip states it (format 2), or what is known of a plain zip. All text is cleaned. */
    data class Meta(
        val format: Int,
        val name: String?,
        val author: String,
        val description: String,
        val version: String,
        val license: String = "",
        val homepage: String? = null,
        val shape: ColorShape = ColorShape.KEEP,
        val translations: Map<String, LocalText> = emptyMap(),
        /** App -> the app whose folder it uses ("aliases"): both are targets. */
        val aliases: Map<String, String> = emptyMap(),
        /** The zip has an info file that couldn't be read as JSON: read as format 2 anyway, and the preview says so. */
        val broken: Boolean = false,
        /** The library's own id (§4.4), if it has one. */
        val id: String? = null,
    ) {
        companion object {
            fun of(i: LibraryInfo) = Meta(
                i.format, i.name, i.author, i.description, i.version, i.license, i.homepage, ColorShape.of(i.shape),
                i.translations, i.aliases, i.broken, i.id,
            )
        }
    }

    /** One icon in a zip being looked at: where it is, what it is called, and the app it belongs to (if any). */
    data class Entry(val path: String, val name: String, val target: String?)

    /**
     * A zip copied into the cache and read, before anything is installed: what the preview shows and what install
     * stores. [matched] counts this phone's apps that would get an icon from it.
     */
    class Inspection(
        val file: File,
        val name: String,
        val meta: Meta,
        val mono: List<Entry>,
        val color: List<Entry>,
        val cover: String?,
        val matched: Int,
    ) {
        /** The name to show in [locale] (the info's translation, if any). */
        fun title(locale: java.util.Locale) = local(locale)?.name ?: name

        /** The description to show in [locale]. */
        fun about(locale: java.util.Locale) = local(locale)?.description ?: meta.description

        private fun local(locale: java.util.Locale) = Safe.pickLanguage(meta.translations.keys, locale)?.let { meta.translations[it] }
    }

    /** Copies [uri] into the cache and reads its info and icons; nothing is installed. [fallbackName]: plain zips. */
    @WorkerThread
    fun inspect(ctx: Context, uri: Uri, fallbackName: String): Inspection {
        val dir = File(ctx.cacheDir, "incoming").apply { mkdirs() }
        // Copies left by an earlier preview that was closed without installing.
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { if (now - it.lastModified() > 3_600_000L) it.delete() }
        val file = File(dir, newId() + ".zip")
        val input = ctx.contentResolver.openInputStream(uri) ?: throw IllegalArgumentException("unreadable")
        input.use { i ->
            file.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = i.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_TOTAL_BYTES) throw IllegalArgumentException("too big")
                    o.write(buf, 0, n)
                }
            }
        }
        try {
            return read(ctx, file, fallbackName)
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
    }

    private fun read(ctx: Context, file: File, fallbackName: String): Inspection {
        val activities = launcherActivities(ctx)
        val installed = activities.keys
        LibraryZip.open(file).use { z ->
            // (Image headers checked here, so the preview's counts are what installing brings.)
            val scan = LibraryZip.scan(z) { e -> runCatching { z.getInputStream(e).use(ImageHeader::usable) }.getOrDefault(false) }
            val meta = Meta.of(scan.info)
            val dialer = { pkg: String -> activities[pkg]?.firstOrNull { it.contains("Dialtacts") } }
            val mono = ArrayList<Entry>()
            val color = ArrayList<Entry>()
            var cover: String? = null
            for (item in scan.items) {
                when (item.kind) {
                    LibraryZip.Kind.COVER -> cover = item.raw
                    LibraryZip.Kind.COLOR -> color += Entry(item.raw, LibraryZip.displayName(item.path), LibraryZip.colorTarget(item.path))
                    LibraryZip.Kind.MONO -> mono += Entry(item.raw, LibraryZip.displayName(item.path), LibraryZip.monoTarget(item.path, dialer))
                }
            }
            // Aliases: another app using the same files (an older HomeTint just doesn't know them).
            for ((alias, of) in meta.aliases) {
                mono.filter { it.target == of }.forEach { mono += Entry(it.path, alias, alias) }
                color.filter { it.target == of }.forEach { color += Entry(it.path, alias, alias) }
            }
            if (mono.isEmpty() && color.isEmpty()) throw NoIconsException()
            val matched = (mono.mapNotNull { it.target } + color.mapNotNull { it.target })
                .mapTo(HashSet()) { it.substringBefore('/') }.count { it in installed }
            val name = meta.name?.takeIf { it.isNotBlank() } ?: fallbackName
            return Inspection(file, name, meta, mono, color, cover, matched)
        }
    }

    /** A small image of one icon in an inspected zip, for the preview (Monet icons: the mask). */
    @WorkerThread
    fun thumbnail(file: File, path: String, size: Int): Bitmap? = runCatching {
        ZipFile(file).use { z ->
            val e = z.getEntry(path) ?: return null
            val bytes = z.getInputStream(e).use { readLimited(it, MAX_ENTRY_BYTES) } ?: return null
            decodeSampled(bytes, size)
        }
    }.getOrNull()

    /** An inspected zip's icons, as a new library (switched off until it is applied) or an update of one. */
    @WorkerThread
    private fun fromZip(ctx: Context, s: Inspection, community: String?, progress: (Int) -> Unit): Made {
        val installed = launcherActivities(ctx).keys
        val icons = ArrayList<LibIcon>()
        var cover: String? = null
        try {
            ZipFile(s.file).use { z ->
                var total = 0L
                fun bytes(path: String): ByteArray? {
                    val e = z.getEntry(path) ?: return null
                    val b = z.getInputStream(e).use { readLimited(it, MAX_ENTRY_BYTES) } ?: return null
                    total += b.size
                    return if (total > MAX_TOTAL_BYTES) null else b
                }
                for (e in s.mono) {
                    val mask = bytes(e.path)?.let(::normalize) ?: continue
                    icons += LibIcon(e.name, Store.saveMask(mask), e.target)
                    if (icons.size % 25 == 0) progress(icons.size)
                }
                for (e in s.color) {
                    val png = bytes(e.path)?.let(::normalizeColor) ?: continue
                    icons += LibIcon(e.name, Store.saveColor(png), e.target, color = true)
                    if (icons.size % 25 == 0) progress(icons.size)
                }
                cover = s.cover?.let(::bytes)?.let(::normalizeColor)?.let(Store::saveColor)
            }
        } finally {
            s.file.delete()
        }
        val matched = icons.mapNotNullTo(HashSet()) { it.target?.substringBefore('/')?.takeIf(installed::contains) }.size
        return Made(icons) { id, _ ->
            LibraryRef(
                id, s.name, false, icons.count { !it.color }, matched,
                author = s.meta.author, description = s.meta.description, version = s.meta.version,
                color = icons.count { it.color }, cover = cover, shape = s.meta.shape,
                translations = s.meta.translations, license = s.meta.license, homepage = s.meta.homepage,
                community = community, libId = s.meta.id,
            )
        }
    }

    fun newId(): String = "L" + ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** An id for a library made here ("id" in its info, §4.4), so its later versions can update it elsewhere. */
    fun newLibId(): String = "hometint-" + ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    // ---- making a library ------------------------------------------------------------------------------------------

    /** What a new library holds. */
    enum class Content(val mono: Boolean, val color: Boolean) {
        MONO(true, false), COLOR(false, true), BOTH(true, true);

        companion object {
            fun of(mono: Boolean, color: Boolean) = if (mono && color) BOTH else if (color) COLOR else MONO
        }
    }

    /** A new library's info; [libId]: kept from the library an update replaces. */
    data class NewLibrary(
        val name: String,
        val author: String,
        val description: String,
        val version: String = "",
        val license: String = "",
        val homepage: String? = null,
        val shape: ColorShape = ColorShape.KEEP,
        val libId: String? = null,
    ) {
        companion object {
            fun of(lib: LibraryRef) = NewLibrary(lib.name, lib.author, lib.description, lib.version, lib.license, lib.homepage, lib.shape, lib.libId)
        }
    }

    /** Converting icon pack [pack]: [whole] every icon it has (not only this phone's apps); [direct] its icons are monochrome. */
    data class PackOptions(val pack: String, val whole: Boolean = false, val direct: Boolean = false)

    /** The libraries converted from an icon pack that has been updated since: library id -> the pack's new version. */
    @WorkerThread
    fun packUpdates(ctx: Context, libraries: List<LibraryRef>): Map<String, String> = libraries.mapNotNull { l ->
        val s = l.source?.takeIf { it.kind == LibSource.PACK } ?: return@mapNotNull null
        val now = PackInfo.of(ctx, s.pack ?: return@mapNotNull null) ?: return@mapNotNull null
        if (now.versionCode > s.packVersion) l.id to now.version else null
    }.toMap()

    /** A new version of a converted library, ready for Task.create (the job itself runs there). */
    class PackUpdate(val info: NewLibrary, val content: Content, val apps: List<AppEntry>, val options: PackOptions)

    /**
     * Converted library [lib] made again from its pack as it is now, with everything the create page starts an update
     * from: its info, the version the pack has now, what it was made with (Monet and/or colour icons, every icon or
     * this phone's apps) and the apps it covers. Null if it was not converted from a pack, the pack is gone or none of
     * its apps are left.
     */
    @WorkerThread
    fun packUpdate(ctx: Context, lib: LibraryRef): PackUpdate? {
        val made = lib.source?.takeIf { it.kind == LibSource.PACK } ?: return null
        val pack = made.pack ?: return null
        val meta = IconPacks.meta(ctx, pack) ?: return null
        val items = runCatching { IconPacks.items(ctx, pack) }.getOrDefault(emptyList())
        val apps = Apps.load(ctx).filter { e -> items.any { IconPacks.matches(it, e.pkg, e.component.className) } }
        val content = Content.of(made.mono, made.color)
        val all = made.whole && content == Content.MONO
        val covered = Store.libraryIcons(lib.id).mapNotNullTo(HashSet()) { it.target }
        val chosen = apps.filter { it.activityTarget in covered || it.pkg in covered }
        if (!all && chosen.isEmpty()) return null
        val info = NewLibrary.of(lib).copy(
            version = meta.version.ifEmpty { moe.shiomi.hometint.format.Versions.next(lib.version) },
            shape = if (content.color) lib.shape else ColorShape.KEEP,
        )
        return PackUpdate(info, content, chosen, PackOptions(pack, whole = all, direct = meta.mono && content.mono))
    }

    /** What an installed icon pack says about itself: its name and version (and its version code, to notice updates). */
    data class PackInfo(val name: String, val version: String, val versionCode: Long) {
        companion object {
            fun of(ctx: Context, pkg: String): PackInfo? = runCatching {
                val pm = ctx.packageManager
                val pi = pm.getPackageInfo(pkg, 0)
                PackInfo(
                    Safe.text(pi.applicationInfo?.loadLabel(pm)?.toString(), LibraryRef.NAME_MAX),
                    Safe.text(pi.versionName, LibraryRef.VERSION_MAX),
                    pi.longVersionCode,
                )
            }.getOrNull()
        }
    }

    /** The library entry for icons made here (created or converted); [installed]: this phone's apps. */
    private fun madeEntry(id: String, info: NewLibrary, icons: List<LibIcon>, source: LibSource, installed: Set<String>, cover: String? = null) = LibraryRef(
        id, info.name, false, icons.count { !it.color }, icons.mapNotNullTo(HashSet()) { it.target?.substringBefore('/')?.takeIf(installed::contains) }.size,
        author = info.author, description = info.description, version = info.version, color = icons.count { it.color },
        license = info.license, homepage = info.homepage, shape = info.shape, cover = cover,
        libId = info.libId ?: newLibId(), source = source,
    )

    /**
     * A library of these apps' icons as HomeTint shows them now, each matched to its app: to share (it starts
     * switched off, so nothing changes here). Monet icons: own masks are copied as they are, other glyphs are drawn
     * without the app's size setting (a per-app setting, as with every library). Colour icons: the app's own icon.
     */
    @WorkerThread
    private fun create(ctx: Context, info: NewLibrary, content: Content, apps: List<AppEntry>, progress: (Int) -> Unit): Made {
        val c = Store.config
        val rules = Store.previewRules(c)
        val icons = ArrayList<LibIcon>()
        for (e in apps) {
            val target = Apps.targetOf(e)
            if (content.mono) {
                runCatching { currentMask(ctx, e, Apps.ruleFor(c, e).second, rules) }.getOrNull()?.let {
                    icons += LibIcon(e.label, Store.saveMask(it), target)
                }
            }
            if (content.color) {
                runCatching { currentColor(ctx, e) }.getOrNull()?.let { icons += LibIcon(e.label, Store.saveColor(it), target, color = true) }
            }
            if (icons.size % 10 == 0) progress(icons.size)
        }
        val installed = launcherActivities(ctx).keys
        return Made(icons) { id, _ -> madeEntry(id, info, icons, LibSource(LibSource.CREATED, mono = content.mono, color = content.color), installed) }
    }

    /**
     * A library from an installed icon pack: each app's colour icon is the pack's drawable for it, and with
     * [Content.mono] a Monet icon: the drawable itself when the pack's icons are monochrome ([PackOptions.direct], e.g.
     * Lawnicons), else generated from it (the global generation mode), as an app page does with a pack icon. The apps on
     * this phone that the pack covers, or with [PackOptions.whole] every icon in it (matched by package, so apps
     * installed later are covered too).
     */
    @WorkerThread
    private fun createFromPack(ctx: Context, info: NewLibrary, content: Content, o: PackOptions, apps: List<AppEntry>, progress: (Int) -> Unit): Made {
        val pack = o.pack
        val items = IconPacks.items(ctx, pack)
        // A themed-icon map (Lawnicons) names each package's glyph; the first entry for a package counts.
        val themed = if (o.direct && content.mono) IconPacks.themed(ctx, pack).reversed().associateBy { it.pkg } else emptyMap()
        val mode = Store.config.genMode
        val icons = ArrayList<LibIcon>()
        /** One app or activity: the pack's drawable as the colour icon, its glyph (or one generated from it) as the Monet icon. */
        fun make(target: String, label: String, item: IconPacks.Item?, useThemed: Boolean) {
            val full = item?.let { IconPacks.drawable(ctx, pack, it.drawable) }
            if (content.color && full != null) draw(full, PACK_SIZE)?.let { icons += LibIcon(label, Store.saveColor(Store.png(it)), target, color = true) }
            if (!content.mono) return
            val glyph = themed[target.substringBefore('/')]?.takeIf { useThemed }?.let { IconPacks.drawable(ctx, pack, it.drawable) }
            packMask(full, glyph, o.direct, mode)?.let { icons += LibIcon(label, Store.saveMask(it), target) }
        }
        if (o.whole) {
            val todo = wholeTargets(items, themed)
            var n = 0
            for ((target, v) in todo) {
                make(target, v.first, v.second, useThemed = '/' !in target)
                if (++n % 25 == 0) progress(icons.size)
                if (icons.size >= Config.MAX_LIBRARY_ICONS - 2) break
            }
        } else {
            for ((n, e) in apps.withIndex()) {
                val item = items.firstOrNull { IconPacks.matches(it, e.pkg, e.component.className) }
                if (item == null && e.pkg !in themed) continue
                make(Apps.targetOf(e), e.label, item, useThemed = true)
                if (n % 10 == 0) progress(icons.size)
            }
        }
        val versionCode = PackInfo.of(ctx, pack)?.versionCode ?: 0
        val source = LibSource(LibSource.PACK, pack, versionCode, content.mono, content.color, o.whole, o.direct)
        val installed = launcherActivities(ctx).keys
        return Made(icons) { id, _ -> madeEntry(id, info, icons, source, installed) }
    }

    /**
     * A pack icon's Monet icon (mask): with [direct], a monochrome pack's glyph ([themedGlyph] from its themed-icon map,
     * else the one in [full]), its shape (alpha) as it is, placed like every Monet icon (centred, the size HomeTint's
     * glyphs have), since packs draw theirs on canvases of their own; otherwise generated from [full] ([mode]).
     */
    private fun packMask(full: Drawable?, themedGlyph: Drawable?, direct: Boolean, mode: GenMode): Bitmap? = if (direct) {
        (themedGlyph ?: full?.let(::glyphOf))?.let { draw(it, GLYPH_SOURCE) }?.let { runCatching { MonoGenerator.fromBitmap(it, GenMode.SILHOUETTE) }.getOrNull() }
    } else {
        full?.let { draw(it, MONO_SOURCE) }?.let { runCatching { MonoGenerator.fromBitmap(it, mode) }.getOrNull() }
    }

    /**
     * App [e]'s icon as a library converted from [pack] would hold it, at [size]: with Monet icons, the Monet icon made
     * as the conversion makes it ([direct]: the pack's glyph; [themed]: its themed-icon map), drawn in the wallpaper's
     * themed colours; colour icons only, the pack's drawable. Null when the pack has no icon for it.
     */
    @WorkerThread
    fun packPreview(ctx: Context, pack: String, items: List<IconPacks.Item>, themed: Map<String, IconPacks.Themed>, e: AppEntry,
                    content: Content, direct: Boolean, size: Int): Bitmap? {
        val item = items.firstOrNull { IconPacks.matches(it, e.pkg, e.component.className) }
        val full = item?.let { IconPacks.drawable(ctx, pack, it.drawable) }
        if (!content.mono) return full?.let { draw(it, size) }
        val glyph = themed[e.pkg]?.takeIf { direct }?.let { IconPacks.drawable(ctx, pack, it.drawable) }
        val mask = packMask(full, glyph, direct, Store.config.genMode) ?: return null
        return Previews.themed(ctx, mask.toDrawable(ctx.resources), size)
    }

    /** App [e]'s own icon in full colour, as a library's colour icon takes it, at [size]. */
    @WorkerThread
    fun colorPreview(ctx: Context, e: AppEntry, size: Int): Bitmap? = Resolver.rawIcon(ctx.packageManager, e.info)?.let { draw(it, size) }

    /** The glyph in a monochrome pack's drawable: an adaptive icon's monochrome layer, else its foreground; else itself. */
    private fun glyphOf(d: Drawable): Drawable =
        if (d is AdaptiveIconDrawable) {
            (if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) d.monochrome else null) ?: d.foreground ?: d
        } else d

    private fun draw(d: Drawable, size: Int): Bitmap? = runCatching {
        val b = createBitmap(size, size)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(b))
        b
    }.getOrNull()

    /**
     * Every icon of a pack as target -> (label, item): the first drawable named for a package covers the package (so
     * apps installed later are covered too); another one for one of its activities covers that activity; packages only
     * in the themed-icon map ([themed]) come last, without an item.
     */
    internal fun wholeTargets(items: List<IconPacks.Item>, themed: Map<String, IconPacks.Themed>): LinkedHashMap<String, Pair<String, IconPacks.Item?>> {
        val todo = LinkedHashMap<String, Pair<String, IconPacks.Item?>>()
        for (item in items) {
            for (t in item.components.mapNotNull { packTarget(it) }) {
                val pkg = t.substringBefore('/')
                val label = item.name ?: Safe.text(item.drawable, 120)
                if (pkg !in todo) todo[pkg] = label to item
                else if ('/' in t && t !in todo && todo[pkg]?.second?.drawable != item.drawable) todo[t] = label to item
            }
        }
        for ((pkg, t) in themed) if (pkg !in todo) todo[pkg] = (t.name ?: pkg) to null
        return todo
    }

    /** "ComponentInfo{pkg/act}" (an icon pack's appfilter entry) as a target "pkg/act" (".act" made full); null if invalid. */
    internal fun packTarget(component: String): String? {
        val inner = component.trim().removePrefix("ComponentInfo{").removeSuffix("}")
        val pkg = inner.substringBefore('/')
        if (!Safe.isPackage(pkg)) return null
        val act = inner.substringAfter('/', "").let { if (it.startsWith(".")) pkg + it else it }
        return if (act.isEmpty()) pkg else Safe.target("$pkg/$act") ?: pkg
    }

    private const val PACK_SIZE = 512
    private const val MONO_SOURCE = 256
    /** A monochrome pack's glyph is drawn at this size before it is placed. */
    private const val GLYPH_SOURCE = 384

    private fun currentMask(ctx: Context, e: AppEntry, rule: AppRule?, rules: Rules): ByteArray? {
        if (rule?.kind == Rules.Kind.FILE) {
            rule.arg?.let { id -> File(Store.iconsDir, "$id.png").takeIf { it.isFile }?.let { return it.readBytes() } }
        }
        val r = Resolver.resolve(ctx, e.component, e.info, rules, Store.localFiles)
        val glyph = r.glyph?.let { if (r.scale != 1f && it is InsetDrawable) it.drawable else it } ?: return null
        return Glyphs.render(glyph)
    }

    /** The app's own icon, full colour, as a square PNG. */
    private fun currentColor(ctx: Context, e: AppEntry): ByteArray? {
        val d = Resolver.rawIcon(ctx.packageManager, e.info) ?: return null
        val size = 256
        val b = createBitmap(size, size)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(b))
        return Store.png(b)
    }

    // ---- writing a zip ---------------------------------------------------------------------------------------------

    /** File name for a library's zip. */
    fun fileName(name: String): String = name.replace(UNSAFE, "_").trim().ifEmpty { "HomeTint" } + ".zip"

    /**
     * Writes [lib] as a zip in format 2 (docs/LIBRARY_FORMAT.md): its info, cover, "<package>/monochrome.png" and
     * "<package>/icon.png" (or "<package>/<Activity>_…" for one entry point), Monet icons without an app under
     * "icons/". On another phone it matches the apps by itself. Returns the icons written.
     */
    @WorkerThread
    fun writeZip(lib: LibraryRef, out: OutputStream): Int {
        val used = HashSet<String>()
        var n = 0
        ZipOutputStream(BufferedOutputStream(out)).use { z ->
            fun put(path: String, f: File) {
                z.putNextEntry(ZipEntry(path))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
            z.putNextEntry(ZipEntry(INFO))
            z.write(JSONObject().apply {
                put("format", FORMAT)
                put("name", lib.name)
                lib.libId?.let { put("id", it) }
                if (lib.author.isNotEmpty()) put("author", lib.author)
                if (lib.description.isNotEmpty()) put("description", lib.description)
                if (lib.version.isNotEmpty()) put("version", lib.version)
                if (lib.license.isNotEmpty()) put("license", lib.license)
                lib.homepage?.let { put("homepage", it) }
                if (lib.shape != ColorShape.KEEP) put("shape", lib.shape.id)
                if (lib.translations.isNotEmpty()) put("translations", LibraryRef.translationsJson(lib.translations))
                put("app", "HomeTint")
                put("app_version", BuildConfig.VERSION_NAME)
            }.toString(2).toByteArray())
            z.closeEntry()
            lib.cover?.let { File(Store.colorsDir, "$it.png") }?.takeIf { it.isFile }?.let { put("cover.png", it) }
            for (icon in Store.libraryIcons(lib.id)) {
                val f = File(if (icon.color) Store.colorsDir else Store.iconsDir, "${icon.file}.png")
                if (!f.isFile) continue
                val path = zipPath(icon, used) ?: continue
                used += path
                put(path, f)
                n++
            }
        }
        return n
    }

    private fun zipPath(icon: LibIcon, used: Set<String>): String? {
        val suffix = if (icon.color) "icon" else "monochrome"
        val t = icon.target
        if (t != null) {
            val pkg = t.substringBefore('/')
            val act = t.substringAfter('/', "").let { if (it.startsWith(".")) pkg + it else it }
            val p = if (act.isEmpty()) "$pkg/$suffix.png" else "$pkg/${act}_$suffix.png"
            if (PACKAGE.matches(pkg) && p !in used) return p
        }
        // A colour icon without an app can't be used on another phone.
        if (icon.color) return null
        val base = icon.name.replace(UNSAFE, "_").trim().ifEmpty { "icon" }.take(80)
        var p = "icons/$base.png"
        var i = 2
        while (p in used) p = "icons/$base (${i++}).png"
        return p
    }

    /** Library [lib] as a zip in the cache (one at a time) and the address other apps may read it from. */
    @WorkerThread
    fun shareFile(ctx: Context, lib: LibraryRef): Uri {
        val dir = File(ctx.cacheDir, "shared").apply {
            deleteRecursively()
            mkdirs()
        }
        val f = File(dir, fileName(lib.name))
        f.outputStream().use { writeZip(lib, it) }
        return androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }

    // ---- the saved library -----------------------------------------------------------------------------------------

    /**
     * Adds a mask to the saved library (created on first use, named [defaultName]). The icon becomes [target]'s
     * library match; an older icon matched to the same target stays in the library, unmatched. One at a time: two
     * quick saves could otherwise lose one, or make two saved libraries.
     */
    @WorkerThread
    @Synchronized
    fun save(ctx: Context, defaultName: String, iconName: String, target: String?, mask: ByteArray, source: String? = null): LibraryRef {
        val file = Store.saveMask(mask)
        val existing = Store.config.libraries.firstOrNull { it.saved }
        val id = existing?.id ?: newId()
        val icons = Store.libraryIcons(id)
            .filterNot { it.file == file && it.target == target }
            .map { if (target != null && !it.color && it.target == target) it.copy(target = null) else it } + LibIcon(iconName, file, target, source)
        Store.writeLibrary(id, icons)
        val installed = launcherActivities(ctx).keys
        val matched = icons.mapNotNullTo(HashSet()) { it.target?.substringBefore('/')?.takeIf(installed::contains) }.size
        var result = existing ?: LibraryRef(id, defaultName, true, 0, 0, saved = true)
        Store.update { c ->
            val cur = c.libraries.firstOrNull { it.id == id }
            result = (cur ?: result).copy(count = icons.count { !it.color }, matched = matched)
            c.copy(libraries = if (cur != null) c.libraries.map { if (it.id == id) result else it } else c.libraries + result)
        }
        return result
    }

    /** Matched apps among the installed ones (for the list summary after app installs/removals). */
    fun matchedCount(ctx: Context, id: String): Int {
        val installed = launcherActivities(ctx).keys
        return Store.libraryIcons(id).mapNotNullTo(HashSet()) { it.target?.substringBefore('/')?.takeIf(installed::contains) }.size
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    private fun launcherActivities(ctx: Context): Map<String, List<String>> =
        ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .groupBy({ it.activityInfo.packageName }, { it.activityInfo.name })

    /** Most bytes read from one image file someone picks or drops. */
    const val MAX_IMAGE_BYTES = 32 shl 20

    /** The stream's bytes, or null when there are more than [max]. */
    internal fun readLimited(input: InputStream, max: Int): ByteArray? = LibraryZip.readLimited(input, max)

    /**
     * Decodes an image no larger than [max] on its longer side. The size is read first: a small file can declare an
     * enormous picture, so one declaring more than [MAX_IMAGE_SIDE] on a side is refused unread.
     */
    internal fun decodeSampled(bytes: ByteArray, max: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val big = maxOf(bounds.outWidth, bounds.outHeight)
        if (big <= 0 || bounds.outWidth > MAX_IMAGE_SIDE || bounds.outHeight > MAX_IMAGE_SIDE) return null
        val o = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (big / (o.inSampleSize * 2) >= max) o.inSampleSize *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    }

    /**
     * A Monet icon as a PNG of our own: transparent square icons are drawn again as they are (at most MASK_MAX), opaque
     * images become a generated mask. Null if not an image. (Never the original bytes: whatever else the file carried
     * stays out.)
     */
    private fun normalize(bytes: ByteArray): ByteArray? {
        val b = decodeSampled(bytes, Keys.MASK_MAX) ?: return null
        if (b.width < 16 || b.height < 16) return null
        if (b.width == b.height && b.width <= Keys.MASK_MAX && MonoGenerator.hasTransparency(b)) return Store.png(b)
        return MonoGenerator.fromImportedMono(b)?.let(Store::png)
    }

    /** A colour icon as a square PNG of our own, at most [COLOR_MAX] px (centred on transparency when it isn't square). */
    internal fun normalizeColor(bytes: ByteArray): ByteArray? {
        val b = decodeSampled(bytes, COLOR_MAX) ?: return null
        if (b.width < 16 || b.height < 16) return null
        val side = minOf(COLOR_MAX, maxOf(b.width, b.height))
        if (b.width == b.height && b.width <= COLOR_MAX) return Store.png(b)
        val out = createBitmap(side, side)
        val k = side / maxOf(b.width, b.height).toFloat()
        val w = b.width * k
        val h = b.height * k
        Canvas(out).drawBitmap(b, null, RectF((side - w) / 2, (side - h) / 2, (side + w) / 2, (side + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        return Store.png(out)
    }
}
