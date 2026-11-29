// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import moe.shiomi.hometint.R
import moe.shiomi.hometint.apk.AndroidAttrs
import moe.shiomi.hometint.apk.ApkWriter
import moe.shiomi.hometint.apk.Axml
import moe.shiomi.hometint.apk.Manifests
import moe.shiomi.hometint.apk.RawZip
import moe.shiomi.hometint.apk.ResConfig
import moe.shiomi.hometint.apk.ResTable
import moe.shiomi.hometint.apk.ResValue
import moe.shiomi.hometint.core.Resolver
import moe.shiomi.hometint.format.Safe
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Calendar
import javax.security.auth.x500.X500Principal
import org.json.JSONArray
import org.json.JSONObject

/**
 * Icon packs made from HomeTint's icons: a small app of their own (an ADW / Nova icon pack), which launchers that use
 * icon packs (Lawnchair, Nova and many others) apply on any phone, without root or LSPosed.
 *
 * A pack holds, for each app on this phone, what HomeTint shows for it: its Monet icon as an adaptive icon in the
 * system's theme colours (resource references, so the launcher's next icon load follows the wallpaper and dark mode)
 * with the glyph as its monochrome layer, or its colour icon. It is HomeTint's template (iconpack/: one Material 3
 * Expressive dialog whose switch hides the pack's launcher entry) with its own manifest, the template's resource table
 * renamed to the pack's package plus the icons and icon map, signed with a key kept in this phone's Android Keystore, and
 * installed with the system installer (the first time the user confirms; later versions update it). A pack is a
 * snapshot: after icons or apps change, it is made again.
 */
object IconPackExport {
    /** Every exported pack's package starts with this ("…iconpack.p" + random hex). */
    const val PACKAGE_PREFIX = "moe.shiomi.hometint.iconpack."
    private const val TAG = "HomeTint"
    /** The template's APK (iconpack/): its code and resources go into every pack. */
    private const val TEMPLATE = "iconpack/template.apk"
    private const val THEME = "Theme.HomeTintPack"
    private const val PAGE_THEME = "Theme.HomeTintPackPage"
    /** The pack's page (iconpack/), and the dialog it opens instead when it was made without one. */
    const val ACTIVITY = "moe.shiomi.hometint.iconpack.PackActivity"
    const val DIALOG_ACTIVITY = "moe.shiomi.hometint.iconpack.PackDialogActivity"
    private const val MIN_SDK = 31

    /**
     * The languages a pack's name and description can be given in besides its own (BCP 47, language or language-region),
     * written as the pack's resources for that locale: launchers show the name in the phone's language.
     */
    val LANGUAGES = listOf(
        "en", "zh-CN", "zh-TW", "zh-HK", "ja", "ko", "de", "es", "fr", "it", "nl", "pl", "pt-BR", "ru", "uk", "tr", "ar",
        "hi", "th", "vi", "id",
    )

    /** A pack's name and description in one more language (either may be empty: the pack's own is shown then). */
    data class Text(val name: String, val description: String)

    /** The resource configuration for [tag]: Android looks resources up with the old ISO codes (in = Indonesian). */
    internal fun configOf(tag: String): ResConfig {
        val parts = tag.split('-')
        val language = when (parts[0]) { "id" -> "in"; "he" -> "iw"; "yi" -> "ji"; else -> parts[0] }
        return ResConfig(language, parts.getOrElse(1) { "" })
    }

    /** What a pack holds for an app: its Monet icon (its colour icon where it has none), or its colour icon only. */
    enum class Style(val id: String) {
        MONET("monet"), COLOR("color");

        companion object {
            fun of(s: String?) = entries.firstOrNull { it.id == s } ?: MONET
        }
    }

    /** A pack made here; [stamp] says what it was made from, to notice when it no longer matches. */
    data class Record(
        val pkg: String,
        val name: String,
        val versionCode: Long,
        val style: Style,
        val hidden: Boolean,
        val icons: Int,
        val stamp: String,
        val at: Long,
        /** Made again by itself when HomeTint's icons change (see [startAuto]). */
        val auto: Boolean = true,
        /** Shown on the pack's page (with [about]): who made it and what it is. */
        val author: String = "",
        val description: String = "",
        val homepage: String? = null,
        /** The pack opens its page ([preview]: the icons, [about]: author and such, [guide]: how to use it), else a dialog. */
        val page: Boolean = true,
        val preview: Boolean = true,
        val about: Boolean = true,
        val guide: Boolean = true,
        /** Name and description in other languages (tag from [LANGUAGES] -> text). */
        val translations: Map<String, Text> = emptyMap(),
    )

    // ---- records -----------------------------------------------------------------------------------------------

    private fun file(ctx: Context) = File(ctx.filesDir, "icon_packs.json")

    /** Bumped whenever the records change (Compose reads it to count packs again). */
    val recordsTick = mutableIntStateOf(0)

    /** The packs made here, as installed. */
    @Synchronized
    fun records(ctx: Context): List<Record> = read(ctx, "packs")

    /** Packs made but not installed yet (the system is installing them or waits for the user). */
    @Synchronized
    fun pending(ctx: Context): List<Record> = read(ctx, "pending")

    private fun read(ctx: Context, key: String): List<Record> = runCatching {
        val a = JSONObject(file(ctx).readText()).optJSONArray(key) ?: return emptyList()
        (0 until minOf(a.length(), 50)).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val pkg = o.optString("pkg").takeIf { it.startsWith(PACKAGE_PREFIX) && Safe.isPackage(it) } ?: return@mapNotNull null
            Record(pkg, Safe.text(o.optString("name"), LibraryRef.NAME_MAX).ifEmpty { pkg }, o.optLong("vc").coerceAtLeast(1),
                Style.of(o.optString("style")), o.optBoolean("hidden", true), o.optInt("icons").coerceAtLeast(0),
                o.optString("stamp"), o.optLong("at"), o.optBoolean("auto", true),
                Safe.text(o.optString("author"), LibraryRef.AUTHOR_MAX), Safe.text(o.optString("desc"), LibraryRef.DESCRIPTION_MAX, multiline = true),
                Safe.https(o.optString("home")), o.optBoolean("page", true), o.optBoolean("preview", true), o.optBoolean("about", true),
                o.optBoolean("guide", true), translations(o.optJSONObject("tr")))
        }
    }.getOrElse { emptyList() }

    /** Stored translations, only of the offered languages and within the usual lengths. */
    private fun translations(o: JSONObject?): Map<String, Text> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, Text>()
        for (tag in LANGUAGES) {
            val t = o.optJSONObject(tag) ?: continue
            val text = Text(Safe.text(t.optString("name"), LibraryRef.NAME_MAX),
                Safe.text(t.optString("desc"), LibraryRef.DESCRIPTION_MAX, multiline = true))
            if (text.name.isNotEmpty() || text.description.isNotEmpty()) out[tag] = text
        }
        return out
    }

    @Synchronized
    private fun save(ctx: Context, packs: List<Record>, pending: List<Record>) {
        fun json(list: List<Record>) = JSONArray().apply {
            list.forEach {
                put(JSONObject().put("pkg", it.pkg).put("name", it.name).put("vc", it.versionCode).put("style", it.style.id)
                    .put("hidden", it.hidden).put("icons", it.icons).put("stamp", it.stamp).put("at", it.at).put("auto", it.auto)
                    .put("author", it.author).put("desc", it.description).put("page", it.page).put("preview", it.preview)
                    .put("about", it.about).put("guide", it.guide).apply {
                        it.homepage?.let { h -> put("home", h) }
                        if (it.translations.isNotEmpty()) put("tr", JSONObject().apply {
                            it.translations.forEach { (tag, t) -> put(tag, JSONObject().put("name", t.name).put("desc", t.description)) }
                        })
                    })
            }
        }
        val f = file(ctx)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(JSONObject().put("packs", json(packs)).put("pending", json(pending)).toString())
        tmp.renameTo(f)
        main.post { recordsTick.intValue++ }
    }

    /** Pack [r] is being installed: kept aside, so a cancelled or failed install leaves its record as it was. */
    @Synchronized
    private fun savePending(ctx: Context, r: Record) = save(ctx, records(ctx), pending(ctx).filter { it.pkg != r.pkg } + r)

    /** Pack [pkg] was installed: its pending record becomes its record. */
    @Synchronized
    fun commitPending(ctx: Context, pkg: String) {
        val p = pending(ctx).firstOrNull { it.pkg == pkg } ?: return
        // (In its place in the list: rows don't move when a pack is updated.)
        val records = records(ctx)
        val next = if (records.any { it.pkg == pkg }) records.map { if (it.pkg == pkg) p else it } else records + p
        save(ctx, next, pending(ctx).filter { it.pkg != pkg })
    }

    @Synchronized
    fun dropPending(ctx: Context, pkg: String) = save(ctx, records(ctx), pending(ctx).filter { it.pkg != pkg })

    @Synchronized
    fun forget(ctx: Context, pkg: String) = save(ctx, records(ctx).filter { it.pkg != pkg }, pending(ctx).filter { it.pkg != pkg })

    fun newPackage(): String = PACKAGE_PREFIX + "p" + ByteArray(4).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    // ---- state --------------------------------------------------------------------------------------------------

    /** The pack being made (its package) and how many icons are done; null when idle. */
    object Task {
        var running by mutableStateOf<String?>(null)
            private set
        var progress by mutableIntStateOf(0)
            private set

        /** Package -> how its last make-and-install went (shown on its row until the page is left). */
        val states = mutableStateMapOf<String, State>()

        private val main = Handler(Looper.getMainLooper())

        /** Makes pack [r] (a new one, or the next version of one) and installs it. */
        fun export(ctx: Context, r: Record) {
            if (running != null) return
            val app = ctx.applicationContext
            running = r.pkg
            progress = 0
            states[r.pkg] = State.Building
            Thread({
                val result = runCatching {
                    // (Above the installed version, whichever way that was installed: a lower one wouldn't install.)
                    val inst = installed(app, r.pkg)
                    val next = if (inst != null && r.versionCode <= inst.versionCode) r.copy(versionCode = inst.versionCode + 1) else r
                    build(app, next) { n -> main.post { progress = n } }
                }
                result.onSuccess { (apk, made) ->
                    savePending(app, made)
                    main.post {
                        running = null
                        states[r.pkg] = State.Installing
                    }
                    try {
                        Installer.install(app, apk, r.pkg)
                    } catch (e: Throwable) {
                        Log.w(TAG, "icon pack: install failed", e)
                        dropPending(app, r.pkg)
                        main.post { states[r.pkg] = State.Failed(e.message ?: e.toString(), false) }
                    }
                }.onFailure { e ->
                    Log.w(TAG, "icon pack: build failed", e)
                    main.post {
                        running = null
                        states[r.pkg] = State.Failed(e.message ?: e.toString(), false)
                    }
                }
            }, "HomeTintPack").start()
        }
    }

    sealed interface State {
        data object Building : State
        data object Installing : State
        /** The system asks the user first: [intent] is its confirmation, shown when the page is in front. */
        data class Confirm(val intent: Intent) : State
        data object Done : State
        /** [conflict]: a package of that name signed with another key is installed (it must be removed first). */
        data class Failed(val message: String, val conflict: Boolean) : State
    }

    // ---- automatic updates ------------------------------------------------------------------------------------------

    /** Changes come in bursts (several settings in a row): a pack is made again this long after the last one. */
    private const val AUTO_DELAY_MS = 10_000L
    private val main = Handler(Looper.getMainLooper())
    @Volatile
    private var appContext: Context? = null
    private val autoTask = Runnable { autoRun() }

    /**
     * Keeps packs set to update automatically in step with HomeTint's icons: after configuration changes, and once at
     * start (apps installed or removed meanwhile). Only packs HomeTint installed itself and signed with this phone's key
     * are made again, since only those update without the system asking; the others say that their icons changed.
     */
    fun startAuto(ctx: Context) {
        appContext = ctx.applicationContext
        Store.observe { scheduleAuto() }
        scheduleAuto()
    }

    fun scheduleAuto() {
        main.removeCallbacks(autoTask)
        main.postDelayed(autoTask, AUTO_DELAY_MS)
    }

    private fun autoRun() {
        val ctx = appContext ?: return
        if (Task.running != null) {
            scheduleAuto()
            return
        }
        Thread({
            val next = runCatching {
                records(ctx).firstNotNullOfOrNull { r ->
                    if (!r.auto || Task.states[r.pkg].let { it != null && it !is State.Done && it !is State.Failed }) return@firstNotNullOfOrNull null
                    val inst = installed(ctx, r.pkg) ?: return@firstNotNullOfOrNull null
                    if (!inst.ours || !installedByUs(ctx, r.pkg) || stamp(ctx, r.style) == r.stamp) null
                    else r.copy(versionCode = maxOf(r.versionCode, inst.versionCode) + 1)
                }
            }.getOrNull() ?: return@Thread
            // (The next stale pack, if any, follows when this one is installed: see PackInstallReceiver.)
            main.post { Task.export(ctx, next) }
        }, "HomeTintPackAuto").start()
    }

    /** HomeTint is the pack's installer of record (so a new version installs without asking). */
    fun installedByUs(ctx: Context, pkg: String): Boolean =
        runCatching { ctx.packageManager.getInstallSourceInfo(pkg).installingPackageName == ctx.packageName }.getOrDefault(false)

    // ---- what is installed ----------------------------------------------------------------------------------------

    /** An installed pack: its version, and whether it is signed with this phone's pack key (so it can be updated). */
    data class Installed(val versionCode: Long, val ours: Boolean, val label: String)

    @WorkerThread
    fun installed(ctx: Context, pkg: String): Installed? = runCatching {
        val pm = ctx.packageManager
        val pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        val mine = Keys.certificate()?.encoded
        val signers = pi.signingInfo?.apkContentsSigners.orEmpty()
        Installed(pi.longVersionCode, mine != null && signers.any { it.toByteArray().contentEquals(mine) },
            pi.applicationInfo?.loadLabel(pm)?.toString().orEmpty())
    }.getOrNull()

    /** Packs from HomeTint installed here that it has no record of (made before its data was cleared, or elsewhere). */
    @WorkerThread
    fun unmanaged(ctx: Context): List<String> {
        val known = records(ctx).mapTo(HashSet()) { it.pkg }
        return ctx.packageManager.queryIntentActivities(Intent("org.adw.launcher.THEMES"), 0)
            .map { it.activityInfo.packageName }.distinct().filter { it.startsWith(PACKAGE_PREFIX) && it !in known }
    }

    /**
     * What a pack made now would be made from: the icon settings, the apps' entry points, the style and HomeTint's
     * version (its page template). A pack whose stamp differs no longer matches what HomeTint makes (an app's own new
     * icon isn't noticed).
     */
    @WorkerThread
    fun stamp(ctx: Context, style: Style): String {
        val c = Store.config
        val apps = Apps.load(ctx)
        val installed = apps.mapTo(HashSet()) { it.pkg }
        // (HomeTint's version too: a pack carries this version's page template, its text and languages, so an update
        // of HomeTint makes the packs that update by themselves again.)
        val text = listOf(
            c.rulesText(), Store.libraryMap(c, installed).toString(), c.chainText(), c.scale, c.genMode.id,
            Store.colorMap(c, installed).toString(), apps.map { it.activityTarget }.sorted(), style.id,
            moe.shiomi.hometint.BuildConfig.VERSION_CODE,
        ).toString()
        return MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    // ---- making a pack ------------------------------------------------------------------------------------------

    private val THEME_ACTIONS = listOf(
        "org.adw.launcher.THEMES", "org.adw.ActivityStarter.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme",
        "com.dlto.atom.launcher.THEME",
    )

    internal val MONET_CATEGORIES = listOf(
        "org.icontheme.CHANGES_WITH_MATERIAL_YOU_COLORS", "org.icontheme.CHANGES_WITH_DARK_MODE", "org.icontheme.FALLBACK_TO_THEMED_ICON",
    )

    /** What Lawnchair lists themed-icon sources by (Lawnicons' filter). */
    internal const val THEMED_ICON_ACTION = "app.lawnchair.icons.THEMED_ICON"

    /**
     * An app's icon's name in the pack (after "ht_"): [prefix] ("a_" a Monet icon, "c_" a colour icon), the package of
     * [target] ("pkg" or "pkg/Activity") and, for an activity, a short hash of its class. Each app has its own, so names
     * stay the same from one version to the next whatever other apps come and go or share a picture (numbered in order,
     * they moved when an app was added, and an icon picked app by app in a launcher, which keeps the name, became
     * another one), and launchers' own pickers, which show and search the names, say whose icon it is. (A number is
     * added only when two packages read the same, "com.a_b" and "com_a.b".)
     */
    internal fun drawableName(prefix: String, target: String, used: MutableSet<String>): String {
        val pkg = target.substringBefore('/')
        val act = target.substringAfter('/', "")
        val base = prefix + pkg.lowercase(java.util.Locale.ROOT).map { if (it.isLetterOrDigit() && it.code < 128) it else '_' }.joinToString("") +
            if (act.isEmpty()) "" else "_" + Integer.toHexString(act.hashCode())
        var name = base
        var n = 2
        while (!used.add(name)) name = base + "_" + n++
        return name
    }

    /**
     * Apps asking for one of the pack's icons: ADW's action, and Nova's picker (Lawnchair's "open in the icon pack"
     * sends it to the launcher entry); the page answers with the icon as a resource of the pack and as a picture.
     */
    private val PICKER_FILTERS = listOf(
        Manifests.IntentFilter(listOf("org.adw.launcher.icons.ACTION_PICK_ICON"), listOf(Intent.CATEGORY_DEFAULT)),
        Manifests.IntentFilter(listOf("com.novalauncher.THEME"), listOf(Intent.CATEGORY_DEFAULT, "com.novalauncher.category.CUSTOM_ICON_PICKER")),
    )

    /** The themed-icon map's resource name (res/xml), as launchers look it up. */
    internal const val GRAYSCALE_MAP = "grayscale_icon_map"

    /** Builds pack [r] as a signed APK in the cache; returns it and the record with what it holds. */
    @WorkerThread
    fun build(ctx: Context, r: Record, progress: (Int) -> Unit): Pair<File, Record> {
        val t0 = android.os.SystemClock.elapsedRealtime()
        // A folder of its own (another pack may be installing from its folder); folders left by a stopped build go.
        val root = File(ctx.cacheDir, "iconpack")
        val now = System.currentTimeMillis()
        root.listFiles()?.forEach { if (now - it.lastModified() > 3_600_000L) it.deleteRecursively() }
        val dir = File(root, "${r.pkg}-${r.versionCode}").apply {
            deleteRecursively()
            mkdirs()
        }
        val c = Store.config
        val rules = Store.previewRules(c)
        val apps = Apps.load(ctx, refresh = true)
        val installed = apps.mapTo(HashSet()) { it.pkg }
        val colors = Store.colorMap(c, installed)
        val stamp = stamp(ctx, r.style)
        // The template: its resources (the dialog's theme, strings, MDC's own) under the pack's package, ids unchanged
        // (its code refers to them), and the pack's own added after them.
        val template = template(ctx)
        val table = RawZip(template).use { z ->
            ResTable.load(z.bytes(z.entry(ApkWriter.RESOURCES) ?: error("template without a resource table")), r.pkg)
        }
        val nodpi = ResConfig(density = ResConfig.DENSITY_NONE)
        // Files of the pack, kept until the zip is started (its manifest, written first, needs their resource ids).
        val files = LinkedHashMap<String, ByteArray>()
        // (Names and paths of the pack's own resources start with "ht_", apart from the template's.)
        fun png(name: String, bytes: ByteArray): Int {
            val path = "res/drawable-nodpi/ht_$name.png"
            files[path] = bytes
            return table.file("drawable", "ht_$name", path, nodpi)
        }
        // Theme colours by day and at night, as the system's themed icons use them.
        val bg = table.colorRef("ht_bg", android.R.color.system_accent1_100)
        table.colorRef("ht_bg", android.R.color.system_neutral1_800, ResConfig(night = true))
        val fg = table.colorRef("ht_fg", android.R.color.system_neutral2_700)
        table.colorRef("ht_fg", android.R.color.system_accent1_100, ResConfig(night = true))
        // Each Monet icon's glyph (its mask image), by the icon's name.
        val maskIds = HashMap<String, Int>()
        /** A Monet icon: the glyph tinted on the theme colour, the glyph again as the monochrome layer. */
        fun themed(name: String, mask: ByteArray): Int {
            val m = png("m$name", mask)
            maskIds[name] = m
            val xml = Axml.document {
                element("adaptive-icon") {
                    element("background") { ref(AndroidAttrs.drawable, bg) }
                    element("foreground") {
                        element("bitmap") {
                            ref(AndroidAttrs.src, m)
                            ref(AndroidAttrs.tint, fg)
                        }
                    }
                    element("monochrome") { ref(AndroidAttrs.drawable, m) }
                }
            }
            val path = "res/drawable/ht_$name.xml"
            files[path] = xml
            return table.file("drawable", "ht_$name", path)
        }

        val masks = HashMap<String, String>()
        val colorDrawables = HashMap<String, String>()
        val usedNames = HashSet<String>()
        // Calendars with a Monet icon per day: component and the prefix of its 31 drawables.
        val calendars = ArrayList<Pair<ComponentName, String>>()
        val map = ArrayList<Triple<ComponentName, String, String>>()
        // The apps with a Monet icon, for the themed-icon map: component, glyph drawable, name.
        val themedIcons = ArrayList<Triple<ComponentName, Int, String>>()
        val glyphIds = HashMap<String, Int>()
        /**
         * Icon [name]'s glyph as launchers' themed-icon maps take one (Android 12's grayscale_icon_map, which Lawnchair
         * reads): the drawable is the glyph's own area, which they inset by 20 % within the icon, so the 108 dp mask is
         * drawn 2.5 times the drawable's size (an inset of -75 %), at the size it has in the icon's monochrome layer.
         */
        fun glyph(name: String): Int = glyphIds.getOrPut(name) {
            val xml = Axml.document {
                element("inset") {
                    ref(AndroidAttrs.drawable, maskIds.getValue(name))
                    attr(AndroidAttrs.inset, ResValue.fraction(-75f))
                }
            }
            val path = "res/drawable/ht_g$name.xml"
            files[path] = xml
            table.file("drawable", "ht_g$name", path)
        }
        // The first four different icons: the pack's own icon is made of them.
        val samples = ArrayList<ByteArray>()
        val sampled = HashSet<String>()
        fun colorFor(e: AppEntry): String? {
            val v = colors[e.activityTarget] ?: colors[e.pkg] ?: return null
            if (v == "-") return null
            val id = v.substringBefore(':')
            val f = File(Store.colorsDir, "$id.png").takeIf { it.isFile } ?: return null
            // (Each app its own drawable, even where apps share a picture: see drawableName.)
            return colorDrawables.getOrPut(Apps.targetOf(e)) {
                val name = drawableName("c_", Apps.targetOf(e), usedNames)
                val bytes = f.readBytes()
                png(name, bytes)
                if (r.style == Style.COLOR && samples.size < 4 && sampled.add(id)) samples += bytes
                "ht_$name"
            }
        }
        // Each app's glyph, resolved and rendered on every core (the slow part: a drawable drawn and a PNG written per
        // app), in order; the resource table is filled in from them on this thread.
        val rendered: List<java.util.concurrent.Future<ByteArray?>> = if (r.style != Style.MONET) emptyList() else {
            val pool = java.util.concurrent.Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceIn(2, 8))
            try {
                apps.map { e ->
                    pool.submit<ByteArray?> {
                        val glyph = runCatching { Resolver.resolve(ctx, e.component, e.info, rules, Store.localFiles).glyph }.getOrNull()
                        glyph?.let { runCatching { Glyphs.render(it) }.getOrNull() }
                    }
                }
            } finally {
                pool.shutdown()
            }
        }
        for ((n, e) in apps.withIndex()) {
            var glyphOf: String? = null
            val drawable = when (r.style) {
                Style.MONET -> {
                    val mask = runCatching { rendered[n].get() }.getOrNull()
                    mask?.let { b ->
                        val target = Apps.targetOf(e)
                        val name = masks[target] ?: drawableName("a_", target, usedNames).also { name ->
                            themed(name, b)
                            if (samples.size < 4 && sampled.add(sha(b))) samples += b
                            masks[target] = name
                        }
                        glyphOf = name
                        "ht_$name"
                    } ?: colorFor(e)
                }
                Style.COLOR -> colorFor(e)
            }
            if (drawable != null) map += Triple(e.component, drawable, e.label)
            glyphOf?.let { themedIcons += Triple(e.component, glyph(it), e.label) }
            // A calendar with an icon per day whose Monet icon is its own: one per day too (launchers take
            // <calendar prefix> and add the day), so the pack shows the date as the app's own icon does.
            if (glyphOf != null && Resolver.dayIconsArray(ctx.packageManager, e.info) != 0) {
                val res = runCatching { Resolver.resolve(ctx, e.component, e.info, rules, Store.localFiles) }.getOrNull()
                if (res?.source == Resolver.Source.NATIVE) {
                    val prefix = "cal_" + glyphOf + "_"
                    var all = true
                    for (day in 1..31) {
                        val mono = Resolver.dayMono(ctx.packageManager, e.info, day) ?: run { all = false; null } ?: break
                        val g = if (res.scale == 1f) mono else android.graphics.drawable.InsetDrawable(mono, (1f - res.scale) / 2f)
                        val bytes = runCatching { Glyphs.render(g) }.getOrNull() ?: run { all = false; null } ?: break
                        themed(prefix + day, bytes)
                    }
                    if (all) calendars += e.component to "ht_$prefix"
                }
            }
            if (n % 10 == 0) progress(map.size)
        }
        if (map.isEmpty()) throw Libraries.NoIconsException()

        // The pack's own icon: four of its icons on the theme colour (glyphs tinted like the others, colour icons as they
        // are); HomeTint's glyph while it holds fewer than four.
        val icon = if (samples.size >= 4) {
            if (r.style == Style.MONET) themed("icon", grid(samples, glyphs = true))
            else {
                val art = grid(samples, glyphs = false)
                val fgId = png("icon_fg", art)
                val monoId = png("icon_mono", tintedWhite(art))
                val xml = Axml.document {
                    element("adaptive-icon") {
                        element("background") { ref(AndroidAttrs.drawable, bg) }
                        element("foreground") { ref(AndroidAttrs.drawable, fgId) }
                        element("monochrome") { ref(AndroidAttrs.drawable, monoId) }
                    }
                }
                val path = "res/drawable/ht_icon.xml"
                files[path] = xml
                table.file("drawable", "ht_icon", path)
            }
        } else {
            val own = (ctx.packageManager.getApplicationIcon(ctx.packageName) as? AdaptiveIconDrawable)?.let {
                (if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) it.monochrome else null) ?: it.foreground
            }
            own?.let { themed("icon", Glyphs.render(it)) } ?: themed("icon", Glyphs.render(ctx.getDrawable(R.drawable.ic_grid_view)!!))
        }

        // The name as the user gave it, the number of icons, and what the pack's page shows (the template says the
        // rest in its languages).
        val label = table.string("ht_app_name", r.name)
        table.integer("hometint_icon_count", map.size)
        table.bool("hometint_show_preview", r.preview)
        table.bool("hometint_show_about", r.about)
        table.bool("hometint_show_guide", r.guide)
        table.bool("hometint_monet", r.style == Style.MONET)
        if (r.author.isNotEmpty()) table.string("hometint_author", r.author)
        if (r.description.isNotEmpty()) table.string("hometint_description", r.description)
        r.homepage?.let { table.string("hometint_homepage", it) }
        table.string("hometint_made_with", "HomeTint " + moe.shiomi.hometint.BuildConfig.VERSION_NAME)
        table.string("hometint_made_at", java.time.LocalDate.now().toString())
        // The same details where icon-pack dashboards (CandyBar) keep them, for tools that read those.
        table.string("theme_title", r.name)
        if (r.author.isNotEmpty()) table.string("theme_author", r.author)
        if (r.description.isNotEmpty()) table.string("theme_description", r.description)
        r.homepage?.let { table.string("authorLink", it) }
        // Name and description in the other languages given: the same resources for that locale. (A description only
        // in another language still needs a default value, or the resource wouldn't resolve elsewhere: an empty one.)
        for ((tag, t) in r.translations) {
            if (tag !in LANGUAGES) continue
            val config = configOf(tag)
            if (t.name.isNotEmpty()) {
                table.string("ht_app_name", t.name, config)
                table.string("theme_title", t.name, config)
            }
            if (t.description.isNotEmpty()) {
                if (r.description.isEmpty()) {
                    table.string("hometint_description", "")
                    table.string("theme_description", "")
                }
                table.string("hometint_description", t.description, config)
                table.string("theme_description", t.description, config)
            }
        }

        // The icon map, compiled (res/xml) and as text (assets), the two places launchers read it from.
        // (With the app's name, as Lawnicons writes it: the pack's page and launchers show it.)
        val appfilter = Axml.document {
            element("resources") {
                for ((cn, d, name) in map) element("item") {
                    attr("component", "ComponentInfo{${cn.packageName}/${cn.className}}")
                    attr("drawable", d)
                    attr("name", name)
                }
                for ((cn, prefix) in calendars) element("calendar") {
                    attr("component", "ComponentInfo{${cn.packageName}/${cn.className}}")
                    attr("prefix", prefix)
                }
            }
        }
        // Every icon once, for launchers' "choose an icon" pickers (res/xml/drawable.xml, as icon-pack dashboards write it).
        val drawables = Axml.document {
            element("resources") {
                for (d in map.map { it.second }.distinct()) element("item") { attr("drawable", d) }
            }
        }
        files["res/xml/ht_drawable.xml"] = drawables
        table.file("xml", "drawable", "res/xml/ht_drawable.xml")
        val appfilterPath = "res/xml/ht_appfilter.xml"
        files[appfilterPath] = appfilter
        table.file("xml", "appfilter", appfilterPath)
        // Monet packs are a themed-icon source too: package (and, where an app has more than one entry, component) ->
        // glyph, as Lawnicons writes it; launchers look a component up first, then its package.
        if (themedIcons.isNotEmpty()) {
            val grayscale = Axml.document {
                element("icons") {
                    for ((pkg, entries) in themedIcons.groupBy { it.first.packageName }) {
                        element("icon") {
                            attr("drawable", ResValue.reference(entries[0].second))
                            attr("package", pkg)
                            attr("name", entries[0].third)
                        }
                        if (entries.size > 1) for ((cn, id, name) in entries) element("icon") {
                            attr("drawable", ResValue.reference(id))
                            attr("package", pkg)
                            attr("component", cn.className)
                            attr("name", name)
                        }
                    }
                }
            }
            val path = "res/xml/ht_grayscale_icon_map.xml"
            files[path] = grayscale
            table.file("xml", GRAYSCALE_MAP, path)
        }
        val text = buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
            // (Class names may hold any character: escaped.)
            for ((cn, d, name) in map) append("    <item component=\"ComponentInfo{").append(xml(cn.packageName)).append('/').append(xml(cn.className))
                .append("}\" drawable=\"").append(d).append("\" name=\"").append(xml(name)).append("\" />\n")
            for ((cn, prefix) in calendars) append("    <calendar component=\"ComponentInfo{").append(xml(cn.packageName)).append('/')
                .append(xml(cn.className)).append("}\" prefix=\"").append(prefix).append("\" />\n")
            append("</resources>\n")
        }

        val versionCode = r.versionCode
        val launcher = Manifests.IntentFilter(listOf(Intent.ACTION_MAIN), listOf(Intent.CATEGORY_LAUNCHER))
        // Monet icons change with the wallpaper colours and dark mode, and apps the pack has no icon for are best shown
        // with the launcher's own themed icon: said on the ADW filter, as Lawnicons does (the "M3 icon pack" categories),
        // so launchers that read it act on it.
        val changes = if (r.style == Style.MONET) MONET_CATEGORIES else emptyList()
        val filters = THEME_ACTIONS.map { Manifests.IntentFilter(listOf(it), listOf(Intent.CATEGORY_DEFAULT) + if (it == THEME_ACTIONS[0]) changes else emptyList()) } + listOf(
            Manifests.IntentFilter(listOf(Intent.ACTION_MAIN), listOf("com.anddoes.launcher.THEME")),
            Manifests.IntentFilter(listOf(Intent.ACTION_MAIN), listOf("com.teslacoilsw.launcher.THEME")),
        ) + if (themedIcons.isEmpty()) emptyList() else listOf(
            // Listed as a themed-icon source (Lawnchair's "Themed icon pack"), which reads the map above.
            Manifests.IntentFilter(listOf(THEMED_ICON_ACTION), listOf(Intent.CATEGORY_DEFAULT)),
        )
        val manifest = Manifests.iconPack(
            packageName = r.pkg,
            versionCode = versionCode,
            versionName = versionCode.toString(),
            minSdk = MIN_SDK,
            targetSdk = ctx.applicationInfo.targetSdkVersion,
            label = label,
            icon = icon,
            roundIcon = icon,
            hasCode = true,
            allowBackup = false,
            // (MDC's Expressive buttons take their padding as paddingStart/End: ignored without RTL support.)
            supportsRtl = true,
            queries = listOf(ctx.packageName),
            // The page names the apps in the phone's language, lists the apps the pack has no icon for, and the
            // launchers it can be chosen in: it sees launchable apps and launchers (no other package visibility).
            queryIntents = if (!r.page) emptyList() else listOf(
                Manifests.IntentFilter(listOf(Intent.ACTION_MAIN), listOf(Intent.CATEGORY_LAUNCHER)),
                Manifests.IntentFilter(listOf(Intent.ACTION_MAIN), listOf(Intent.CATEGORY_HOME)),
                // (ColorOS applies icon packs in its theme editor, which the page opens for its launcher.)
                Manifests.IntentFilter(listOf(moe.shiomi.hometint.core.Keys.COLOROS_THEME_EDIT)),
            ),
            activities = listOf(
                // Its page, or the dialog when it was made without one. Either way the page answers apps asking for one of
                // its icons (its icons only, then: the dialog hands such a request to it).
                if (r.page) Manifests.Activity(ACTIVITY, exported = true, theme = table.id("style", PAGE_THEME), filters = filters + PICKER_FILTERS)
                else Manifests.Activity(DIALOG_ACTIVITY, exported = true, theme = table.id("style", THEME), excludeFromRecents = true, filters = filters),
            ) + (if (r.page) emptyList() else listOf(
                Manifests.Activity(ACTIVITY, exported = true, theme = table.id("style", PAGE_THEME), filters = PICKER_FILTERS),
            )) + listOf(
                // The launcher entry the pack's own switch turns on and off.
                Manifests.Activity("${r.pkg}.Launcher", exported = true, enabled = !r.hidden, targetActivity = if (r.page) ACTIVITY else DIALOG_ACTIVITY, filters = listOf(launcher)),
            ),
        )
        val unsigned = File(dir, "unsigned.apk")
        val signed = File(dir, "pack.apk")
        ApkWriter(unsigned, manifest).use { w ->
            // The template's code and resource files as they are stored there (its manifest, table and signature are
            // the pack's own): deflated ones copied as they are, the dex left uncompressed as the template has it.
            RawZip(template).use { z ->
                for (e in z.entries) {
                    if (e.isDirectory || !(e.name.startsWith("res/") || DEX.matches(e.name))) continue
                    w.copy(z, e)
                }
            }
            for ((path, bytes) in files) w.add(path, bytes)
            w.add("assets/appfilter.xml", text.toByteArray())
            w.add("resources.arsc", table.build())
            w.finish()
        }
        val (key, cert) = Keys.get()
        ApkWriter.sign(unsigned, signed, key, cert)
        unsigned.delete()
        Log.i(TAG, "icon pack: ${map.size} icons from ${apps.size} apps built in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
        return signed to r.copy(icons = map.size, stamp = stamp, at = System.currentTimeMillis())
    }

    private val DEX = Regex("classes\\d*\\.dex")

    /**
     * The template APK out of HomeTint's assets, once per HomeTint version (it is stored compressed in the APK, so it
     * can't be read in place); earlier versions' copies go.
     */
    @Synchronized
    private fun template(ctx: Context): File {
        val dir = File(ctx.cacheDir, "iconpack-template").apply { mkdirs() }
        val file = File(dir, "${moe.shiomi.hometint.BuildConfig.VERSION_CODE}.apk")
        if (file.isFile && file.length() > 0) return file
        dir.listFiles()?.forEach { it.delete() }
        val tmp = File(dir, "${file.name}.tmp")
        ctx.assets.open(TEMPLATE).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        check(tmp.renameTo(file)) { "template not saved" }
        return file
    }

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    /**
     * Four icons in a 2 x 2 grid on the 108 dp canvas, inside the circle every launcher shape keeps (a square of 42 % of
     * the canvas, each icon filling most of its cell): [glyphs] are cut to their shapes first.
     */
    private fun grid(images: List<ByteArray>, glyphs: Boolean): ByteArray {
        val size = moe.shiomi.hometint.core.MonoGenerator.CANVAS
        val out = androidx.core.graphics.createBitmap(size, size)
        val canvas = android.graphics.Canvas(out)
        val side = size * 0.42f
        val cell = side / 2
        val origin = (size - side) / 2
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        images.take(4).forEachIndexed { i, bytes ->
            val b = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@forEachIndexed
            val box = if (glyphs) shapeOf(b) else android.graphics.Rect(0, 0, b.width, b.height)
            if (box.isEmpty) return@forEachIndexed
            val k = cell * (if (glyphs) 0.8f else 0.9f) / maxOf(box.width(), box.height())
            val w = box.width() * k
            val h = box.height() * k
            val cx = origin + (i % 2) * cell + cell / 2
            val cy = origin + (i / 2) * cell + cell / 2
            canvas.drawBitmap(b, box, android.graphics.RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), paint)
        }
        return Store.png(out)
    }

    /** The part of [b] that isn't see-through. */
    private fun shapeOf(b: android.graphics.Bitmap): android.graphics.Rect {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        var l = b.width; var t = b.height; var r = -1; var btm = -1
        for (y in 0 until b.height) for (x in 0 until b.width) {
            if ((px[y * b.width + x] ushr 24) > 16) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > btm) btm = y
            }
        }
        return if (r < l) android.graphics.Rect() else android.graphics.Rect(l, t, r + 1, btm + 1)
    }

    /** [png] as a white shape with its alpha (a monochrome layer). */
    private fun tintedWhite(png: ByteArray): ByteArray {
        val b = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size)
        val out = androidx.core.graphics.createBitmap(b.width, b.height)
        val p = android.graphics.Paint().apply { colorFilter = android.graphics.PorterDuffColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN) }
        android.graphics.Canvas(out).drawBitmap(b, 0f, 0f, p)
        return Store.png(out)
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }

    // ---- signing key --------------------------------------------------------------------------------------------

    /**
     * The key every pack from this phone is signed with: an EC key made in the Android Keystore on first use (it never
     * leaves it), with its self-signed certificate. Packs signed with it update one another; it goes with HomeTint's
     * data, after which installed packs must be removed before new ones install.
     */
    object Keys {
        private const val ALIAS = "hometint_icon_pack"

        @Synchronized
        fun get(): Pair<PrivateKey, X509Certificate> {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!ks.containsAlias(ALIAS)) {
                val end = Calendar.getInstance().apply { add(Calendar.YEAR, 50) }.time
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                    initialize(
                        KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                            .setDigests(KeyProperties.DIGEST_SHA256)
                            .setCertificateSubject(X500Principal("CN=HomeTint icon pack"))
                            .setCertificateSerialNumber(BigInteger.ONE)
                            .setCertificateNotAfter(end)
                            .build(),
                    )
                }.generateKeyPair()
            }
            return (ks.getKey(ALIAS, null) as PrivateKey) to (ks.getCertificate(ALIAS) as X509Certificate)
        }

        /** The certificate, if the key exists (made by [get]). */
        fun certificate(): X509Certificate? = runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getCertificate(ALIAS) as? X509Certificate
        }.getOrNull()
    }

    // ---- installing -----------------------------------------------------------------------------------------------

    object Installer {
        const val EXTRA_PACKAGE = "moe.shiomi.hometint.extra.PACK"

        /**
         * Hands [apk] to the system installer. The first install asks the user (and, once, to allow HomeTint to install
         * apps); a later version of a pack HomeTint installed goes through without asking (Android 12+).
         */
        @WorkerThread
        fun install(ctx: Context, apk: File, pkg: String) {
            val installer = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(pkg)
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            try {
                installer.openSession(id).use { s ->
                    s.openWrite("base.apk", 0, apk.length()).use { out ->
                        apk.inputStream().use { it.copyTo(out) }
                        s.fsync(out)
                    }
                    // (Mutable: the installer adds the result; the target is our own receiver.)
                    val intent = Intent(ctx, PackInstallReceiver::class.java).putExtra(EXTRA_PACKAGE, pkg)
                    val pi = PendingIntent.getBroadcast(ctx, id, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    s.commit(pi.intentSender)
                }
            } catch (t: Throwable) {
                runCatching { installer.abandonSession(id) }
                throw t
            } finally {
                // (The session holds its own copy.)
                apk.parentFile?.deleteRecursively()
            }
        }

        /** Asks the system to remove pack [pkg] (the user confirms). */
        fun uninstall(ctx: Context, pkg: String) {
            if (!pkg.startsWith(PACKAGE_PREFIX)) return
            runCatching { ctx.startActivity(Intent(Intent.ACTION_DELETE, "package:$pkg".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        /** Opens pack [pkg]'s own screen (its page, or its dialog when it has none). */
        fun open(ctx: Context, pkg: String) {
            if (!pkg.startsWith(PACKAGE_PREFIX)) return
            for (activity in listOf(ACTIVITY, DIALOG_ACTIVITY)) {
                if (runCatching { ctx.startActivity(Intent(Intent.ACTION_MAIN).setClassName(pkg, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
            }
        }
    }
}

/** The system installer's answers about a pack being installed (see [IconPackExport.Installer]). */
class PackInstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pkg = intent.getStringExtra(IconPackExport.Installer.EXTRA_PACKAGE) ?: return
        if (!pkg.startsWith(IconPackExport.PACKAGE_PREFIX)) return
        val app = ctx.applicationContext
        val states = IconPackExport.Task.states
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // The system's confirmation (and, the first time, its "install unknown apps" setting): started by the icon
            // pack page when it is in front (an app in the background may not start it).
            val confirm = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
            states[pkg] = IconPackExport.State.Confirm(confirm)
            return
        }
        val done = goAsync()
        Thread({
            try {
                when (status) {
                    PackageInstaller.STATUS_SUCCESS -> IconPackExport.commitPending(app, pkg)
                    else -> IconPackExport.dropPending(app, pkg)
                }
            } finally {
                done.finish()
            }
        }, "HomeTintPackResult").start()
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                states[pkg] = IconPackExport.State.Done
                // Another pack may be waiting for its automatic update.
                IconPackExport.scheduleAuto()
            }
            // Cancelled by the user: nothing to report.
            PackageInstaller.STATUS_FAILURE_ABORTED -> states.remove(pkg)
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                states[pkg] = IconPackExport.State.Failed(message, status == PackageInstaller.STATUS_FAILURE_CONFLICT ||
                    message.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE"))
            }
        }
    }
}
