// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import androidx.annotation.WorkerThread
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** Installed icon packs (ADW / Nova format): appfilter.xml maps components to drawables. */
object IconPacks {
    data class Pack(val pkg: String, val label: String)
    data class Item(val drawable: String, val components: List<String>)

    private val ACTIONS = listOf(
        Intent("org.adw.launcher.THEMES"),
        Intent("org.adw.ActivityStarter.THEMES"),
        Intent("com.novalauncher.THEME"),
        Intent("com.gau.go.launcherex.theme"),
        Intent("com.dlto.atom.launcher.THEME"),
        Intent(Intent.ACTION_MAIN).addCategory("com.anddoes.launcher.THEME"),
        Intent(Intent.ACTION_MAIN).addCategory("com.teslacoilsw.launcher.THEME"),
    )

    @WorkerThread
    fun list(ctx: Context): List<Pack> {
        val pm = ctx.packageManager
        val seen = LinkedHashMap<String, Pack>()
        for (intent in ACTIONS) {
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg !in seen) seen[pkg] = Pack(pkg, ri.activityInfo.applicationInfo.loadLabel(pm).toString())
            }
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    @WorkerThread
    fun items(ctx: Context, pkg: String): List<Item> {
        val res = ctx.packageManager.getResourcesForApplication(pkg)
        val byDrawable = LinkedHashMap<String, MutableList<String>>()
        parse(res, pkg) { component, drawable -> byDrawable.getOrPut(drawable) { mutableListOf() } += component }
        return byDrawable.map { Item(it.key, it.value) }
    }

    @SuppressLint("DiscouragedApi")
    private fun parse(res: Resources, pkg: String, item: (String, String) -> Unit) {
        val xmlId = res.getIdentifier("appfilter", "xml", pkg)
        // Closed after reading (the resource parser and the asset stream hold native resources).
        if (xmlId != 0) {
            res.getXml(xmlId).use { read(it, item) }
        } else {
            res.assets.open("appfilter.xml").use { input ->
                read(XmlPullParserFactory.newInstance().newPullParser().apply { setInput(input, null) }, item)
            }
        }
    }

    private fun read(parser: XmlPullParser, item: (String, String) -> Unit) {
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                val component = parser.getAttributeValue(null, "component")
                val drawable = parser.getAttributeValue(null, "drawable")
                if (component != null && !drawable.isNullOrEmpty()) item(component, drawable)
            }
            ev = parser.next()
        }
    }

    /** "ComponentInfo{pkg/act}" entries naming this app. */
    fun matches(item: Item, pkg: String, act: String?): Boolean = item.components.any {
        val inner = it.removePrefix("ComponentInfo{").removeSuffix("}")
        val p = inner.substringBefore('/')
        val a = inner.substringAfter('/', "")
        p == pkg && (act == null || a.isEmpty() || a == act || (a.startsWith(".") && pkg + a == act))
    }

    @SuppressLint("DiscouragedApi", "UseCompatLoadingForDrawables")
    fun drawable(ctx: Context, pkg: String, name: String): Drawable? = runCatching {
        val res = ctx.packageManager.getResourcesForApplication(pkg)
        val id = res.getIdentifier(name, "drawable", pkg)
        if (id == 0) null else res.getDrawable(id, null)
    }.getOrNull()
}
