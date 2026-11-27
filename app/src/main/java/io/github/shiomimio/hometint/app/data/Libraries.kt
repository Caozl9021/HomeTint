// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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
import io.github.shiomimio.hometint.BuildConfig
import io.github.shiomimio.hometint.core.Keys
import io.github.shiomimio.hometint.core.MonoGenerator
import io.github.shiomimio.hometint.core.Resolver
import io.github.shiomimio.hometint.core.Rules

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
     * reads the state; [result] holds the last outcome until a screen has shown it.
     */
    object Task {
        var running by mutableStateOf(false)
            private set
        var progress by mutableIntStateOf(0)
            private set
        enum class Kind { INSTALL, CREATE, CONVERT }

        /** What the running (or last) job does: install a zip, make a library of apps' icons, or convert an icon pack. */
        var kind by mutableStateOf(Kind.INSTALL)
            private set
        var result by mutableStateOf<Result<LibraryRef>?>(null)

        private val main = Handler(Looper.getMainLooper())

        fun install(ctx: Context, inspection: Inspection) {
            val app = ctx.applicationContext
            run(Kind.INSTALL) { p -> install(app, inspection, p) }
        }

        /** A library of [apps]' icons: as HomeTint shows them now, or from icon pack [pack]. */
        fun create(ctx: Context, info: NewLibrary, content: Content, apps: List<AppEntry>, pack: String? = null) {
            val app = ctx.applicationContext
            if (pack == null) run(Kind.CREATE) { p -> Libraries.create(app, info, content, apps, p) }
            else run(Kind.CONVERT) { p -> createFromPack(app, info, content, pack, apps, p) }
        }

        private fun run(what: Kind, job: ((Int) -> Unit) -> LibraryRef) {
            if (running) return
            running = true
            kind = what
            progress = 0
            Thread({
                val r = runCatching { job { n -> main.post { progress = n } } }
                r.onSuccess { ref -> Store.update { it.copy(libraries = it.libraries + ref) } }
                main.post {
                    running = false
                    result = r
                }
            }, "HomeTintLibrary").start()
        }
    }

    private const val MAX_ENTRIES = 20_000
    private const val MAX_ENTRY_BYTES = 2 shl 20
    private const val MAX_TOTAL_BYTES = 256L shl 20
    private const val MAX_INFO_BYTES = 64 shl 10
    private const val MAX_ALIASES = 2000
    /** Images declaring a larger side are refused unread (a small file can declare an enormous picture). */
    const val MAX_IMAGE_SIDE = 4096
    /** Largest side of a stored colour icon. */
    private const val COLOR_MAX = 512
    private val PACKAGE = Safe.PACKAGE
    /** Widget-size variants of the redraw layout, e.g. icon_1x2.png. */
    private val SIZE_VARIANT = Regex("_\\d+x\\d+")

    /** Name of the entry that carries a library's info (import reads it; it isn't an icon). */
    private const val INFO = "hometint-library.json"
    private const val FORMAT = 2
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
    )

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
        val zip = try { ZipFile(file) } catch (e: java.util.zip.ZipException) { throw Safe.zipError(e) }
        zip.use { z ->
            if (z.entries().asSequence().any { Safe.escapes(it.name) }) throw Safe.UnsafeZipException()
            // Zipping the library's folder instead of its contents puts everything one level down: that folder is
            // read as the top (only when every file is in it).
            val base = baseFolder(z)
            val info = z.getEntry(base + INFO)
            // (An info file that is there but unreadable means a format 2 library with a typo: not a plain zip.)
            val meta = if (info == null) Meta(0, null, "", "", "")
            else z.getInputStream(info).use { readLimited(it, MAX_INFO_BYTES) }?.let(::parseMeta) ?: Meta(2, null, "", "", "", broken = true)
            val v2 = meta.format >= 2
            val mono = ArrayList<Entry>()
            val color = ArrayList<Entry>()
            var cover: String? = null
            var entries = 0
            for (e in z.entries()) {
                if (e.isDirectory) continue
                // Classified by its path with "/" (zips made on Windows may use "\\"); read later by its own name.
                val raw = e.name
                val path = Safe.zipPath(raw.replace('\\', '/').removePrefix(base)) ?: continue
                val file = path.substringAfterLast('/')
                if (path.contains("__MACOSX") || file.startsWith(".")) continue
                val lower = file.lowercase()
                if (!lower.endsWith(".png") && !lower.endsWith(".webp")) continue
                val base = file.substringBeforeLast('.')
                if (SIZE_VARIANT.containsMatchIn(base)) continue
                if (++entries > MAX_ENTRIES) break
                // (Checked here, so the preview's counts are what installing brings.)
                if (e.size > MAX_ENTRY_BYTES || !usable(z, e)) continue
                if (v2 && path == "cover.png" || v2 && path == "cover.webp") {
                    cover = raw
                    continue
                }
                val colorTarget = if (v2) colorMatch(path, activities) else null
                if (colorTarget != null) color += Entry(raw, displayName(path), colorTarget)
                else mono += Entry(raw, displayName(path), match(path, activities))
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

    /** [e]'s header says 16 to [MAX_IMAGE_SIDE] px on each side; only the header is read. */
    private fun usable(z: ZipFile, e: ZipEntry): Boolean = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        z.getInputStream(e).use { BitmapFactory.decodeStream(it, null, o) }
        o.outWidth in 16..MAX_IMAGE_SIDE && o.outHeight in 16..MAX_IMAGE_SIDE
    }.getOrDefault(false)

    /** "<folder>/" when every entry of [z] is in that one folder and the info file is in it; "" otherwise. */
    private fun baseFolder(z: ZipFile): String {
        if (z.getEntry(INFO) != null) return ""
        var folder: String? = null
        for (e in z.entries()) {
            val name = e.name.replace('\\', '/')
            val first = name.substringBefore('/', "")
            if (first.isEmpty() || first == "__MACOSX") {
                if (first.isEmpty() && !e.isDirectory) return ""
                continue
            }
            if (folder == null) folder = first else if (folder != first) return ""
        }
        val f = folder ?: return ""
        return if (z.getEntry("$f/$INFO") != null) "$f/" else ""
    }

    private fun parseMeta(bytes: ByteArray): Meta? = runCatching {
        val o = JSONObject(String(bytes, Charsets.UTF_8))
        fun text(key: String, max: Int, multiline: Boolean = false) = Safe.text(o.optString(key), max, multiline)
        val aliases = LinkedHashMap<String, String>()
        o.optJSONObject("aliases")?.let { m ->
            for (key in m.keys()) {
                if (aliases.size >= MAX_ALIASES) break
                val alias = Safe.target(key) ?: continue
                val of = Safe.target(m.optString(key)) ?: continue
                if (of != alias) aliases.putIfAbsent(alias, of)
            }
        }
        Meta(
            format = o.optInt("format", 1),
            name = text("name", LibraryRef.NAME_MAX).ifEmpty { null },
            author = text("author", LibraryRef.AUTHOR_MAX),
            description = text("description", LibraryRef.DESCRIPTION_MAX, multiline = true),
            version = text("version", LibraryRef.VERSION_MAX),
            license = text("license", LibraryRef.LICENSE_MAX),
            homepage = Safe.https(o.optString("homepage")),
            shape = ColorShape.of(o.optString("shape")),
            translations = LibraryRef.translationsFrom(o.optJSONObject("translations")),
            aliases = aliases,
        )
    }.getOrNull()

    /** A small image of one icon in an inspected zip, for the preview (Monet icons: the mask). */
    @WorkerThread
    fun thumbnail(file: File, path: String, size: Int): Bitmap? = runCatching {
        ZipFile(file).use { z ->
            val e = z.getEntry(path) ?: return null
            val bytes = z.getInputStream(e).use { readLimited(it, MAX_ENTRY_BYTES) } ?: return null
            decodeSampled(bytes, size)
        }
    }.getOrNull()

    /** Installs an inspected zip as a new library, switched off until it is applied. */
    @WorkerThread
    fun install(ctx: Context, s: Inspection, progress: (Int) -> Unit): LibraryRef {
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
        if (icons.isEmpty()) throw NoIconsException()
        val id = newId()
        Store.writeLibrary(id, icons)
        val matched = icons.mapNotNullTo(HashSet()) { it.target?.substringBefore('/')?.takeIf(installed::contains) }.size
        return LibraryRef(
            id, s.name, false, icons.count { !it.color }, matched,
            author = s.meta.author, description = s.meta.description, version = s.meta.version,
            color = icons.count { it.color }, cover = cover, shape = s.meta.shape,
            translations = s.meta.translations, license = s.meta.license, homepage = s.meta.homepage,
        )
    }

    fun newId(): String = "L" + ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    // ---- making a library ------------------------------------------------------------------------------------------

    /** What a new library holds. */
    enum class Content(val mono: Boolean, val color: Boolean) { MONO(true, false), COLOR(false, true), BOTH(true, true) }

    /** A new library's info. */
    data class NewLibrary(val name: String, val author: String, val description: String)

    /**
     * A library of these apps' icons as HomeTint shows them now, each matched to its app: to share (it starts
     * switched off, so nothing changes here). Monet icons: own masks are copied as they are, other glyphs are drawn
     * without the app's size setting (a per-app setting, as with every library). Colour icons: the app's own icon.
     */
    @WorkerThread
    fun create(ctx: Context, info: NewLibrary, content: Content, apps: List<AppEntry>, progress: (Int) -> Unit): LibraryRef {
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
        if (icons.isEmpty()) throw NoIconsException()
        val id = newId()
        Store.writeLibrary(id, icons)
        return LibraryRef(
            id, info.name, false, icons.count { !it.color }, icons.mapTo(HashSet()) { it.target }.size,
            author = info.author, description = info.description, color = icons.count { it.color },
        )
    }

    /**
     * A library from an installed icon pack: each app's colour icon is the pack's drawable for it, and with
     * [Content.mono] a Monet icon is generated from that drawable (the global generation mode), as an app page does
     * with a pack icon. Only the apps on this phone that the pack covers.
     */
    @WorkerThread
    fun createFromPack(ctx: Context, info: NewLibrary, content: Content, pack: String, apps: List<AppEntry>, progress: (Int) -> Unit): LibraryRef {
        val items = IconPacks.items(ctx, pack)
        val mode = Store.config.genMode
        val icons = ArrayList<LibIcon>()
        for ((n, e) in apps.withIndex()) {
            val b = runCatching { packIcon(ctx, pack, items, e, PACK_SIZE) }.getOrNull() ?: continue
            val target = Apps.targetOf(e)
            if (content.color) icons += LibIcon(e.label, Store.saveColor(Store.png(b)), target, color = true)
            if (content.mono) {
                runCatching { MonoGenerator.fromBitmap(b.scale(MONO_SOURCE, MONO_SOURCE), mode) }.getOrNull()?.let {
                    icons += LibIcon(e.label, Store.saveMask(it), target)
                }
            }
            if (n % 10 == 0) progress(icons.size)
        }
        if (icons.isEmpty()) throw NoIconsException()
        val id = newId()
        Store.writeLibrary(id, icons)
        return LibraryRef(
            id, info.name, false, icons.count { !it.color }, icons.mapTo(HashSet()) { it.target }.size,
            author = info.author, description = info.description, color = icons.count { it.color },
        )
    }

    /** Icon pack [pack]'s drawable for [e] (its activity's entry, else its package's), drawn at [size]; null if none. */
    @WorkerThread
    fun packIcon(ctx: Context, pack: String, items: List<IconPacks.Item>, e: AppEntry, size: Int): Bitmap? {
        val act = e.component.className
        val item = items.firstOrNull { IconPacks.matches(it, e.pkg, act) } ?: return null
        val d = IconPacks.drawable(ctx, pack, item.drawable) ?: return null
        val b = createBitmap(size, size)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(b))
        return b
    }

    private const val PACK_SIZE = 512
    private const val MONO_SOURCE = 256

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
    internal fun readLimited(input: InputStream, max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > max) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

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

    private fun displayName(path: String): String {
        val parts = path.split('/').filter { it.isNotEmpty() }
        val file = parts.last().substringBeforeLast('.')
        val dir = parts.getOrNull(parts.size - 2)
        return Safe.text(if (dir != null && PACKAGE.matches(dir)) "$dir/$file" else file, 120)
    }

    /** The app a colour icon belongs to ("<package>/icon.png", "<package>/<Activity>_icon.png"); null for any other path. */
    private fun colorMatch(path: String, activities: Map<String, List<String>>): String? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        val dir = parts[0]
        val base = parts[1].substringBeforeLast('.')
        if (!PACKAGE.matches(dir)) return null
        if (base == "icon") return dir
        if (base.endsWith("_icon")) return Safe.target("$dir/${base.removeSuffix("_icon")}")
        return null
    }

    /** The app this Monet icon belongs to, from its path; null if the name says nothing. */
    fun match(path: String, activities: Map<String, List<String>>): String? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        val base = parts.last().substringBeforeLast('.')
        val dir = parts.getOrNull(parts.size - 2)
        if (dir != null && PACKAGE.matches(dir)) {
            if (base == "monochrome") return dir
            if (base.endsWith("_monochrome")) {
                val prefix = base.removeSuffix("_monochrome")
                if (prefix == "dialer" && dir == "com.android.contacts") {
                    val act = activities[dir]?.firstOrNull { it.contains("Dialtacts") } ?: return null
                    return "$dir/$act"
                }
                return Safe.target("$dir/$prefix")
            }
            return null
        }
        return Safe.target(base.removeSuffix("_monochrome"))?.takeIf { '/' !in it }
    }
}
