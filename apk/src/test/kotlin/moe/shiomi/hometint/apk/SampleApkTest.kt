// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

import java.io.File
import java.security.KeyPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.BeforeClass
import org.junit.Test

/**
 * Builds a sample icon pack the way the app will (sample.apk: no code, EC key, v2 + v3; sample-code.apk: a placeholder
 * classes.dex, RSA key; sample-v2.apk: v2 only) into build/test-out and checks them with aapt2, apksigner, zipalign.
 */
class SampleApkTest {
    companion object {
        const val PACKAGE = "moe.shiomi.hometint.iconpack.test"

        // Framework ids (android.R in android.jar; the app reads them at runtime).
        const val SYSTEM_ACCENT1_100 = 0x0106003a
        const val SYSTEM_NEUTRAL1_800 = 0x01060027
        const val THEME_DEVICE_DEFAULT = 0x01030128
        const val THEME_NO_DISPLAY = 0x01030055

        lateinit var sample: File
        lateinit var sampleCode: File
        lateinit var sampleV2: File

        fun build(out: File, keys: KeyPair, hasCode: Boolean, v3: Boolean = true) {
            val table = ResTable(PACKAGE)
            val label = table.string("app_name", "HomeTint Test Pack")
            table.string("app_name", "HomeTint 测试图标包", ResConfig.parse("zh-rCN"))
            table.string("app_name", "HomeTint 測試圖示包", ResConfig.parse("zh-rTW"))
            table.string("app_name", "HomeTint テストパック", ResConfig.parse("ja"))
            val bg = table.colorRef("bg", SYSTEM_ACCENT1_100)
            table.colorRef("bg", SYSTEM_NEUTRAL1_800, ResConfig.NIGHT)
            val fg = table.color("fg", 0xFF1B1B1F.toInt())
            table.color("fg", 0xFFE3E2E6.toInt(), ResConfig.NIGHT)
            val nodpi = ResConfig(density = ResConfig.DENSITY_NONE)
            val glyph = table.file("drawable", "m_x", "res/drawable-nodpi/m_x.png", nodpi)
            val icons = listOf("x", "com_example_main", "com_b_c").associateWith { name ->
                table.file("drawable", name, "res/drawable-nodpi/$name.png", nodpi)
            }
            val icon = table.file("mipmap", "ic_launcher", "res/mipmap-anydpi/ic_launcher.xml", ResConfig.parse("anydpi"))
            table.file("xml", "appfilter", "res/xml/appfilter.xml")
            table.bool("generated", true)
            assertEquals(icons.getValue("x"), table.id("drawable", "x"))

            val adaptive = Axml.document {
                element("adaptive-icon") {
                    element("background") { ref(AndroidAttrs.drawable, bg) }
                    element("foreground") {
                        element("bitmap") {
                            ref(AndroidAttrs.src, glyph)
                            ref(AndroidAttrs.tint, fg)
                        }
                    }
                    element("monochrome") { ref(AndroidAttrs.drawable, glyph) }
                }
            }
            val appfilter = Axml.document {
                element("resources") {
                    element("item") {
                        attr("component", "ComponentInfo{com.example/com.example.Main}")
                        attr("drawable", "x")
                        // (Its id too, as the pack's own page reads it: iconpack's Pack.DRAWABLE_ID.)
                        attr("ht_drawable", ResValue.reference(icons.getValue("x")))
                    }
                }
            }
            val manifest = Manifests.iconPack(
                packageName = PACKAGE, versionCode = 3, versionName = "0.3-test", minSdk = 31, targetSdk = 37,
                label = label, icon = icon, roundIcon = icon, hasCode = hasCode, theme = THEME_DEVICE_DEFAULT,
                allowBackup = false, supportsRtl = true, queries = listOf("moe.shiomi.hometint"),
                queryIntents = listOf(Manifests.IntentFilter(listOf("android.intent.action.MAIN"), listOf("android.intent.category.HOME"))),
                activities = listOf(
                    Manifests.Activity(
                        name = "moe.shiomi.hometint.iconpack.Pack", exported = true, theme = THEME_NO_DISPLAY,
                        label = label, excludeFromRecents = true,
                        filters = listOf(
                            Manifests.IntentFilter(
                                actions = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME",
                                    "org.adw.launcher.icons.ACTION_PICK_ICON"),
                                categories = listOf("android.intent.category.DEFAULT"),
                            ),
                            Manifests.IntentFilter(
                                actions = listOf("android.intent.action.MAIN"),
                                categories = listOf("com.teslacoilsw.launcher.THEME", "com.anddoes.launcher.THEME",
                                    "com.fede.launcher.THEME_ICONPACK", "android.intent.category.DEFAULT"),
                            ),
                        ),
                    ),
                    Manifests.Activity(
                        name = "moe.shiomi.hometint.iconpack.Launcher", exported = true, enabled = false,
                        targetActivity = "moe.shiomi.hometint.iconpack.Pack",
                        filters = listOf(Manifests.IntentFilter(listOf("android.intent.action.MAIN"),
                            listOf("android.intent.category.LAUNCHER"))),
                    ),
                ),
            ).toByteArray()
            val png = TestPng.glyph(96)
            val cert = TestCert.selfSigned(keys)
            ApkWriter.write(out, manifest, keys.private, cert, v3) {
                if (hasCode) add("classes.dex", "dex\n035\u0000".toByteArray() + ByteArray(0x68))
                add(ApkWriter.RESOURCES, table.build())
                add("res/mipmap-anydpi/ic_launcher.xml", adaptive)
                add("res/xml/appfilter.xml", appfilter)
                add("res/drawable-nodpi/m_x.png", png)
                for (name in icons.keys) add("res/drawable-nodpi/$name.png", png)
            }
        }

        @BeforeClass
        @JvmStatic
        fun buildSamples() {
            sample = File(testOut, "sample.apk").also { build(it, TestCert.ecKeyPair(), hasCode = false) }
            sampleCode = File(testOut, "sample-code.apk").also { build(it, TestCert.rsaKeyPair(), hasCode = true) }
            sampleV2 = File(testOut, "sample-v2.apk").also { build(it, TestCert.ecKeyPair(), hasCode = false, v3 = false) }
        }
    }

    private fun aapt2(vararg args: String, apk: File = sample): String {
        val tool = Sdk.aapt2
        assumeNotNull(tool)
        val r = Sdk.run(apk.parentFile, tool!!.path, *args, apk.name)
        assertEquals(r.output, 0, r.exit)
        println("aapt2 ${args.joinToString(" ")} ${apk.name}:\n${r.output}")
        return r.output
    }

    @Test
    fun zipStructure() {
        for (apk in listOf(sample, sampleCode, sampleV2)) {
            val zip = TestParse.zip(apk)
            assertEquals(ApkWriter.MANIFEST, zip.entries.first().name)
            for (e in zip.entries) if (e.method == ApkWriter.STORED) assertEquals(e.name, 0L, e.dataOffset % 4)
            assertEquals(ApkWriter.STORED, zip.entries.first { it.name == ApkWriter.RESOURCES }.method)
        }
    }

    @Test
    fun badging() {
        for (apk in listOf(sample, sampleCode)) {
            val out = aapt2("dump", "badging", apk = apk)
            assertTrue(out.contains("package: name='$PACKAGE' versionCode='3' versionName='0.3-test'"))
            assertTrue(out.contains("minSdkVersion:'31'"))
            assertTrue(out.contains("targetSdkVersion:'37'"))
            assertTrue(out.contains("application-label:'HomeTint Test Pack'"))
            assertTrue(out.contains("application-label-zh-CN:"))
            assertTrue(out.contains("application-label-zh-TW:"))
            assertTrue(out.contains("application-label-ja:"))
            assertTrue(out.contains("icon='res/mipmap-anydpi/ic_launcher.xml'"))
        }
    }

    @Test
    fun resources() {
        val out = aapt2("dump", "resources")
        assertTrue(out.contains("Package name=$PACKAGE id=7f"))
        assertTrue(out.contains("resource 0x7f050000 color/bg"))
        assertTrue(out.contains("() @0x0106003a"))
        assertTrue("night variant", out.contains("(night) @0x01060027"))
        assertTrue(out.contains("(night) #ffe3e2e6"))
        assertTrue(out.contains("resource 0x7f040000 string/app_name"))
        assertTrue(out.contains("(zh-rCN) \"HomeTint"))
        assertTrue(out.contains("(nodpi) (file) res/drawable-nodpi/x.png type=PNG"))
        assertTrue(out.contains("(anydpi) (file) res/mipmap-anydpi/ic_launcher.xml type=XML"))
        assertTrue(out.contains("() (file) res/xml/appfilter.xml type=XML"))
        assertTrue(out.contains("resource 0x7f060000 bool/generated"))
    }

    @Test
    fun manifestTree() {
        val out = aapt2("dump", "xmltree", "--file", "AndroidManifest.xml")
        assertTrue(out.contains("A: package=\"$PACKAGE\""))
        assertTrue(out.contains("A: http://schemas.android.com/apk/res/android:versionCode(0x0101021b)=3"))
        assertTrue(out.contains("A: http://schemas.android.com/apk/res/android:minSdkVersion(0x0101020c)=31"))
        assertTrue(out.contains("A: http://schemas.android.com/apk/res/android:label(0x01010001)=@0x7f040000"))
        assertTrue(out.contains("A: http://schemas.android.com/apk/res/android:theme(0x01010000)=@0x01030128"))
        assertTrue(out.contains("A: http://schemas.android.com/apk/res/android:hasCode(0x0101000c)=false"))
        assertTrue(out.contains("A: http://schemas.android.com/apk/res/android:excludeFromRecents(0x01010017)=true"))
        assertTrue(out.contains("E: queries"))
        assertTrue(out.contains("android:name(0x01010003)=\"moe.shiomi.hometint\""))
        assertTrue(out.contains("E: intent"))
        assertTrue(out.contains("android:name(0x01010003)=\"android.intent.category.HOME\""))
        assertTrue(out.contains("E: activity-alias"))
        assertTrue(out.contains("android:enabled(0x0101000e)=false"))
        assertTrue(out.contains("\"com.teslacoilsw.launcher.THEME\""))
    }

    @Test
    fun appfilterAndIconTrees() {
        val filter = aapt2("dump", "xmltree", "--file", "res/xml/appfilter.xml")
        assertTrue(filter.contains("E: resources"))
        assertTrue(filter.contains("A: component=\"ComponentInfo{com.example/com.example.Main}\""))
        assertTrue(filter.contains("A: drawable=\"x\""))
        assertTrue(filter, filter.contains("A: ht_drawable=@0x7f010001"))
        val icon = aapt2("dump", "xmltree", "--file", "res/mipmap-anydpi/ic_launcher.xml")
        assertTrue(icon.contains("E: adaptive-icon"))
        assertTrue(icon.contains("android:drawable(0x01010199)=@0x7f050000"))
        assertTrue(icon.contains("android:src(0x01010119)=@0x7f010000"))
        assertTrue(icon.contains("android:tint(0x01010121)=@0x7f050001"))
        assertTrue(icon.contains("E: monochrome"))
    }

    private fun apksigner(apk: File, minSdk: Int): String {
        val tool = Sdk.apksigner
        assumeNotNull(tool)
        val r = Sdk.run(apk.parentFile, tool!!.path, "verify", "-v", "--min-sdk-version", "$minSdk", apk.name)
        println("apksigner verify -v --min-sdk-version $minSdk ${apk.name}:\n${r.output}")
        assertEquals(r.output, 0, r.exit)
        assertTrue(r.output.contains("Verifies"))
        assertTrue(r.output.contains("Number of signers: 1"))
        // The JDK's own native-access notice for apksigner's Conscrypt is not about the APK.
        val warnings = r.output.lines().filter { it.startsWith("WARNING") && !JVM_NOTICE.containsMatchIn(it) }
        assertTrue("warnings: $warnings", warnings.isEmpty())
        return r.output
    }

    private val JVM_NOTICE = Regex("restricted method|java\\.lang\\.System|enable-native-access", RegexOption.IGNORE_CASE)

    /**
     * For minSdk >= 28 apksigner checks only v3 when it is there (as the platform does), so v2 is also checked with a
     * lower minSdk, and on its own in sample-v2.apk.
     */
    @Test
    fun apksignerVerifies() {
        for (apk in listOf(sample, sampleCode)) {
            assertTrue(apksigner(apk, 31).contains("Verified using v3 scheme (APK Signature Scheme v3): true"))
            val both = apksigner(apk, 24)
            assertTrue(both.contains("Verified using v2 scheme (APK Signature Scheme v2): true"))
            assertTrue(both.contains("Verified using v3 scheme (APK Signature Scheme v3): true"))
        }
        val v2 = apksigner(sampleV2, 31)
        assertTrue(v2.contains("Verified using v2 scheme (APK Signature Scheme v2): true"))
        assertTrue(v2.contains("Verified using v3 scheme (APK Signature Scheme v3): false"))
    }

    @Test
    fun zipalignAccepts() {
        val tool = Sdk.zipalign
        assumeNotNull(tool)
        for (apk in listOf(sample, sampleCode, sampleV2)) {
            val r = Sdk.run(apk.parentFile, tool!!.path, "-c", "-v", "4", apk.name)
            assertEquals(r.output, 0, r.exit)
            assertTrue(r.output, r.output.contains("Verification succesful") || r.output.contains("Verification successful"))
        }
    }
}
