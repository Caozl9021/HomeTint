// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

import io.github.shiomimio.hometint.core.Resolver
import io.github.shiomimio.hometint.BuildConfig
import android.graphics.drawable.InsetDrawable
import org.json.JSONObject
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.io.File
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.SecureRandom
import java.util.zip.ZipInputStream
import io.github.shiomimio.hometint.core.Keys
import io.github.shiomimio.hometint.core.MonoGenerator

/**
 * Icon libraries: a zip of monochrome icons imported by the user (nothing is bundled). Icons are matched to apps by
 * name: {@code <package>/monochrome.png}, {@code <package>/<Activity>_monochrome.png} (system redraw layout), or a
 * file named after the package. Unmatched icons can still be picked by hand.
 */
object Libraries {
    /** The zip holds no usable PNG / WebP image. */
    class NoIconsException : IllegalArgumentException("no icons")

    /**
     * The running import, outside any screen: leaving the page, rotating or switching panes doesn't cancel it.
     * Compose reads the state; [result] holds the last outcome until a screen has shown it.
     */
    object Task {
        var running by mutableStateOf(false)
            private set
        var progress by mutableIntStateOf(0)
            private set
        /** The running (or last) job makes a library from apps' icons rather than importing one. */
        var creating by mutableStateOf(false)
            private set
        var result by mutableStateOf<Result<LibraryRef>?>(null)

        private val main = Handler(Looper.getMainLooper())

        fun start(ctx: Context, uri: Uri, name: String) {
            val app = ctx.applicationContext
            run(false) { p -> import(app, uri, name, p) }
        }

        fun create(ctx: Context, name: String, apps: List<AppEntry>) {
            val app = ctx.applicationContext
            run(true) { p -> Libraries.create(app, name, apps, p) }
        }

        private fun run(create: Boolean, job: ((Int) -> Unit) -> LibraryRef) {
            if (running) return
            running = true
            creating = create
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
    private val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    /** Widget-size variants of the redraw layout, e.g. icon_1x2.png. */
    private val SIZE_VARIANT = Regex("_\\d+x\\d+")

    @WorkerThread
    fun import(ctx: Context, uri: Uri, name: String, progress: (Int) -> Unit): LibraryRef {
        val activities = launcherActivities(ctx)
        val icons = ArrayList<LibIcon>()
        val stream = ctx.contentResolver.openInputStream(uri) ?: throw IllegalArgumentException("unreadable")
        stream.use { input ->
            ZipInputStream(BufferedInputStream(input)).use { z ->
                var entries = 0
                var total = 0L
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory) continue
                    val path = e.name.replace('\\', '/')
                    val file = path.substringAfterLast('/')
                    if (path.contains("__MACOSX") || file.startsWith(".")) continue
                    val lower = file.lowercase()
                    if (!lower.endsWith(".png") && !lower.endsWith(".webp")) continue
                    if (SIZE_VARIANT.containsMatchIn(file.substringBeforeLast('.'))) continue
                    if (++entries > MAX_ENTRIES) break
                    val bytes = readLimited(z, MAX_ENTRY_BYTES) ?: continue
                    total += bytes.size
                    if (total > MAX_TOTAL_BYTES) break
                    val mask = normalize(bytes) ?: continue
                    icons += LibIcon(displayName(path), Store.saveMask(mask), match(path, activities))
                    if (icons.size % 25 == 0) progress(icons.size)
                }
            }
        }
        if (icons.isEmpty()) throw NoIconsException()
        val id = newId()
        Store.writeLibrary(id, icons)
        val installed = activities.keys
        return LibraryRef(id, name, true, icons.size, icons.count { it.target?.substringBefore('/') in installed })
    }

    /**
     * A library of these apps' glyphs as HomeTint shows them now, each matched to its app: to share (it starts
     * switched off, so the home screen doesn't change). Own masks are copied as they are; other glyphs are drawn
     * without the app's size setting, which stays a per-app setting as with every library.
     */
    @WorkerThread
    fun create(ctx: Context, name: String, apps: List<AppEntry>, progress: (Int) -> Unit): LibraryRef {
        val c = Store.config
        val rules = Store.previewRules(c)
        val icons = ArrayList<LibIcon>()
        for (e in apps) {
            val mask = runCatching { currentMask(ctx, e, Apps.ruleFor(c, e).second, rules) }.getOrNull() ?: continue
            icons += LibIcon(e.label, Store.saveMask(mask), Apps.targetOf(e))
            if (icons.size % 10 == 0) progress(icons.size)
        }
        if (icons.isEmpty()) throw NoIconsException()
        val id = newId()
        Store.writeLibrary(id, icons)
        return LibraryRef(id, name, false, icons.size, icons.size)
    }

    private fun currentMask(ctx: Context, e: AppEntry, rule: AppRule?, rules: io.github.shiomimio.hometint.core.Rules): ByteArray? {
        if (rule?.kind == io.github.shiomimio.hometint.core.Rules.Kind.FILE) {
            rule.arg?.let { id -> File(Store.iconsDir, "$id.png").takeIf { it.isFile }?.let { return it.readBytes() } }
        }
        val r = Resolver.resolve(ctx, e.component, e.info, rules, Store.localFiles)
        val glyph = r.glyph?.let { if (r.scale != 1f && it is InsetDrawable) it.drawable else it } ?: return null
        return Glyphs.render(glyph)
    }

    /** Name of the entry that carries a shared library's name (import reads it; it isn't an icon). */
    private const val INFO = "hometint-library.json"
    private val UNSAFE = Regex("[\\\\/:*?\"<>|\\x00-\\x1f]")

    /** File name for a library's zip. */
    fun fileName(name: String): String = name.replace(UNSAFE, "_").trim().ifEmpty { "HomeTint" } + ".zip"

    /**
     * Writes library [id] as a zip in the layout import reads: "<package>/monochrome.png" or
     * "<package>/<Activity>_monochrome.png" for icons matched to an app, "icons/<name>.png" for the rest, so a shared
     * library matches the apps on another phone by itself. Its name travels in [INFO]. Returns the icons written.
     */
    @WorkerThread
    fun writeZip(id: String, name: String, out: OutputStream): Int {
        val used = HashSet<String>()
        var n = 0
        ZipOutputStream(BufferedOutputStream(out)).use { z ->
            z.putNextEntry(ZipEntry(INFO))
            z.write(JSONObject().put("format", 1).put("name", name).put("app", "HomeTint")
                .put("version", BuildConfig.VERSION_NAME).toString(2).toByteArray())
            z.closeEntry()
            for (icon in Store.libraryIcons(id)) {
                val f = File(Store.iconsDir, "${icon.file}.png")
                if (!f.isFile) continue
                val path = zipPath(icon, used)
                used += path
                z.putNextEntry(ZipEntry(path))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
                n++
            }
        }
        return n
    }

    private fun zipPath(icon: LibIcon, used: Set<String>): String {
        val t = icon.target
        if (t != null) {
            val pkg = t.substringBefore('/')
            val act = t.substringAfter('/', "").let { if (it.startsWith(".")) pkg + it else it }
            val p = if (act.isEmpty()) "$pkg/monochrome.png" else "$pkg/${act}_monochrome.png"
            if (PACKAGE.matches(pkg) && p !in used) return p
        }
        val base = icon.name.replace(UNSAFE, "_").trim().ifEmpty { "icon" }.take(80)
        var p = "icons/$base.png"
        var i = 2
        while (p in used) p = "icons/$base (${i++}).png"
        return p
    }

    /** The name a zip shared from HomeTint carries; null for other zips. Reads only its first entries. */
    @WorkerThread
    fun sharedName(ctx: Context, uri: Uri): String? = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(BufferedInputStream(input)).use { z ->
                repeat(3) {
                    val e = z.nextEntry ?: return@use null
                    if (e.name == INFO) {
                        val bytes = readLimited(z, 64 shl 10) ?: return@use null
                        return@use JSONObject(String(bytes)).optString("name").trim().take(80).ifEmpty { null }
                    }
                }
                null
            }
        }
    }.getOrNull()

    /** Library [id] as a zip in the cache (one at a time) and the address other apps may read it from. */
    @WorkerThread
    fun shareFile(ctx: Context, id: String, name: String): Uri {
        val dir = File(ctx.cacheDir, "shared").apply {
            deleteRecursively()
            mkdirs()
        }
        val f = File(dir, fileName(name))
        f.outputStream().use { writeZip(id, name, it) }
        return androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }

    fun newId(): String = "L" + ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /**
     * Adds a mask to the saved library (created on first use, named [defaultName]). The icon becomes [target]'s
     * library match; an older icon matched to the same target stays in the library, unmatched.
     */
    @WorkerThread
    @Synchronized
    fun save(ctx: Context, defaultName: String, iconName: String, target: String?, mask: ByteArray, source: String? = null): LibraryRef {
        val file = Store.saveMask(mask)
        val existing = Store.config.libraries.firstOrNull { it.saved }
        val id = existing?.id ?: newId()
        val icons = Store.libraryIcons(id)
            .filterNot { it.file == file && it.target == target }
            .map { if (target != null && it.target == target) it.copy(target = null) else it } + LibIcon(iconName, file, target, source)
        Store.writeLibrary(id, icons)
        val installed = launcherActivities(ctx).keys
        val matched = icons.mapNotNullTo(HashSet()) { it.target?.substringBefore('/')?.takeIf(installed::contains) }.size
        var result = existing ?: LibraryRef(id, defaultName, true, 0, 0, saved = true)
        Store.update { c ->
            val cur = c.libraries.firstOrNull { it.id == id }
            result = (cur ?: result).copy(count = icons.size, matched = matched)
            c.copy(libraries = if (cur != null) c.libraries.map { if (it.id == id) result else it } else c.libraries + result)
        }
        return result
    }

    /** Matched apps among the installed ones (for the list summary after app installs/removals). */
    fun matchedCount(ctx: Context, id: String): Int {
        val installed = launcherActivities(ctx).keys
        return Store.libraryIcons(id).mapNotNullTo(HashSet()) { it.target?.substringBefore('/')?.takeIf(installed::contains) }.size
    }

    private fun launcherActivities(ctx: Context): Map<String, List<String>> =
        ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .groupBy({ it.activityInfo.packageName }, { it.activityInfo.name })

    private fun readLimited(input: InputStream, max: Int): ByteArray? {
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

    /** Keeps transparent icons as they are; opaque images become a generated mask. Null if not an image. */
    private fun normalize(bytes: ByteArray): ByteArray? {
        // Size first: a small file can declare a huge image (16k x 16k would need a gigabyte).
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val big = maxOf(bounds.outWidth, bounds.outHeight)
        if (big <= 0) return null
        val o = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (big / (o.inSampleSize * 2) >= Keys.MASK_MAX) o.inSampleSize *= 2
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o) ?: return null
        if (b.width < 16 || b.height < 16) return null
        // Kept byte for byte only when small enough; larger ones are scaled down (the launcher decodes every mask in use).
        if (b.width == b.height && b.width <= Keys.MASK_MAX && MonoGenerator.hasTransparency(b)) return bytes
        return MonoGenerator.fromImportedMono(b)?.let(Store::png)
    }

    private fun displayName(path: String): String {
        val parts = path.split('/').filter { it.isNotEmpty() }
        val file = parts.last().substringBeforeLast('.')
        val dir = parts.getOrNull(parts.size - 2)
        return if (dir != null && PACKAGE.matches(dir)) "$dir/$file" else file
    }

    /** The app this icon belongs to, from its path; null if the name says nothing. */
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
                if (prefix.contains('.')) return "$dir/$prefix"
            }
            return null
        }
        val name = base.removeSuffix("_monochrome")
        return if (PACKAGE.matches(name)) name else null
    }
}
