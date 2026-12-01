// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aliases (§4.3): an app using another app's icons. A library HomeTint exports has one for every app sharing another's
 * icons, thousands in a large one: all of them are read, and what they add is counted as the app counts it.
 */
class AliasesTest {
    private val dir: File = Files.createTempDirectory("aliases").toFile()

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52,
        0, 0, 0, 64, 0, 0, 0, 64, 8, 6, 0, 0, 0, 0, 0, 0)

    private fun zip(info: String, vararg images: String): File = File(dir, "l${info.hashCode()}.zip").also { f ->
        ZipOutputStream(f.outputStream()).use { z ->
            z.putNextEntry(ZipEntry(LibraryZip.INFO)); z.write(info.toByteArray()); z.closeEntry()
            for (p in images) { z.putNextEntry(ZipEntry(p)); z.write(png); z.closeEntry() }
        }
    }

    @Test
    fun manyAliasesAreAllRead() {
        val aliases = (1..5000).joinToString(",") { "\"com.example.a$it\":\"com.example.base\"" }
        val info = LibraryInfo.parse("""{"format":2,"name":"Big","aliases":{$aliases}}""".toByteArray())!!
        assertEquals(5000, info.aliases.size)
        // (An info file of hundreds of KB: within what a reader takes.)
        val f = zip("""{"format":2,"name":"Big","aliases":{$aliases}}""", "com.example.base/monochrome.png")
        ZipFile(f).use { z ->
            val scan = LibraryZip.scan(z) { true }
            assertEquals("Big", scan.info.name)
            assertEquals(5000, LibraryZip.aliased(scan).size)
        }
    }

    @Test
    fun aliasesAddWhatTheirAppHas() {
        val f = zip(
            """{"format":2,"name":"L","aliases":{"com.b":"com.a","com.c/com.c.Main":"com.a","com.d":"com.x.Main","com.e":"com.none"}}""",
            "com.a/monochrome.png", "com.a/icon.png", "com.x/com.x.Main_monochrome.png", "icons/star.png", "cover.png",
        )
        ZipFile(f).use { z ->
            val scan = LibraryZip.scan(z) { true }
            val added = LibraryZip.aliased(scan).map { (alias, item) -> alias to item.path }.toSet()
            assertEquals(setOf(
                "com.b" to "com.a/monochrome.png", "com.b" to "com.a/icon.png",
                "com.c/com.c.Main" to "com.a/monochrome.png", "com.c/com.c.Main" to "com.a/icon.png",
            ), added)
            // (An alias names its app by exact spelling: "com.x.Main" is no app of this zip, "com.none" has no images.)
            assertTrue(LibraryZip.aliased(scan).none { it.first == "com.d" || it.first == "com.e" })
            assertEquals("com.x/com.x.Main", LibraryZip.target(scan.items.single { it.path.startsWith("com.x/") }))
            assertEquals(null, LibraryZip.target(scan.items.single { it.path == "icons/star.png" }))
        }
    }
}
