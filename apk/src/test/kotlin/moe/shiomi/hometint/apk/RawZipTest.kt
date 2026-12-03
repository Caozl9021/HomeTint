// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RawZipTest {
    /**
     * A zip whose one deflated entry, [name], inflates to [actual] zero bytes while its central directory says [declared]
     * (the size [RawZip] goes by).
     */
    private fun zipDeclaring(file: File, name: String, actual: Long, declared: Int): File {
        ZipOutputStream(file.outputStream().buffered()).use { z ->
            z.setLevel(java.util.zip.Deflater.BEST_SPEED)
            z.putNextEntry(ZipEntry(name))
            val zeros = ByteArray(1 shl 20)
            var left = actual
            while (left > 0) {
                val n = minOf(left, zeros.size.toLong()).toInt()
                z.write(zeros, 0, n)
                left -= n
            }
            z.closeEntry()
        }
        val b = file.readBytes()
        val buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        // (The central directory entry: its uncompressed size at offset 24.)
        val cen = (b.size - 22 downTo 0).first { buf.getInt(it) == 0x02014b50 }
        buf.putInt(cen + 24, declared)
        file.writeBytes(b)
        return file
    }

    @Test
    fun anEntryInflatingPastItsSizeIsRefusedUnread() {
        // A gigabyte of zeros saying it is ten bytes: refused after eleven, not inflated whole (that alone would not fit
        // in the tests' memory).
        val f = zipDeclaring(File(testOut, "raw-bomb.zip"), "resources.arsc", 1L shl 30, 10)
        RawZip(f).use { z ->
            val started = System.nanoTime()
            try {
                z.bytes(z.entry("resources.arsc")!!)
                fail("expected the size to be refused")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!, e.message!!.contains("size of"))
            }
            assertTrue("read for ${(System.nanoTime() - started) / 1_000_000} ms", System.nanoTime() - started < 5_000_000_000L)
        }
        f.delete()
    }

    @Test
    fun entriesAreReadWholeAndTheirInflatersEnded() {
        val f = File(testOut, "raw-ok.zip")
        val data = ByteArray(300_000) { (it % 251).toByte() }
        ZipOutputStream(f.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("a.bin")); z.write(data); z.closeEntry()
        }
        RawZip(f).use { z ->
            // (Many times over: each read frees its inflater's native memory at once, not when a collector comes by.)
            repeat(200) { assertArrayEquals(data, z.bytes(z.entry("a.bin")!!)) }
        }
        // Shorter than it says: refused too.
        val short = zipDeclaring(File(testOut, "raw-short.zip"), "b.bin", 100, 200)
        RawZip(short).use { z ->
            try {
                z.bytes(z.entry("b.bin")!!)
                fail("expected the size to be refused")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!, e.message!!.contains("size of"))
            }
        }
    }
}
