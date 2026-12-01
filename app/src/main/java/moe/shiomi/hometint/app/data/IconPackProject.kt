// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.content.Context
import androidx.annotation.WorkerThread
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import moe.shiomi.hometint.app.data.IconPackExport.MIN_SDK
import moe.shiomi.hometint.app.data.IconPackExport.Record

/**
 * A pack as an Android project (Android Studio, Gradle), for stores that take app bundles only (Google Play) and for
 * authors who build it themselves: the icon pack template's sources (Apache-2.0; assets/iconpack/project.zip, made
 * from iconpack/ when HomeTint is built) and the pack's own files as source, from the same build that makes its APK
 * (IconPackBuild): icons, icon maps, texts in its languages, its manifest.
 *
 * Nothing in it comes from the pack's texts but its resources (escaped: they stay text); the build scripts take only
 * the package name and version, both checked.
 */
internal object IconPackProject {
    const val ASSET = "iconpack/project.zip"

    /** Files of the template project whose names end in this are filled in for the pack (and lose it). */
    private const val FILLED = ".in"

    /** The project of pack [r] as a zip (a folder named after its package) into [out]. */
    @WorkerThread
    fun export(ctx: Context, r: Record, out: OutputStream, progress: (Int) -> Unit) {
        require(PackNames.valid(r.pkg)) { "package name: ${r.pkg}" }
        val project = IconPackBuild.Project()
        val (apk, _) = IconPackBuild.build(ctx, r, progress, project)
        try {
            // Checked as every pack is: the project holds what this APK holds.
            PackGuard.check(ctx, apk, r.pkg)
        } finally {
            apk.parentFile?.deleteRecursively()
        }
        val fields = fields(r, ctx.applicationInfo.targetSdkVersion)
        ctx.assets.open(ASSET).use { write(it, project.files, fields, r.pkg + "/", out) }
    }

    /** What the template project's [FILLED] files are filled in with. */
    internal fun fields(r: Record, targetSdk: Int): Map<String, String> {
        val versionName = r.versionName?.let(PackNames::version) ?: r.versionCode.toString()
        // (Both are checked names, without quotes, backslashes or dollar signs: nothing to escape in a Kotlin string.)
        check(PackNames.valid(r.pkg) && PackNames.version(versionName) == versionName)
        return mapOf(
            "@PACKAGE@" to r.pkg,
            "@VERSION_CODE@" to r.versionCode.toString(),
            "@VERSION_NAME@" to versionName,
            "@MIN_SDK@" to MIN_SDK.toString(),
            "@TARGET_SDK@" to targetSdk.toString(),
        )
    }

    /** The template project from [template] (with its [FILLED] files filled in) and the pack's [files], under [root]. */
    internal fun write(template: InputStream, files: Map<String, ByteArray>, fields: Map<String, String>, root: String, out: OutputStream) {
        val written = HashSet<String>()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                require(!name.startsWith("/") && !name.contains("..") && !name.contains('\\')) { "path: $name" }
                check(written.add(name)) { "$name twice" }
                zip.putNextEntry(ZipEntry(root + name))
                zip.write(bytes)
                zip.closeEntry()
            }
            ZipInputStream(template).use { src ->
                while (true) {
                    val e = src.nextEntry ?: break
                    if (e.isDirectory) continue
                    val bytes = src.readBytes()
                    if (e.name.endsWith(FILLED)) {
                        var text = String(bytes, Charsets.UTF_8)
                        for ((k, v) in fields) text = text.replace(k, v)
                        check(!Regex("@[A-Z_]+@").containsMatchIn(text)) { "${e.name}: not filled in" }
                        put(e.name.removeSuffix(FILLED), text.toByteArray())
                    } else {
                        put(e.name, bytes)
                    }
                }
            }
            for ((name, bytes) in files) put(name, bytes)
        }
    }
}
