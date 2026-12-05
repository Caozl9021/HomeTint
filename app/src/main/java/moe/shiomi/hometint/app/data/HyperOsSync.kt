// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Process
import android.util.Log
import androidx.annotation.WorkerThread
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import moe.shiomi.hometint.app.Edition
import moe.shiomi.hometint.app.Launchers
import moe.shiomi.hometint.app.Root
import moe.shiomi.hometint.core.IconRender
import moe.shiomi.hometint.core.Keys
import moe.shiomi.hometint.core.Resolver
import moe.shiomi.hometint.core.Rules

/**
 * Syncs HomeTint's resolved monochrome glyphs and colour icons to Xiaomi HyperOS launcher's
 * device-protected directory (`/data/user_de/0/com.miui.home/files/hometint/`) via Root so the
 * companion Zygisk native hook inside `com.miui.home` can serve them directly from C++/Rust
 * without Java/DEX hooks.
 */
object HyperOsSync {
    private const val TAG = "HomeTint"
    private const val TARGET_DIR = "/data/user_de/0/com.miui.home/files/hometint"
    private const val ICON_SIZE = 256

    data class Status(
        val active: Boolean,
        val pid: Int,
        val runningPid: Int,
        val version: String?,
        val error: String?,
        val launcherVersion: String?,
        val rootDenied: Boolean,
    )

    private val exec = Executors.newSingleThreadExecutor {
        Thread(it, "HomeTintHyperOsSync").apply { priority = Thread.MIN_PRIORITY }
    }
    private val pending = AtomicReference<Config?>()

    @Volatile
    private var lastDigest: String? = null

    fun request(ctx: Context, c: Config) {
        if (!Edition.MODULE || !Launchers.isMiui(ctx)) return
        pending.set(c)
        val app = ctx.applicationContext
        exec.execute {
            val latest = pending.getAndSet(null) ?: return@execute
            syncLocked(app, latest, force = false)
        }
    }

    @WorkerThread
    fun syncNow(ctx: Context, c: Config = Store.config, force: Boolean = true): Boolean {
        if (!Edition.MODULE || !Launchers.isMiui(ctx)) return false
        return syncLocked(ctx.applicationContext, c, force)
    }

    @WorkerThread
    fun status(ctx: Context): Status {
        val launcherVersion = runCatching {
            ctx.packageManager.getPackageInfo(Keys.MIUI_LAUNCHER, 0).versionName
        }.getOrNull()
        if (!Edition.MODULE) {
            return Status(false, 0, 0, null, null, launcherVersion, rootDenied = true)
        }
        val r = Root.run(
            "if [ -d '/data/user_de/0/${Keys.MIUI_LAUNCHER}/files' ]; then\n" +
                "  BASE='/data/user_de/0/${Keys.MIUI_LAUNCHER}/files'\n" +
                "else\n" +
                "  BASE='/data_mirror/data_de/null/0/${Keys.MIUI_LAUNCHER}/files'\n" +
                "fi\n" +
                "echo \"rpid=\$(pidof ${Keys.MIUI_LAUNCHER} | awk '{print \$1}')\"\n" +
                "if [ -f \"\$BASE/hometint/status.txt\" ]; then cat \"\$BASE/hometint/status.txt\"; fi",
            10_000,
            mountMaster = true,
        )
        val out = r.output ?: return Status(false, 0, 0, null, r.problem, launcherVersion, rootDenied = r.denied)
        var runningPid = 0
        var hookPid = 0
        var version: String? = null
        var hooks: String? = null
        var err: String? = null
        for (line in out.lineSequence()) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val k = line.substring(0, eq).trim()
            val v = line.substring(eq + 1).trim()
            when (k) {
                "rpid" -> runningPid = v.toIntOrNull() ?: 0
                "pid" -> hookPid = v.toIntOrNull() ?: 0
                "version" -> version = v.ifEmpty { null }
                "hooks" -> hooks = v
                "error" -> err = v.ifEmpty { null }
            }
        }
        val active = hooks == "ok" && runningPid > 0 && hookPid == runningPid
        return Status(
            active = active,
            pid = hookPid,
            runningPid = runningPid,
            version = version,
            error = err,
            launcherVersion = launcherVersion,
            rootDenied = false,
        )
    }

    private val syncLock = Any()

    private fun syncLocked(ctx: Context, c: Config, force: Boolean): Boolean = synchronized(syncLock) {
        try {
            val installedNow = ctx.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
            ).mapTo(HashSet()) { it.activityInfo.packageName }

            val libMap = Store.libraryMap(c, installedNow)
            val colorMap = Store.colorMap(c, installedNow)
            val libText = libMap.entries.joinToString("\n") { "${it.key}=${it.value}" }
            val rules = Rules.parse(
                c.rulesText(),
                libText,
                c.chainText(),
                c.scale,
                c.genMode.id,
                false,
                Store.revision,
            )
            val (monetBg, monetFg) = Previews.colors(ctx)
            val colorText = colorMap.entries.joinToString("\n") { "${it.key}=${it.value}" }
            val digest = listOf(c.rulesText(), libText, c.chainText(), c.scale, c.genMode.id, c.debug, colorText, monetBg, monetFg).toString()
            if (!force && digest == lastDigest) return true

            val stageDir = File(ctx.filesDir, "hyperos_stage")
            val filesDir = File(stageDir, "files").apply { mkdirs() }
            val keepFiles = HashSet<String>()
            val lines = ArrayList<String>()
            // pkg -> (mode, monoFile, colorFile, monetFgFile, monetCompFile)
            val pkgDefaults = LinkedHashMap<String, List<String>>()

            val monetBgBmp = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888).apply {
                eraseColor(monetBg)
            }
            val monetBgBytes = pngBytes(monetBgBmp)
            monetBgBmp.recycle()
            val monetBgFile = "b" + sha1Hex(monetBgBytes) + ".png"
            writeIfMissing(File(filesDir, monetBgFile), monetBgBytes)
            keepFiles += monetBgFile

            val la = ctx.getSystemService(LauncherApps::class.java)
            val activities = la.getActivityList(null, Process.myUserHandle())
            for (lai in activities) {
                val cn = lai.componentName
                val pkg = cn.packageName
                val act = cn.className
                val target = "$pkg/$act"

                // 1) Monochrome glyph resolution (also render Monet-tinted foreground & composite for HyperOS China ROM)
                val resolved = Resolver.resolve(ctx, cn, lai.activityInfo, rules, Store.localFiles)
                var monoMode = '-'
                var monoFile = ""
                var monetFgFile = ""
                var monetCompFile = ""
                if (resolved.source == Resolver.Source.ORIGINAL) {
                    monoMode = 'O'
                } else if (resolved.glyph != null) {
                    monoMode = 'M'
                    if (resolved.source != Resolver.Source.NATIVE) {
                        val bmp = renderTintedGlyph(resolved.glyph, Color.WHITE, ICON_SIZE)
                        if (bmp != null) {
                            val bytes = pngBytes(bmp)
                            bmp.recycle()
                            val name = "m" + sha1Hex(bytes) + ".png"
                            writeIfMissing(File(filesDir, name), bytes)
                            keepFiles += name
                            monoFile = name
                        }
                    }
                    val fgBmp = renderTintedGlyph(resolved.glyph, monetFg, ICON_SIZE)
                    if (fgBmp != null) {
                        val bytes = pngBytes(fgBmp)
                        fgBmp.recycle()
                        val name = "t" + sha1Hex(bytes) + ".png"
                        writeIfMissing(File(filesDir, name), bytes)
                        keepFiles += name
                        monetFgFile = name
                    }
                    val compBmp = Previews.themed(ctx, resolved.glyph, ICON_SIZE)
                        ?: renderFallbackComposite(resolved.glyph, monetBg, monetFg, ICON_SIZE)
                    if (compBmp != null) {
                        val bytes = pngBytes(compBmp)
                        compBmp.recycle()
                        val name = "f" + sha1Hex(bytes) + ".png"
                        writeIfMissing(File(filesDir, name), bytes)
                        keepFiles += name
                        monetCompFile = name
                    }
                }

                // 2) Colour icon resolution
                var colorFile = ""
                val colorSpec = colorMap[target] ?: colorMap[pkg]
                if (colorSpec != null && colorSpec != "-") {
                    val id = colorSpec.substringBefore(':')
                    val shaped = colorSpec.substringAfter(':', "keep") == "system"
                    val srcBmp = Store.color(id)
                    if (srcBmp != null) {
                        val outBmp = IconRender.renderColor(
                            ctx,
                            srcBmp,
                            ICON_SIZE,
                            shaped,
                            Rect(0, 0, ICON_SIZE, ICON_SIZE),
                            null,
                        )
                        srcBmp.recycle()
                        if (outBmp != null) {
                            val bytes = pngBytes(outBmp)
                            outBmp.recycle()
                            val name = "c" + sha1Hex(bytes) + ".png"
                            writeIfMissing(File(filesDir, name), bytes)
                            keepFiles += name
                            colorFile = name
                        }
                    }
                }

                if (monoMode != '-' || colorFile.isNotEmpty()) {
                    val mode = when {
                        monoMode == 'O' && colorFile.isNotEmpty() -> 'B' // suppress mono + apply color
                        monoMode == 'O' -> 'O'
                        monoMode == 'M' && colorFile.isNotEmpty() -> 'X' // both mono + color
                        monoMode == 'M' -> 'M'
                        else -> 'C'
                    }
                    lines += "$target|$mode|$monoFile|$colorFile|$monetFgFile|$monetCompFile"
                    pkgDefaults.putIfAbsent(pkg, listOf(mode.toString(), monoFile, colorFile, monetFgFile, monetCompFile))
                }
            }

            // Package-level fallback entries for Resources_generate_from_pkg_name lookups
            for ((pkg, entry) in pkgDefaults) {
                lines += "$pkg|${entry[0]}|${entry[1]}|${entry[2]}|${entry[3]}|${entry[4]}"
            }

            // Clean stale staged PNGs
            filesDir.listFiles()?.forEach { f ->
                if (f.name !in keepFiles) f.delete()
            }

            val stamp = System.currentTimeMillis()
            val rulesOut = StringBuilder()
            rulesOut.append("#stamp=").append(stamp).append('\n')
            rulesOut.append("#debug=").append(if (c.debug) 1 else 0).append('\n')
            rulesOut.append("#monet_bg=").append(monetBgFile).append('\n')
            for (l in lines) rulesOut.append(l).append('\n')

            val rulesFile = File(stageDir, "rules.txt")
            rulesFile.writeText(rulesOut.toString(), Charsets.UTF_8)

            val script = """
                if [ -d /data/user_de/0/com.miui.home/files ]; then
                  BASE=/data/user_de/0/com.miui.home/files
                else
                  BASE=/data_mirror/data_de/null/0/com.miui.home/files
                fi
                DST="${'$'}BASE/hometint"
                OWNER=${'$'}(stat -c %u:%g "${'$'}BASE" 2>/dev/null || echo "10148:10148")
                CTX=${'$'}(ls -Zd "${'$'}BASE" 2>/dev/null | awk '{print ${'$'}1}')
                mkdir -p "${'$'}DST/files" || exit 1
                cp -f '${filesDir.path}'/*.png "${'$'}DST/files/" 2>/dev/null || true
                for f in "${'$'}DST/files/"*.png; do
                  [ -e "${'$'}f" ] || continue
                  b=${'$'}(basename "${'$'}f")
                  [ -f '${filesDir.path}/'"${'$'}b" ] || rm -f "${'$'}f"
                done
                cp -f '${rulesFile.path}' "${'$'}DST/rules.txt.tmp" || exit 2
                chown -R "${'$'}OWNER" "${'$'}DST"
                chmod 0755 "${'$'}DST" "${'$'}DST/files"
                chmod 0644 "${'$'}DST/files/"*.png "${'$'}DST/rules.txt.tmp" 2>/dev/null || true
                if [ -n "${'$'}CTX" ]; then chcon -R "${'$'}CTX" "${'$'}DST" 2>/dev/null || true; fi
                mv -f "${'$'}DST/rules.txt.tmp" "${'$'}DST/rules.txt" || exit 3
                echo ok
            """.trimIndent()

            val res = Root.run(script, timeoutMs = 30_000, mountMaster = true)
            if (res.output?.lineSequence()?.any { it.trim() == "ok" } == true) {
                lastDigest = digest
                return true
            }
            Log.w(TAG, "HyperOsSync root copy failed: ${res.problem}")
            false
        } catch (t: Throwable) {
            Log.w(TAG, "HyperOsSync failed", t)
            false
        }
    }

    /** Renders [glyph] directly on a transparent 108dp canvas tinted with [tint] as ARGB_8888. */
    private fun renderTintedGlyph(glyph: android.graphics.drawable.Drawable, tint: Int, size: Int): Bitmap? {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val copy = glyph.constantState?.newDrawable()?.mutate() ?: glyph.mutate()
        copy.setBounds(0, 0, size, size)
        copy.colorFilter = BlendModeColorFilter(tint, BlendMode.SRC_IN)
        copy.draw(c)
        return out
    }

    /** Fallback composite for legacy non-adaptive icons if Previews.themed returns null. */
    private fun renderFallbackComposite(
        glyph: android.graphics.drawable.Drawable,
        bg: Int,
        fg: Int,
        size: Int,
    ): Bitmap? {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(bg)
        val inset = (size / 6f).toInt()
        val copy = glyph.constantState?.newDrawable()?.mutate() ?: glyph.mutate()
        copy.setBounds(-inset, -inset, size + inset, size + inset)
        copy.colorFilter = BlendModeColorFilter(fg, BlendMode.SRC_IN)
        copy.draw(c)
        return out
    }

    private fun pngBytes(b: Bitmap): ByteArray =
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    private fun sha1Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun writeIfMissing(f: File, bytes: ByteArray) {
        if (f.isFile && f.length() == bytes.size.toLong()) return
        f.writeBytes(bytes)
    }
}
