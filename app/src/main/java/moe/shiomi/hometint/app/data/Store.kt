// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.core.content.edit
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import io.github.libxposed.service.XposedService
import moe.shiomi.hometint.app.Edition
import moe.shiomi.hometint.app.Xposed
import moe.shiomi.hometint.core.IconRender
import moe.shiomi.hometint.core.Keys
import moe.shiomi.hometint.core.Resolver
import moe.shiomi.hometint.core.Rules
import org.json.JSONObject

/**
 * The module configuration: kept in this app's files, published to the launcher through LSPosed (remote
 * preferences for the rules, remote files for the icon masks). Every edit is saved and published, debounced.
 */
// [app] is the Application context (see init), which lives as long as the process: no Activity is ever kept here.
@SuppressLint("StaticFieldLeak")
object Store {
    private const val TAG = "HomeTint"
    private const val PUBLISH_DELAY_MS = 500L
    private const val GC_MIN_AGE_MS = 10 * 60_000L
    /** How long files a removed library or a replaced configuration needs are kept, so Undo can bring them back. */
    private const val UNDO_HOLD_MS = 5 * 60_000L

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private val libIndex = ConcurrentHashMap<String, List<LibIcon>>()

    /** Single thread for all file and LSPosed work, so saves, publishes and imports never interleave. */
    val io: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "HomeTintStore") }

    @Volatile
    var config = Config()
        private set

    /** Bumped on every change; previews key their caches on it. */
    @Volatile
    var revision = 0L
        private set

    val iconsDir get() = File(app.filesDir, "icons").apply { mkdirs() }
    /** Colour icons of libraries (and their covers): "c" + SHA-1, never sent to the launcher. */
    val colorsDir get() = File(app.filesDir, "colors").apply { mkdirs() }
    val sourcesDir get() = File(app.filesDir, "sources").apply { mkdirs() }
    val librariesDir get() = File(app.filesDir, "libraries").apply { mkdirs() }
    private val configFile get() = File(app.filesDir, "config.json")
    private fun state() = app.getSharedPreferences("publish", Context.MODE_PRIVATE)

    fun init(ctx: Context) {
        app = ctx.applicationContext
        config = runCatching { Config.fromJson(JSONObject(configFile.readText())) }.getOrElse { Config() }
    }

    fun observe(l: () -> Unit) {
        listeners += l
    }

    fun unobserve(l: () -> Unit) {
        listeners -= l
    }

    /** Compose observes this: read it in a composable to recompose on every configuration change. */
    val tick = androidx.compose.runtime.mutableIntStateOf(0)

    private fun changed() {
        synchronized(this) { revision++ }
        main.post {
            tick.intValue++
            listeners.forEach { it() }
        }
    }

    /** Something the configuration refers to changed (a library's icons): previews and the launcher read it again. */
    fun touched() {
        changed()
        main.post { schedulePublish() }
    }

    fun update(f: (Config) -> Config) {
        val c: Config
        synchronized(this) {
            c = f(config)
            if (c == config) return
            config = c
        }
        // The latest one, whatever thread changed it last (saves of older configs could otherwise land after it).
        io.execute { save(config) }
        changed()
        schedulePublish()
    }

    fun setRule(target: String, rule: AppRule?) = update { c ->
        val m = LinkedHashMap(c.rules)
        if (rule == null || rule.isNoop) m.remove(target) else m[target] = rule
        c.copy(rules = m)
    }

    /** A configuration with its libraries' icon lists, taken before a reset or a restored backup so it can be undone. */
    class Snapshot internal constructor(internal val config: Config, internal val libraries: Map<String, List<LibIcon>>)

    @Volatile
    private var gcHoldUntil = 0L

    /** Keeps files the configuration no longer refers to for a while, so an Undo can bring them back. */
    fun keepFilesForUndo() {
        gcHoldUntil = System.currentTimeMillis() + UNDO_HOLD_MS
    }

    /** The current configuration, for [restore]; keeps the files it refers to for a while. */
    @WorkerThread
    fun snapshot(): Snapshot {
        keepFilesForUndo()
        val c = config
        return Snapshot(c, c.libraries.associate { it.id to libraryIcons(it.id) })
    }

    @WorkerThread
    fun restore(s: Snapshot) {
        keepFilesForUndo()
        s.libraries.forEach { (id, icons) -> writeLibrary(id, icons) }
        replaceAll(s.config)
    }

    /** Undoable reset: returns what was replaced. */
    @WorkerThread
    fun reset(): Snapshot = snapshot().also { replaceAll(Config()) }

    @WorkerThread
    internal fun replaceAll(c: Config) {
        synchronized(this) { config = c }
        libIndex.clear()
        save(c)
        changed()
        main.post { schedulePublish() }
    }

    @WorkerThread
    private fun save(c: Config) {
        val tmp = File(configFile.path + ".tmp")
        tmp.writeText(c.toJson().toString(1))
        tmp.renameTo(configFile)
    }

    // ---- icon files ----------------------------------------------------------------------------------------------

    private fun hash(prefix: Char, bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-1").digest(bytes)
        return prefix + d.joinToString("") { "%02x".format(it) }
    }

    /**
     * HomeTint's PNG [f] as small as PngCompress makes it, without changing how a pixel looks: for what leaves the phone
     * (libraries shared, exported or uploaded, icon packs). Kept in the cache under its own name (a content hash: never
     * stale); the file as it is when that is smaller or it can't be read.
     */
    @WorkerThread
    fun smallest(f: File): ByteArray = smallest(f.name) { f.readBytes() }

    /** PNG [bytes] as [smallest] makes a file of them: cached by their id as [kind] (a colour icon's is its file's). */
    @WorkerThread
    fun smallest(bytes: ByteArray, kind: Char): ByteArray = smallest(hash(kind, bytes) + ".png") { bytes }

    private fun smallest(name: String, read: () -> ByteArray): ByteArray {
        val cache = File(File(app.cacheDir, "png-min").apply { mkdirs() }, name)
        if (cache.isFile && cache.length() > 0) return cache.readBytes()
        val original = read()
        // (Not premultiplied: the pixels exactly as the file has them.)
        val o = BitmapFactory.Options().apply {
            inPremultiplied = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val b = BitmapFactory.decodeByteArray(original, 0, original.size, o) ?: return original
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val small = runCatching { moe.shiomi.hometint.format.PngCompress.encode(b.width, b.height, px) }.getOrNull()
        b.recycle()
        val best = if (small != null && small.size < original.size) small else original
        runCatching { writeAtomic(cache, best) }
        return best
    }

    /** The id [bytes] are stored under as a mask ('i'), a colour icon ('c') or a source image ('s'): their hash. */
    fun idOf(kind: Char, bytes: ByteArray): String = hash(kind, bytes)

    fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    /** Stores a mask (white glyph on transparent, 108 dp canvas) and returns its id. */
    @WorkerThread
    fun saveMask(bytes: ByteArray): String {
        val id = hash('i', bytes)
        val f = File(iconsDir, "$id.png")
        if (!f.isFile) writeAtomic(f, bytes)
        return id
    }

    @WorkerThread
    fun saveMask(b: Bitmap) = saveMask(png(b))

    /** Stores a colour icon (PNG) and returns its id. */
    @WorkerThread
    fun saveColor(bytes: ByteArray): String {
        val id = hash('c', bytes)
        val f = File(colorsDir, "$id.png")
        if (!f.isFile) writeAtomic(f, bytes)
        return id
    }

    fun color(id: String?): Bitmap? =
        if (Config.isColorId(id)) BitmapFactory.decodeFile(File(colorsDir, "$id.png").path) else null

    /** Stores an original image (for regenerating a mask with another mode) and returns its id. */
    @WorkerThread
    fun saveSource(b: Bitmap): String = saveSource(png(b))

    @WorkerThread
    fun saveSource(bytes: ByteArray): String {
        val id = hash('s', bytes)
        val f = File(sourcesDir, "$id.png")
        if (!f.isFile) writeAtomic(f, bytes)
        return id
    }

    fun mask(id: String?): Bitmap? =
        if (Keys.isFileId(id)) BitmapFactory.decodeFile(File(iconsDir, "$id.png").path) else null

    fun source(id: String?): Bitmap? =
        if (id != null && id.matches(Regex("s[0-9a-f]{40}"))) BitmapFactory.decodeFile(File(sourcesDir, "$id.png").path) else null

    // (A temporary file of its own each time: images are saved from several threads at once, as a restore does, and two
    // of them may be the same picture.)
    private fun writeAtomic(f: File, bytes: ByteArray) {
        val tmp = File.createTempFile(f.name, ".tmp", f.parentFile)
        try {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f) && !f.isFile) throw IOException("not saved: ${f.name}")
        } finally {
            tmp.delete()
        }
    }

    /** Masks for previews, alpha-only (a quarter of ARGB), up to 8 MB; ids are content hashes, so never stale. */
    private val previewMasks = object : android.util.LruCache<String, Bitmap>(8 shl 20) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    val localFiles = Resolver.Files { id ->
        previewMasks.get(id) ?: mask(id)?.let { argb ->
            val a = IconRender.toAlpha8(argb) ?: argb
            if (a !== argb) argb.recycle()
            previewMasks.put(id, a)
            a
        }
    }

    // ---- libraries ------------------------------------------------------------------------------------------------

    fun libraryIcons(id: String): List<LibIcon> = libIndex.getOrPut(id) {
        runCatching { Config.libIconsFromJson(JSONObject(File(librariesDir, "$id.json").readText())) }.getOrElse { emptyList() }
    }

    @WorkerThread
    fun writeLibrary(id: String, icons: List<LibIcon>) {
        writeAtomic(File(librariesDir, "$id.json"), Config.libIconsToJson(icons).toString().toByteArray())
        libIndex[id] = icons
    }

    /** A library taken out of the configuration and where it was, for [restoreLibrary]. */
    class Removed internal constructor(internal val lib: LibraryRef, internal val index: Int)

    /** Removes a library; its file stays until garbage collection, so the removal can be undone. */
    fun deleteLibrary(id: String): Removed? {
        keepFilesForUndo()
        var removed: Removed? = null
        update { c ->
            val i = c.libraries.indexOfFirst { it.id == id }
            if (i < 0) c else {
                removed = Removed(c.libraries[i], i)
                c.copy(libraries = c.libraries.filterIndexed { j, _ -> j != i })
            }
        }
        return removed
    }

    fun restoreLibrary(r: Removed) {
        keepFilesForUndo()
        update { c ->
            if (c.libraries.any { it.id == r.lib.id }) c
            else c.copy(libraries = c.libraries.toMutableList().apply { add(r.index.coerceAtMost(size), r.lib) })
        }
    }

    /** target -> mask id from the enabled libraries (first library wins); [installed] limits it to those apps. */
    /**
     * The libraries whose icons a pack made now holds, for its credits: each applied library that gives at least one
     * app here its Monet or colour icon (the first library wins an app, as in libraryMap and colorMap), and the ones
     * icons set app by app came from. In the order they are applied.
     */
    fun creditedLibraries(c: Config, installed: Set<String>?): List<LibraryRef> {
        val used = LinkedHashSet<String>()
        val mono = HashSet<String>()
        val color = HashSet<String>()
        for (lib in c.libraries) {
            if (!lib.enabled) continue
            for (icon in libraryIcons(lib.id)) {
                val t = icon.target ?: continue
                if (installed != null && t.substringBefore('/') !in installed) continue
                val won = if (icon.color) color.add(t) else mono.add(t)
                if (won) used += lib.id
            }
        }
        c.rules.values.mapNotNullTo(used) { r -> r.origin?.takeIf { it.kind == Origin.KIND_LIBRARY }?.library }
        val byId = c.libraries.associateBy { it.id }
        return used.mapNotNull { byId[it] }
    }

    fun libraryMap(c: Config, installed: Set<String>?): LinkedHashMap<String, String> =
        libraryOwners(c, installed).mapValuesTo(LinkedHashMap()) { it.value.second }

    /** As [libraryMap], with the library each mask comes from: target -> (library id, mask id). */
    fun libraryOwners(c: Config, installed: Set<String>?): LinkedHashMap<String, Pair<String, String>> {
        val out = LinkedHashMap<String, Pair<String, String>>()
        for (lib in c.libraries) {
            if (!lib.enabled) continue
            for (icon in libraryIcons(lib.id)) {
                if (icon.color) continue
                val t = icon.target ?: continue
                if (installed != null && t.substringBefore('/') !in installed) continue
                // A borrowed icon's copy stands in only for the rule it was saved with.
                if (icon.source != null && c.rules[t]?.line()?.substringBefore(' ') != icon.source) continue
                out.putIfAbsent(t, lib.id to icon.file)
            }
        }
        return out
    }

    /**
     * target -> "file:shape" for colour icons from the applied libraries (first library wins); [installed] limits it
     * to those apps.
     */
    fun colorMap(c: Config, installed: Set<String>?): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        // Set one by one first: a chosen icon, or the system's own (no colour icon from any library).
        val own = HashSet<String>()
        for ((t, r) in c.colorRules) {
            if (installed != null && t.substringBefore('/') !in installed) continue
            own += t
            // ("-": the system's own icon; published so an entry point set this way doesn't fall back to its package.)
            out[t] = r.file?.let { it + ":" + r.shape.id } ?: "-"
        }
        for (lib in c.libraries) {
            if (!lib.enabled || lib.color == 0) continue
            for (icon in libraryIcons(lib.id)) {
                if (!icon.color) continue
                val t = icon.target ?: continue
                if (installed != null && t.substringBefore('/') !in installed) continue
                if (t in own || t.substringBefore('/') in own) continue
                out.putIfAbsent(t, icon.file + ":" + lib.shape.id)
            }
        }
        return out
    }

    /** The configuration as the hook sees it, for previews (libraries unfiltered). */
    fun previewRules(c: Config = config): Rules = Rules.parse(
        c.rulesText(),
        libraryMap(c, null).entries.joinToString("\n") { "${it.key}=${it.value}" },
        c.chainText(), c.scale, c.genMode.id, false, revision,
    )

    // ---- publishing -----------------------------------------------------------------------------------------------

    private val publishTask = Runnable {
        io.execute {
            publish(force = false)
            SystemIcons.request(app, config)
        }
    }

    fun schedulePublish() {
        // (The no-root edition has no launcher side: its icons go out as icon packs.)
        if (!Edition.MODULE) return
        main.removeCallbacks(publishTask)
        main.postDelayed(publishTask, PUBLISH_DELAY_MS)
    }

    /** Requests made before LSPosed connected to the app; carried out once it does (io thread only). */
    private var pendingRefresh = false
    private var pendingRearm = false

    fun onServiceBound() = io.execute {
        publish(force = pendingRefresh)
        SystemIcons.request(app, config)
        pendingRefresh = false
        if (pendingRearm) rearmNow()
    }

    /** The system icon files once more where the last run didn't go through (root may have been granted since). */
    fun syncSystemIcons() {
        if (Edition.MODULE) io.execute { SystemIcons.request(app, config) }
    }

    /** Republishes with a new stamp, so the launcher rebuilds its icons even if nothing changed. */
    fun refreshLauncher() = io.execute {
        if (!Edition.MODULE) return@execute
        if (Xposed.service == null) pendingRefresh = true else publish(force = true)
    }

    /** Re-arms a crash guard that switched the module off in the launcher. */
    fun rearmGuard() = io.execute { rearmNow() }

    @WorkerThread
    private fun rearmNow() {
        if (!Edition.MODULE) return
        val s = Xposed.service
        pendingRearm = s == null
        if (s == null) return
        runCatching {
            s.getRemotePreferences(Keys.GROUP).edit(commit = true) { putLong(Keys.GUARD_RESET, System.currentTimeMillis()) }
        }.onFailure { Log.w(TAG, "re-arm failed", it) }
    }

    private fun installedPackages(): Set<String> =
        app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .mapTo(HashSet()) { it.activityInfo.packageName }

    /** Publishing has its own lock: update() takes the Store's on the main thread, and a publish may upload for long. */
    private val publishLock = Any()

    @WorkerThread
    fun publish(force: Boolean): Boolean = synchronized(publishLock) { publishLocked(force) }

    private fun publishLocked(force: Boolean): Boolean {
        if (!Edition.MODULE) return false
        val s = Xposed.service ?: return false
        val c = config
        return try {
            val installedNow = installedPackages()
            val library = libraryMap(c, installedNow)
            val colors = colorMap(c, installedNow)
            val colorsText = colors.entries.joinToString("\n") { "${it.key}=${it.value}" }
            val colorFiles = colors.values.filter { it != "-" }.mapTo(LinkedHashSet()) { it.substringBefore(':') }
            val files = LinkedHashSet<String>()
            c.rules.values.forEach { if (it.kind == Rules.Kind.FILE) it.arg?.let(files::add) }
            files += library.values
            val rulesText = c.rulesText()
            val libraryText = library.entries.joinToString("\n") { "${it.key}=${it.value}" }
            val chain = c.chainText()
            val digest = listOf(rulesText, libraryText, chain, c.scale, c.genMode.id, c.debug, c.scope.id, colorsText, files.sorted()).toString()
            val prefs = s.getRemotePreferences(Keys.GROUP)
            val st = state()
            val published = st.getString("digest", null) == digest && prefs.getLong(Keys.STAMP, 0) == st.getLong("stamp", -1)
            if (published && !force) return true

            val remote = s.listRemoteFiles().toHashSet()
            upload(s, files - remote, iconsDir)
            upload(s, colorFiles - remote, colorsDir)
            val stamp = System.currentTimeMillis()
            // A forced republish draws every icon again (part of each app's icon-cache state); an edit keeps it.
            val rebuild = if (force) stamp else st.getLong("rebuild", 0)
            // (Committed, not applied: LSPosed passes it on to the launcher when written.)
            prefs.edit(commit = true) {
                putString(Keys.RULES, rulesText)
                putString(Keys.LIBRARY, libraryText)
                putString(Keys.CHAIN, chain)
                putFloat(Keys.SCALE, c.scale)
                putString(Keys.GEN_MODE, c.genMode.id)
                putString(Keys.SCOPE, c.scope.id)
                putString(Keys.COLORS, colorsText)
                putBoolean(Keys.DEBUG, c.debug)
                putLong(Keys.STAMP, stamp)
                putLong(Keys.REBUILD, rebuild)
            }
            st.edit {
                putString("digest", digest)
                putLong("stamp", stamp)
                putLong("rebuild", rebuild)
            }
            // Masks the launcher no longer needs.
            for (id in remote) {
                if (Keys.isFileId(id) && id !in files || Config.isColorId(id) && id !in colorFiles) s.deleteRemoteFile(id)
            }
            collectGarbage(c)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "publish failed", t)
            false
        }
    }

    /** Copies the files [ids] from [dir] ("<id>.png") to LSPosed's remote files, where the launcher reads them. */
    private fun upload(s: XposedService, ids: Set<String>, dir: File) {
        for (id in ids) {
            val f = File(dir, "$id.png")
            if (!f.isFile) continue
            s.openRemoteFile(id).use { pfd ->
                FileOutputStream(pfd.fileDescriptor).use { out ->
                    out.channel.truncate(0)
                    out.write(f.readBytes())
                }
            }
        }
    }

    /**
     * Deletes local masks, sources and library files nothing refers to: only files older than a few minutes (in-flight
     * edits survive), and nothing while an Undo may still need them.
     */
    @WorkerThread
    private fun collectGarbage(c: Config) {
        if (System.currentTimeMillis() < gcHoldUntil) return
        val keepIcons = HashSet<String>()
        val keepSources = HashSet<String>()
        c.rules.values.forEach { r ->
            if (r.kind == Rules.Kind.FILE) r.arg?.let(keepIcons::add)
            r.origin?.src?.let(keepSources::add)
        }
        val keepColors = HashSet<String>()
        c.libraries.forEach { lib ->
            libraryIcons(lib.id).forEach { if (it.color) keepColors += it.file else keepIcons += it.file }
            lib.cover?.let(keepColors::add)
        }
        c.colorRules.values.forEach { r -> r.file?.let(keepColors::add) }
        // Versions before updates installed by themselves, while those can still be looked at and undone.
        runCatching { LibraryUpdates.heldFiles(app) }.getOrNull()?.let { (masks, colors) ->
            keepIcons += masks
            keepColors += colors
        }
        val now = System.currentTimeMillis()
        iconsDir.listFiles()?.forEach { f ->
            if (f.name.removeSuffix(".png") !in keepIcons && now - f.lastModified() > GC_MIN_AGE_MS) f.delete()
        }
        sourcesDir.listFiles()?.forEach { f ->
            if (f.name.removeSuffix(".png") !in keepSources && now - f.lastModified() > GC_MIN_AGE_MS) f.delete()
        }
        colorsDir.listFiles()?.forEach { f ->
            if (f.name.removeSuffix(".png") !in keepColors && now - f.lastModified() > GC_MIN_AGE_MS) f.delete()
        }
        val libIds = c.libraries.mapTo(HashSet()) { it.id }
        librariesDir.listFiles()?.forEach { f ->
            if (f.name.removeSuffix(".json") !in libIds && now - f.lastModified() > GC_MIN_AGE_MS) f.delete()
        }
    }
}
