// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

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
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.apk.AndroidAttrs
import io.github.shiomimio.hometint.apk.ApkWriter
import io.github.shiomimio.hometint.apk.Axml
import io.github.shiomimio.hometint.apk.Manifests
import io.github.shiomimio.hometint.apk.ResConfig
import io.github.shiomimio.hometint.apk.ResTable
import io.github.shiomimio.hometint.core.Resolver
import io.github.shiomimio.hometint.format.Safe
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
import java.util.zip.ZipFile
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
    const val PACKAGE_PREFIX = "io.github.shiomimio.hometint.iconpack."
    private const val TAG = "HomeTint"
    /** The template's APK (iconpack/): its code and resources go into every pack. */
    private const val TEMPLATE = "iconpack/template.apk"
    private const val THEME = "Theme.HomeTintPack"
    const val ACTIVITY = "io.github.shiomimio.hometint.iconpack.PackActivity"
    private const val MIN_SDK = 31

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
    )

    // ---- records -----------------------------------------------------------------------------------------------

    private fun file(ctx: Context) = File(ctx.filesDir, "icon_packs.json")

    @Synchronized
    fun records(ctx: Context): List<Record> = runCatching {
        val a = JSONObject(file(ctx).readText()).optJSONArray("packs") ?: return emptyList()
        (0 until minOf(a.length(), 50)).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val pkg = o.optString("pkg").takeIf { it.startsWith(PACKAGE_PREFIX) && Safe.isPackage(it) } ?: return@mapNotNull null
            Record(pkg, Safe.text(o.optString("name"), LibraryRef.NAME_MAX).ifEmpty { pkg }, o.optLong("vc").coerceAtLeast(1),
                Style.of(o.optString("style")), o.optBoolean("hidden", true), o.optInt("icons").coerceAtLeast(0),
                o.optString("stamp"), o.optLong("at"))
        }
    }.getOrElse { emptyList() }

    @Synchronized
    private fun save(ctx: Context, list: List<Record>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("pkg", it.pkg).put("name", it.name).put("vc", it.versionCode).put("style", it.style.id)
                .put("hidden", it.hidden).put("icons", it.icons).put("stamp", it.stamp).put("at", it.at))
        }
        val f = file(ctx)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(JSONObject().put("packs", a).toString())
        tmp.renameTo(f)
    }

    private fun put(ctx: Context, r: Record) = save(ctx, records(ctx).filter { it.pkg != r.pkg } + r)

    fun forget(ctx: Context, pkg: String) = save(ctx, records(ctx).filter { it.pkg != pkg })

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
                val result = runCatching { build(app, r) { n -> main.post { progress = n } } }
                main.post {
                    running = null
                    result.onSuccess { (apk, made) ->
                        put(app, made)
                        states[r.pkg] = State.Installing
                        Thread({ runCatching { Installer.install(app, apk, r.pkg) }.onFailure { e -> main.post { states[r.pkg] = State.Failed(e.toString(), false) } } }, "HomeTintPackInstall").start()
                    }.onFailure { e ->
                        Log.w(TAG, "icon pack: build failed", e)
                        states[r.pkg] = State.Failed(e.message ?: e.toString(), false)
                    }
                }
            }, "HomeTintPack").start()
        }
    }

    sealed interface State {
        data object Building : State
        data object Installing : State
        data object Done : State
        /** [conflict]: a package of that name signed with another key is installed (it must be removed first). */
        data class Failed(val message: String, val conflict: Boolean) : State
    }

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
     * What a pack made now would be made from: the icon settings, the apps' entry points, the style. A pack whose stamp
     * differs no longer shows what HomeTint shows (an app's own new icon isn't noticed).
     */
    @WorkerThread
    fun stamp(ctx: Context, style: Style): String {
        val c = Store.config
        val apps = Apps.load(ctx)
        val installed = apps.mapTo(HashSet()) { it.pkg }
        val text = listOf(
            c.rulesText(), Store.libraryMap(c, installed).toString(), c.chainText(), c.scale, c.genMode.id,
            Store.colorMap(c, installed).toString(), apps.map { it.activityTarget }.sorted(), style.id,
        ).toString()
        return MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    // ---- making a pack ------------------------------------------------------------------------------------------

    private val THEME_ACTIONS = listOf(
        "org.adw.launcher.THEMES", "org.adw.ActivityStarter.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme",
        "com.dlto.atom.launcher.THEME",
    )

    /** Builds pack [r] as a signed APK in the cache; returns it and the record with what it holds. */
    @WorkerThread
    fun build(ctx: Context, r: Record, progress: (Int) -> Unit): Pair<File, Record> {
        val dir = File(ctx.cacheDir, "iconpack").apply {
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
        val template = File(dir, "template.apk")
        ctx.assets.open(TEMPLATE).use { input -> template.outputStream().use { input.copyTo(it) } }
        val table = ZipFile(template).use { z -> ResTable.load(z.getInputStream(z.getEntry("resources.arsc")).use { it.readBytes() }, r.pkg) }
        val nodpi = ResConfig(density = ResConfig.DENSITY_NONE)
        // Files of the pack, written to the cache first (the manifest must be ready before the zip is started).
        val files = LinkedHashMap<String, File>()
        // (Names and paths of the pack's own resources start with "ht_", apart from the template's.)
        fun png(name: String, bytes: ByteArray): Int {
            val path = "res/drawable-nodpi/ht_$name.png"
            files[path] = File(dir, "$name.png").apply { writeBytes(bytes) }
            return table.file("drawable", "ht_$name", path, nodpi)
        }
        // Theme colours by day and at night, as the system's themed icons use them.
        val bg = table.colorRef("ht_bg", android.R.color.system_accent1_100)
        table.colorRef("ht_bg", android.R.color.system_neutral1_800, ResConfig(night = true))
        val fg = table.colorRef("ht_fg", android.R.color.system_neutral2_700)
        table.colorRef("ht_fg", android.R.color.system_accent1_100, ResConfig(night = true))
        /** A Monet icon: the glyph tinted on the theme colour, the glyph again as the monochrome layer. */
        fun themed(name: String, mask: ByteArray): Int {
            val m = png("m$name", mask)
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
            files[path] = File(dir, "$name.xml").apply { writeBytes(xml) }
            return table.file("drawable", "ht_$name", path)
        }

        val masks = HashMap<String, String>()
        val colorDrawables = HashMap<String, String>()
        val map = ArrayList<Pair<ComponentName, String>>()
        fun colorFor(e: AppEntry): String? {
            val v = colors[e.activityTarget] ?: colors[e.pkg] ?: return null
            if (v == "-") return null
            val id = v.substringBefore(':')
            val f = File(Store.colorsDir, "$id.png").takeIf { it.isFile } ?: return null
            return colorDrawables.getOrPut(id) {
                val name = "c${colorDrawables.size + 1}"
                png(name, f.readBytes())
                "ht_$name"
            }
        }
        for ((n, e) in apps.withIndex()) {
            val drawable = when (r.style) {
                Style.MONET -> {
                    val glyph = runCatching { Resolver.resolve(ctx, e.component, e.info, rules, Store.localFiles).glyph }.getOrNull()
                    val mask = glyph?.let { runCatching { Glyphs.render(it) }.getOrNull() }
                    mask?.let { b ->
                        val key = sha(b)
                        masks[key] ?: "t${masks.size + 1}".let { name ->
                            themed(name, b)
                            "ht_$name".also { masks[key] = it }
                        }
                    } ?: colorFor(e)
                }
                Style.COLOR -> colorFor(e)
            }
            if (drawable != null) map += e.component to drawable
            if (n % 10 == 0) progress(map.size)
        }
        if (map.isEmpty()) throw Libraries.NoIconsException()

        // The pack's own icon: HomeTint's glyph, themed like the others.
        val own = (ctx.packageManager.getApplicationIcon(ctx.packageName) as? AdaptiveIconDrawable)?.let {
            (if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) it.monochrome else null) ?: it.foreground
        }
        val icon = own?.let { themed("icon", Glyphs.render(it)) } ?: themed("icon", Glyphs.render(ctx.getDrawable(R.drawable.ic_grid_view)!!))

        // The name as the user gave it, and the number of icons (the template's dialog says it in its languages).
        val label = table.string("ht_app_name", r.name)
        table.integer("hometint_icon_count", map.size)

        // The icon map, compiled (res/xml) and as text (assets), the two places launchers read it from.
        val appfilter = Axml.document {
            element("resources") {
                for ((cn, d) in map) element("item") {
                    attr("component", "ComponentInfo{${cn.packageName}/${cn.className}}")
                    attr("drawable", d)
                }
            }
        }
        val appfilterPath = "res/xml/ht_appfilter.xml"
        files[appfilterPath] = File(dir, "appfilter.xml").apply { writeBytes(appfilter) }
        table.file("xml", "appfilter", appfilterPath)
        val text = buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
            for ((cn, d) in map) append("    <item component=\"ComponentInfo{").append(cn.packageName).append('/').append(cn.className)
                .append("}\" drawable=\"").append(d).append("\" />\n")
            append("</resources>\n")
        }

        val versionCode = r.versionCode
        val launcher = Manifests.IntentFilter(listOf(Intent.ACTION_MAIN), listOf(Intent.CATEGORY_LAUNCHER))
        // Monet icons change with the wallpaper colours and dark mode: said on the ADW filter, as Lawnicons does, so
        // launchers that read it load the icons again then.
        val changes = if (r.style == Style.MONET) listOf("org.icontheme.CHANGES_WITH_MATERIAL_YOU_COLORS", "org.icontheme.CHANGES_WITH_DARK_MODE") else emptyList()
        val filters = THEME_ACTIONS.map { Manifests.IntentFilter(listOf(it), listOf(Intent.CATEGORY_DEFAULT) + if (it == THEME_ACTIONS[0]) changes else emptyList()) } + listOf(
            Manifests.IntentFilter(listOf(Intent.ACTION_MAIN), listOf("com.anddoes.launcher.THEME")),
            Manifests.IntentFilter(listOf(Intent.ACTION_MAIN), listOf("com.teslacoilsw.launcher.THEME")),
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
            queries = listOf(ctx.packageName),
            activities = listOf(
                Manifests.Activity(ACTIVITY, exported = true, theme = table.id("style", THEME), excludeFromRecents = true, filters = filters),
                // The launcher entry the pack's own switch turns on and off.
                Manifests.Activity("${r.pkg}.Launcher", exported = true, enabled = !r.hidden, targetActivity = ACTIVITY, filters = listOf(launcher)),
            ),
        )
        val unsigned = File(dir, "unsigned.apk")
        val signed = File(dir, "pack.apk")
        ApkWriter(unsigned, manifest).use { w ->
            // The template's code and resource files as they are (its manifest, table and signature are the pack's own).
            ZipFile(template).use { z ->
                for (e in z.entries()) {
                    val name = e.name
                    if (e.isDirectory || !(name.startsWith("res/") || DEX.matches(name))) continue
                    z.getInputStream(e).use { w.add(name, it) }
                }
            }
            for ((path, f) in files) w.add(path, f)
            w.add("assets/appfilter.xml", text.toByteArray())
            w.add("resources.arsc", table.build())
            w.finish()
        }
        val (key, cert) = Keys.get()
        ApkWriter.sign(unsigned, signed, key, cert)
        unsigned.delete()
        template.delete()
        files.values.forEach { it.delete() }
        return signed to r.copy(icons = map.size, stamp = stamp, at = System.currentTimeMillis())
    }

    private val DEX = Regex("classes\\d*\\.dex")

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
        const val EXTRA_PACKAGE = "io.github.shiomimio.hometint.extra.PACK"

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
        }

        /** Asks the system to remove pack [pkg] (the user confirms). */
        fun uninstall(ctx: Context, pkg: String) {
            if (!pkg.startsWith(PACKAGE_PREFIX)) return
            runCatching { ctx.startActivity(Intent(Intent.ACTION_DELETE, "package:$pkg".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        /** Opens pack [pkg]'s own screen. */
        fun open(ctx: Context, pkg: String) {
            if (!pkg.startsWith(PACKAGE_PREFIX)) return
            runCatching { ctx.startActivity(Intent(Intent.ACTION_MAIN).setClassName(pkg, ACTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

/** The system installer's answers about a pack being installed (see [IconPackExport.Installer]). */
class PackInstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pkg = intent.getStringExtra(IconPackExport.Installer.EXTRA_PACKAGE) ?: return
        if (!pkg.startsWith(IconPackExport.PACKAGE_PREFIX)) return
        val states = IconPackExport.Task.states
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // The system's confirmation (and, the first time, its "install unknown apps" setting).
                val confirm = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                runCatching { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                states[pkg] = IconPackExport.State.Done
                File(ctx.cacheDir, "iconpack").deleteRecursively()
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
