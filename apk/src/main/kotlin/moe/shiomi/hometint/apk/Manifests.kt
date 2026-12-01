// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

/** The AndroidManifest.xml of an icon pack: binary in the APK, as source in a project ([projectText]). */
object Manifests {
    class IntentFilter(
        val actions: List<String>,
        val categories: List<String> = emptyList(),
        val priority: Int? = null,
    )

    /**
     * An `<activity>`, or with [targetActivity] an `<activity-alias>` of it. [exported] is always written (the
     * platform requires it for components with intent filters since Android 12); null fields are left out.
     * [label] and [theme] are resource ids (a string; a framework style such as 0x01030055 Theme.NoDisplay).
     */
    class Activity(
        val name: String,
        val exported: Boolean,
        val enabled: Boolean? = null,
        val theme: Int? = null,
        val label: Int? = null,
        val excludeFromRecents: Boolean? = null,
        val taskAffinity: String? = null,
        val filters: List<IntentFilter> = emptyList(),
        val targetActivity: String? = null,
    )

    /**
     * [label] is a string resource id, [icon] and [roundIcon] mipmap or drawable ids, [theme] a style id. A
     * [versionCode] above Int.MAX_VALUE is split into versionCodeMajor and versionCode, as the platform reads it.
     * [queries] are package names the pack may see (Android 11+ package visibility), written as
     * `<queries><package android:name=…/></queries>`; [queryIntents] the apps it may see by what they handle, as
     * `<queries><intent><action …/><category …/></intent></queries>` (priority is not written there). [supportsRtl]:
     * without it the app runs in RTL compatibility mode, where a view's paddingStart/End are ignored whenever a
     * paddingLeft/Right is set too (as MDC's Material3 button styles under the Expressive ones do).
     */
    fun iconPack(
        packageName: String,
        versionCode: Long,
        versionName: String,
        minSdk: Int,
        targetSdk: Int,
        label: Int,
        icon: Int,
        hasCode: Boolean,
        roundIcon: Int? = null,
        theme: Int? = null,
        allowBackup: Boolean? = null,
        supportsRtl: Boolean? = null,
        compileSdk: Int? = null,
        compileSdkCodename: String? = null,
        queries: List<String> = emptyList(),
        queryIntents: List<IntentFilter> = emptyList(),
        activities: List<Activity> = emptyList(),
    ): Axml.Document {
        require(versionCode >= 0) { "versionCode: $versionCode" }
        return Axml.tree {
            element("manifest") {
                attr("package", packageName)
                attr(AndroidAttrs.versionCode, versionCode.toInt()) // the low 32 bits
                if (versionCode ushr 32 != 0L) attr(AndroidAttrs.versionCodeMajor, (versionCode ushr 32).toInt())
                attr(AndroidAttrs.versionName, versionName)
                compileSdk?.let { attr(AndroidAttrs.compileSdkVersion, it) }
                compileSdkCodename?.let { attr(AndroidAttrs.compileSdkVersionCodename, it) }
                element("uses-sdk") {
                    attr(AndroidAttrs.minSdkVersion, minSdk)
                    attr(AndroidAttrs.targetSdkVersion, targetSdk)
                }
                if (queries.isNotEmpty() || queryIntents.isNotEmpty()) element("queries") {
                    for (p in queries) element("package") { attr(AndroidAttrs.name, p) }
                    for (f in queryIntents) element("intent") {
                        for (action in f.actions) element("action") { attr(AndroidAttrs.name, action) }
                        for (c in f.categories) element("category") { attr(AndroidAttrs.name, c) }
                    }
                }
                element("application") {
                    ref(AndroidAttrs.label, label)
                    ref(AndroidAttrs.icon, icon)
                    roundIcon?.let { ref(AndroidAttrs.roundIcon, it) }
                    theme?.let { ref(AndroidAttrs.theme, it) }
                    attr(AndroidAttrs.hasCode, hasCode)
                    allowBackup?.let { attr(AndroidAttrs.allowBackup, it) }
                    supportsRtl?.let { attr(AndroidAttrs.supportsRtl, it) }
                    for (a in activities) element(if (a.targetActivity != null) "activity-alias" else "activity") {
                        attr(AndroidAttrs.name, a.name)
                        a.targetActivity?.let { attr(AndroidAttrs.targetActivity, it) }
                        attr(AndroidAttrs.exported, a.exported)
                        a.enabled?.let { attr(AndroidAttrs.enabled, it) }
                        a.theme?.let { ref(AndroidAttrs.theme, it) }
                        a.label?.let { ref(AndroidAttrs.label, it) }
                        a.excludeFromRecents?.let { attr(AndroidAttrs.excludeFromRecents, it) }
                        a.taskAffinity?.let { attr(AndroidAttrs.taskAffinity, it) }
                        for (f in a.filters) element("intent-filter") {
                            f.priority?.let { attr(AndroidAttrs.priority, it) }
                            for (action in f.actions) element("action") { attr(AndroidAttrs.name, action) }
                            for (c in f.categories) element("category") { attr(AndroidAttrs.name, c) }
                        }
                    }
                }
            }
        }
    }

    /**
     * Manifest [tree] as an Android project's source manifest: what the build sets itself (package, versions, SDK
     * levels: the app's build.gradle.kts) left out, as the Android Gradle plugin requires; and what the libraries'
     * manifests would add to it removed (androidx.core's permission, androidx.startup's provider, profileinstaller's
     * receiver), so the pack built from it has no more than the one HomeTint writes: no permission, its pages only.
     */
    fun projectText(tree: Axml.Document, names: (Int) -> String?): String {
        var text = tree.toText(names) { element, attr ->
            element == "uses-sdk" && attr == null || element == "manifest" && attr in BUILD_ATTRS
        }
        val root = "<manifest xmlns:android=\"${AndroidAttrs.NS}\">\n"
        check(text.contains(root)) { "unexpected manifest root" }
        text = text.replaceFirst(root, "<manifest xmlns:android=\"${AndroidAttrs.NS}\"\n    xmlns:tools=\"$TOOLS\">\n" +
            "    <!-- Added by the libraries' manifests, not wanted in an icon pack. -->\n" +
            REMOVED_TOP.joinToString("") { "    $it\n" })
        val app = Regex("\n    <application\\b[^>]*>\n").find(text) ?: error("no application element")
        return text.substring(0, app.range.last + 1) + REMOVED_APP.joinToString("") { "        $it\n" } + text.substring(app.range.last + 1)
    }

    private const val TOOLS = "http://schemas.android.com/tools"
    private const val PERMISSION = "\${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    private val REMOVED_TOP = listOf(
        "<permission android:name=\"$PERMISSION\" tools:node=\"remove\" />",
        "<uses-permission android:name=\"$PERMISSION\" tools:node=\"remove\" />",
    )
    private val REMOVED_APP = listOf(
        "<provider android:name=\"androidx.startup.InitializationProvider\" android:authorities=\"\${applicationId}.androidx-startup\" tools:node=\"remove\" />",
        "<receiver android:name=\"androidx.profileinstaller.ProfileInstallReceiver\" tools:node=\"remove\" />",
    )

    private val BUILD_ATTRS = setOf(
        "package", "versionCode", "versionCodeMajor", "versionName", "compileSdkVersion", "compileSdkVersionCodename",
    )
}
