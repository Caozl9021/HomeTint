// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.apk

import java.net.URLClassLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

class AndroidAttrsTest {
    @Test
    fun tableListsEveryPropertyOnce() {
        val props = AndroidAttrs::class.java.declaredFields.filter { it.type == Attr::class.java }.map {
            it.isAccessible = true
            it.get(AndroidAttrs) as Attr
        }
        assertEquals(props.map { it.name }.toSet(), AndroidAttrs.all.map { it.name }.toSet())
        assertEquals(AndroidAttrs.all.size, AndroidAttrs.all.map { it.name }.toSet().size)
        assertEquals(AndroidAttrs.all.size, AndroidAttrs.all.map { it.id }.toSet().size)
        // Each property is named like its attribute.
        for (f in AndroidAttrs::class.java.declaredFields.filter { it.type == Attr::class.java }) {
            f.isAccessible = true
            assertEquals(f.name, (f.get(AndroidAttrs) as Attr).name)
        }
    }

    /** Every id against android.R.attr in android.jar; the few hidden there against the framework resource table. */
    @Test
    fun idsMatchTheFramework() {
        val jar = Sdk.androidJar
        assumeNotNull(jar)
        val hidden = ArrayList<Attr>()
        URLClassLoader(arrayOf(jar!!.toURI().toURL()), null).use { loader ->
            val r = Class.forName("android.R\$attr", false, loader)
            for (a in AndroidAttrs.all) {
                val f = try { r.getField(a.name) } catch (_: NoSuchFieldException) { null }
                if (f == null) hidden += a else assertEquals(a.name, "0x%08x".format(f.getInt(null)), "0x%08x".format(a.id))
            }
        }
        assertEquals(listOf("compileSdkVersion", "compileSdkVersionCodename"), hidden.map { it.name })
        val aapt2 = Sdk.aapt2
        assumeNotNull(aapt2)
        val dump = Sdk.run(jar.parentFile, aapt2!!.path, "dump", "resources", jar.name)
        assertEquals(dump.output.take(500), 0, dump.exit)
        for (a in hidden) {
            assertTrue(a.name, dump.output.contains("resource 0x%08x attr/%s ".format(a.id, a.name)))
        }
    }
}
