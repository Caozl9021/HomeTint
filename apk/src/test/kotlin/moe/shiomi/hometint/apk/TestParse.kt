// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** Independent minimal readers for the formats under test; they check every chunk header and size on the way. */
object TestParse {
    fun le(b: ByteArray): ByteBuffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private fun u16(b: ByteBuffer, at: Int) = b.getShort(at).toInt() and 0xFFFF
    private fun u8(b: ByteBuffer, at: Int) = b.get(at).toInt() and 0xFF

    class Pool(val strings: List<String>, val utf8: Boolean, val size: Int)

    fun pool(b: ByteBuffer, at: Int): Pool {
        assertEquals("string pool type", 0x0001, u16(b, at))
        assertEquals("string pool header", 28, u16(b, at + 2))
        val size = b.getInt(at + 4)
        assertEquals("pool size aligned", 0, size % 4)
        val count = b.getInt(at + 8)
        assertEquals("no styles", 0, b.getInt(at + 12))
        val utf8 = b.getInt(at + 16) and 0x100 != 0
        val stringsStart = b.getInt(at + 20)
        assertEquals(28 + 4 * count, stringsStart)
        val strings = (0 until count).map { i ->
            var p = at + stringsStart + b.getInt(at + 28 + 4 * i)
            if (utf8) {
                p += if (u8(b, p) and 0x80 != 0) 2 else 1
                var n = u8(b, p++)
                if (n and 0x80 != 0) n = (n and 0x7F shl 8) or u8(b, p++)
                val bytes = ByteArray(n) { b.get(p + it) }
                assertEquals("UTF-8 terminator", 0, u8(b, p + n))
                utf8(bytes)
            } else {
                var n = u16(b, p)
                p += 2
                if (n and 0x8000 != 0) { n = (n and 0x7FFF shl 16) or u16(b, p); p += 2 }
                val s = String(CharArray(n) { b.getChar(p + 2 * it) })
                assertEquals("UTF-16 terminator", 0, u16(b, p + 2 * n))
                s
            }
        }
        return Pool(strings, utf8, size)
    }

    /**
     * UTF-8 as string pools hold it: standard (4-byte sequences, as [StringPool] writes them) or modified (a surrogate
     * pair as two 3-byte sequences, as aapt2 writes them); the platform reads both.
     */
    private fun utf8(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size)
        var i = 0
        fun cont(k: Int) = bytes[i + k].toInt() and 0x3F
        while (i < bytes.size) {
            val c = bytes[i].toInt() and 0xFF
            when {
                c < 0x80 -> { out.append(c.toChar()); i += 1 }
                c < 0xE0 -> { out.append((c and 0x1F shl 6 or cont(1)).toChar()); i += 2 }
                c < 0xF0 -> { out.append((c and 0x0F shl 12 or (cont(1) shl 6) or cont(2)).toChar()); i += 3 }
                else -> { out.appendCodePoint(c and 0x07 shl 18 or (cont(1) shl 12) or (cont(2) shl 6) or cont(3)); i += 4 }
            }
        }
        return out.toString()
    }

    // ---- Binary XML ----

    class XAttr(val ns: String?, val name: String, val resId: Int, val raw: String?, val type: Int, val data: Int)
    class XElement(val name: String, val attrs: List<XAttr>, val children: MutableList<XElement> = ArrayList())
    class Xml(val pool: Pool, val resIds: List<Int>, val namespaces: List<Pair<String, String>>, val root: XElement)

    fun xml(bytes: ByteArray): Xml {
        val b = le(bytes)
        assertEquals(0x0003, u16(b, 0))
        assertEquals(8, u16(b, 2))
        assertEquals("xml size", bytes.size, b.getInt(4))
        val pool = pool(b, 8)
        var p = 8 + pool.size
        val resIds = ArrayList<Int>()
        val namespaces = ArrayList<Pair<String, String>>()
        val stack = ArrayList<XElement>()
        var root: XElement? = null
        var nsOpen = 0
        fun str(i: Int) = if (i == -1) null else pool.strings[i]
        while (p < bytes.size) {
            val type = u16(b, p)
            val header = u16(b, p + 2)
            val size = b.getInt(p + 4)
            assertTrue("chunk inside file", size >= 8 && p + size <= bytes.size)
            when (type) {
                0x0180 -> { assertEquals(8, header); for (q in p + 8 until p + size step 4) resIds += b.getInt(q) }
                0x0100 -> {
                    assertEquals(16, header); assertEquals(24, size)
                    namespaces += pool.strings[b.getInt(p + 16)] to pool.strings[b.getInt(p + 20)]
                    nsOpen++
                }
                0x0101 -> { assertEquals(24, size); nsOpen-- }
                0x0102 -> {
                    assertEquals(16, header)
                    assertEquals(-1, b.getInt(p + 12)) // comment
                    val name = pool.strings[b.getInt(p + 20)]
                    val attrStart = u16(b, p + 24)
                    val attrSize = u16(b, p + 26)
                    val count = u16(b, p + 28)
                    assertEquals(20, attrStart); assertEquals(20, attrSize)
                    assertEquals(16 + 20 + 20 * count, size)
                    val attrs = (0 until count).map { i ->
                        val a = p + 16 + attrStart + i * attrSize
                        val nameIndex = b.getInt(a + 4)
                        assertEquals("Res_value size", 8, u16(b, a + 12))
                        XAttr(str(b.getInt(a)), pool.strings[nameIndex], resIds.getOrElse(nameIndex) { 0 },
                            str(b.getInt(a + 8)), u8(b, a + 15), b.getInt(a + 16))
                    }
                    val e = XElement(name, attrs)
                    if (stack.isEmpty()) { assertTrue("one root", root == null); root = e } else stack.last().children += e
                    stack += e
                }
                0x0103 -> {
                    assertEquals(24, size)
                    assertEquals(stack.removeAt(stack.size - 1).name, pool.strings[b.getInt(p + 20)])
                }
                else -> throw AssertionError("unexpected chunk 0x%04x".format(type))
            }
            p += size
        }
        assertEquals(bytes.size, p)
        assertTrue("balanced", stack.isEmpty() && nsOpen == 0)
        return Xml(pool, resIds, namespaces, root!!)
    }

    // ---- resources.arsc ----

    class TType(val config: ByteArray, val entries: List<Pair<Int, Pair<Int, Int>>?>) // key index, (type, data)
    class TSpec(val id: Int, val typesCount: Int, val flags: List<Int>, val types: MutableList<TType> = ArrayList())
    class Table(val values: Pool, val packageId: Int, val packageName: String, val typeNames: Pool, val keys: Pool,
        val specs: Map<Int, TSpec>)

    fun table(bytes: ByteArray): Table {
        val b = le(bytes)
        assertEquals(0x0002, u16(b, 0))
        assertEquals(12, u16(b, 2))
        assertEquals(bytes.size, b.getInt(4))
        assertEquals(1, b.getInt(8))
        val values = pool(b, 12)
        val pkg = 12 + values.size
        assertEquals(0x0200, u16(b, pkg))
        assertEquals(288, u16(b, pkg + 2))
        assertEquals(bytes.size - pkg, b.getInt(pkg + 4))
        val id = b.getInt(pkg + 8)
        val name = String(CharArray(128) { b.getChar(pkg + 12 + 2 * it) }).substringBefore('\u0000')
        val typeStrings = b.getInt(pkg + 268)
        val keyStrings = b.getInt(pkg + 276)
        assertEquals(288, typeStrings)
        val typeNames = pool(b, pkg + typeStrings)
        assertEquals(typeStrings + typeNames.size, keyStrings)
        val keys = pool(b, pkg + keyStrings)
        var p = pkg + keyStrings + keys.size
        val specs = LinkedHashMap<Int, TSpec>()
        while (p < bytes.size) {
            val type = u16(b, p)
            val size = b.getInt(p + 4)
            when (type) {
                0x0202 -> {
                    assertEquals(16, u16(b, p + 2))
                    val tid = u8(b, p + 8)
                    val n = b.getInt(p + 12)
                    assertEquals(16 + 4 * n, size)
                    specs[tid] = TSpec(tid, u16(b, p + 10), (0 until n).map { b.getInt(p + 16 + 4 * it) })
                }
                0x0201 -> {
                    assertEquals(84, u16(b, p + 2))
                    val tid = u8(b, p + 8)
                    val spec = specs.getValue(tid) // a type chunk follows its spec
                    assertEquals("dense", 0, u8(b, p + 9))
                    val n = b.getInt(p + 12)
                    assertEquals(spec.flags.size, n)
                    val entriesStart = b.getInt(p + 16)
                    assertEquals(84 + 4 * n, entriesStart)
                    assertEquals("config size", 64, b.getInt(p + 20))
                    val config = bytes.copyOfRange(p + 20, p + 84)
                    val entries = (0 until n).map { i ->
                        val off = b.getInt(p + 84 + 4 * i)
                        if (off == -1) null else {
                            val e = p + entriesStart + off
                            assertTrue(e + 16 <= p + size)
                            assertEquals(8, u16(b, e)); assertEquals(0, u16(b, e + 2))
                            assertEquals(8, u16(b, e + 8))
                            b.getInt(e + 4) to (u8(b, e + 11) to b.getInt(e + 12))
                        }
                    }
                    spec.types += TType(config, entries)
                }
                else -> throw AssertionError("unexpected chunk 0x%04x".format(type))
            }
            p += size
        }
        assertEquals(bytes.size, p)
        for (s in specs.values) assertEquals("typesCount", s.types.size, s.typesCount)
        return Table(values, id, name, typeNames, keys, specs)
    }

    /** typeSpec flags by type id, read from any one-package table (aapt2's included). */
    fun specFlags(bytes: ByteArray): Map<Int, List<Int>> {
        val b = le(bytes)
        val pkg = 12 + b.getInt(12 + 4) // after the value pool
        assertEquals(0x0200, u16(b, pkg))
        val end = pkg + b.getInt(pkg + 4)
        var p = pkg + u16(b, pkg + 2)
        val out = LinkedHashMap<Int, List<Int>>()
        while (p < end) {
            if (u16(b, p) == 0x0202) out[u8(b, p + 8)] = (0 until b.getInt(p + 12)).map { b.getInt(p + 16 + 4 * it) }
            p += b.getInt(p + 4)
        }
        return out
    }

    /** `aapt2 dump resources` output as resource id → its lines (header and values). */
    fun dumpBlocks(dump: String): Map<Int, List<String>> {
        val out = LinkedHashMap<Int, MutableList<String>>()
        var current: MutableList<String>? = null
        for (line in dump.lines()) {
            val t = line.trimStart()
            when {
                t.startsWith("resource 0x") -> {
                    current = ArrayList<String>().also { out[t.substring(11, 19).toLong(16).toInt()] = it }
                    current += t // with flags such as PUBLIC or OVERLAYABLE
                }
                t.startsWith("type ") || t.startsWith("Package name=") || t.startsWith("Binary APK") -> current = null
                t.isNotEmpty() -> current?.add(line)
            }
        }
        return out
    }

    // ---- zip ----

    class ZipEntry(val name: String, val method: Int, val crc: Int, val compressed: Long, val size: Long,
        val headerOffset: Long, val dataOffset: Long)
    class Zip(val entries: List<ZipEntry>, val cdOffset: Long, val cdSize: Long, val eocdOffset: Long)

    fun zip(file: File): Zip = RandomAccessFile(file, "r").use { f ->
        val bytes = ByteArray(f.length().toInt()).also { f.readFully(it) }
        val b = le(bytes)
        val eocd = bytes.size - 22
        assertEquals("EOCD without comment", 0x06054b50, b.getInt(eocd))
        val count = u16(b, eocd + 10)
        val cdSize = b.getInt(eocd + 12).toLong()
        val cdOffset = b.getInt(eocd + 16).toLong()
        assertEquals(eocd.toLong(), cdOffset + cdSize)
        var p = cdOffset.toInt()
        val entries = (0 until count).map {
            assertEquals(0x02014b50, b.getInt(p))
            assertEquals("no data descriptor", 0, u16(b, p + 8) and 0x8)
            val nameLen = u16(b, p + 28)
            val extraLen = u16(b, p + 30)
            val commentLen = u16(b, p + 32)
            val name = String(bytes, p + 46, nameLen, Charsets.UTF_8)
            val local = b.getInt(p + 42).toLong()
            val l = local.toInt()
            assertEquals(0x04034b50, b.getInt(l))
            // The local header repeats method, CRC and sizes.
            assertEquals(u16(b, p + 10), u16(b, l + 8))
            assertEquals(b.getInt(p + 16), b.getInt(l + 14))
            assertEquals(b.getInt(p + 20), b.getInt(l + 18))
            assertEquals(b.getInt(p + 24), b.getInt(l + 22))
            val dataOffset = local + 30 + u16(b, l + 26) + u16(b, l + 28)
            val e = ZipEntry(name, u16(b, p + 10), b.getInt(p + 16), b.getInt(p + 20).toLong() and 0xFFFFFFFFL,
                b.getInt(p + 24).toLong() and 0xFFFFFFFFL, local, dataOffset)
            p += 46 + nameLen + extraLen + commentLen
            e
        }
        assertEquals((cdOffset + cdSize).toInt(), p)
        Zip(entries, cdOffset, cdSize, eocd.toLong())
    }
}
