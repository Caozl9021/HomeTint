// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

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
        var result by mutableStateOf<Result<LibraryRef>?>(null)

        private val main = Handler(Looper.getMainLooper())

        fun start(ctx: Context, uri: Uri, name: String) {
            if (running) return
            running = true
            progress = 0
            val app = ctx.applicationContext
            Thread({
                val r = runCatching { import(app, uri, name) { n -> main.post { progress = n } } }
                r.onSuccess { ref -> Store.update { it.copy(libraries = it.libraries + ref) } }
                main.post {
                    running = false
                    result = r
                }
            }, "HomeTintImport").start()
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

    fun newId(): String = "L" + ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /**
     * Adds a mask to the saved library (created on first use, named [defaultName]). The icon becomes [target]'s
     * library match; an older icon matched to the same target stays in the library, unmatched.
     */
    @WorkerThread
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
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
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
