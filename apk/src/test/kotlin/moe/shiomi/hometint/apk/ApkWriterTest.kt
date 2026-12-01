// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.Signature
import java.util.Random
import java.util.zip.CRC32
import java.util.zip.ZipFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ApkWriterTest {
    private val manifest = Manifests.iconPack(
        packageName = "com.example.zip", versionCode = 1, versionName = "1", minSdk = 31, targetSdk = 37,
        label = 0x7f040000, icon = 0x7f020000, hasCode = false,
    ).toByteArray()

    private fun content(): Map<String, ByteArray> {
        val r = Random(7)
        return linkedMapOf(
            "resources.arsc" to ByteArray(1001).also { r.nextBytes(it) },
            "res/xml/appfilter.xml" to "x".repeat(5000).toByteArray(),
            "res/drawable-nodpi/a.png" to TestPng.glyph(48),
            "res/drawable-nodpi/b.png" to ByteArray(3) { 1 }, // odd sizes shift the next header
            "assets/big.bin" to ByteArray(2_500_001).also { r.nextBytes(it) }, // three 1 MiB digest chunks
            "res/drawable-nodpi/c.png" to TestPng.glyph(13),
        )
    }

    private fun writeUnsigned(file: File, data: Map<String, ByteArray>, streamed: File) {
        ApkWriter(file, manifest).use { w ->
            for ((name, bytes) in data) {
                if (name == "assets/big.bin") w.add(name, streamed.also { it.writeBytes(bytes) }, compress = false)
                else w.add(name, bytes)
            }
            w.add("classes.dex", ByteArray(0x70)) // deflated by default
            w.finish()
        }
        streamed.delete()
    }

    @Test
    fun copiesEntriesAsStored() {
        // A source zip with deflated and stored entries (as the icon pack template has: dex stored, XML deflated).
        val source = File(testOut, "copy-source.apk")
        val data = content()
        ApkWriter(source, manifest).use { w ->
            data.forEach { (name, bytes) -> w.add(name, bytes) }
            w.add("classes.dex", ByteArray(4099) { (it * 7).toByte() }, compress = false)
            w.finish()
        }
        val out = File(testOut, "copy-out.apk")
        RawZip(source).use { z ->
            assertEquals(data.size + 2, z.entries.size)
            ApkWriter(out, manifest).use { w ->
                for (e in z.entries) if (e.name != ApkWriter.MANIFEST) w.copy(z, e)
                w.finish()
            }
            assertArrayEquals(data.getValue("res/xml/appfilter.xml"), z.bytes(z.entry("res/xml/appfilter.xml")!!))
        }
        ZipFile(source).use { src ->
            ZipFile(out).use { dst ->
                for (e in src.entries()) {
                    val copied = dst.getEntry(e.name)!!
                    assertEquals(e.name, e.method, copied.method)
                    assertEquals(e.name, e.crc, copied.crc)
                    assertArrayEquals(e.name, src.getInputStream(e).readBytes(), dst.getInputStream(copied).readBytes())
                }
            }
        }
        // Stored entries stay aligned in the copy.
        RawZip(out).use { z ->
            val dex = z.entry("classes.dex")!!
            assertEquals(ApkWriter.STORED, dex.method)
        }
        for (e in TestParse.zip(out).entries) if (e.method == ApkWriter.STORED) assertEquals("${e.name} aligned", 0L, e.dataOffset % 4)
    }

    @Test
    fun refusesMismatchedKeyAndBrokenEntries() {
        val unsigned = File(testOut, "mismatch.unsigned.apk")
        ApkWriter(unsigned, manifest).use { it.finish() }
        val signer = TestCert.ecKeyPair()
        val other = TestCert.selfSigned(TestCert.ecKeyPair())
        expectFailure { ApkWriter.sign(unsigned, File(testOut, "mismatch.apk"), signer.private, other) }
        ApkWriter(File(testOut, "broken.apk"), manifest).use { w ->
            try {
                w.add("x.bin", object : InputStream() {
                    override fun read(): Int = throw IOException("read failed")
                })
                fail()
            } catch (_: IOException) {
            }
            expectFailure { w.finish() }
        }
    }

    @Test
    fun zipLayout() {
        val data = content()
        val apk = File(testOut, "zip-layout.apk")
        writeUnsigned(apk, data, File(testOut, "zip-layout.big"))
        val zip = TestParse.zip(apk)
        assertEquals(ApkWriter.MANIFEST, zip.entries.first().name)
        assertEquals(listOf(ApkWriter.MANIFEST) + data.keys + "classes.dex", zip.entries.map { it.name })
        for (e in zip.entries) {
            val stored = e.method == ApkWriter.STORED
            assertEquals(e.name, e.name.endsWith(".png") || e.name.endsWith(".arsc") || e.name.endsWith(".bin"), stored)
            if (stored) {
                assertEquals("${e.name} aligned", 0L, e.dataOffset % 4)
                assertEquals(e.size, e.compressed)
            }
        }
        // The JDK reads it back with matching CRCs and contents.
        ZipFile(apk).use { z ->
            for ((name, bytes) in data) {
                val read = z.getInputStream(z.getEntry(name)).use { it.readBytes() }
                assertArrayEquals(name, bytes, read)
                val crc = CRC32().apply { update(bytes) }.value.toInt()
                assertEquals(crc, zip.entries.first { it.name == name }.crc)
            }
            assertArrayEquals(manifest, z.getInputStream(z.getEntry(ApkWriter.MANIFEST)).readBytes())
        }
        expectFailure { ApkWriter(File(testOut, "dup.apk"), manifest).use { it.add(ApkWriter.MANIFEST, ByteArray(1)) } }
        expectFailure { ApkWriter(File(testOut, "bad.apk"), manifest).use { it.add("../x", ByteArray(1)) } }
    }

    @Test
    fun signingBlockEc() = signingBlock(TestCert.ecKeyPair(), 0x0201, "SHA256withECDSA")

    @Test
    fun signingBlockRsa() = signingBlock(TestCert.rsaKeyPair(), 0x0103, "SHA256withRSA")

    private fun signingBlock(keys: java.security.KeyPair, algorithm: Int, jca: String) {
        val cert = TestCert.selfSigned(keys)
        val unsigned = File(testOut, "block-$algorithm.unsigned.apk")
        val signed = File(testOut, "block-$algorithm.apk")
        writeUnsigned(unsigned, content(), File(testOut, "block-$algorithm.big"))
        ApkWriter.sign(unsigned, signed, keys.private, cert)
        val u = TestParse.zip(unsigned)
        val s = TestParse.zip(signed)
        val bytes = signed.readBytes()
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        // Entries untouched; the block sits where the central directory was, which moved by its size.
        val blockStart = u.cdOffset.toInt()
        val blockSize = (s.cdOffset - u.cdOffset).toInt()
        assertArrayEquals(unsigned.readBytes().copyOf(blockStart), bytes.copyOf(blockStart))
        assertEquals(u.entries.map { it.dataOffset }, s.entries.map { it.dataOffset })
        assertEquals("APK Sig Block 42", String(bytes, blockStart + blockSize - 16, 16, Charsets.US_ASCII))
        val size1 = b.getLong(blockStart)
        val size2 = b.getLong(blockStart + blockSize - 24)
        assertEquals(size1, size2)
        assertEquals(blockSize - 8L, size1)

        // Pairs: v2 then v3.
        val pairs = LinkedHashMap<Int, ByteBuffer>()
        var p = blockStart + 8
        while (p < blockStart + blockSize - 24) {
            val len = b.getLong(p).toInt()
            val id = b.getInt(p + 8)
            pairs[id] = slice(b, p + 12, len - 4)
            p += 8 + len
        }
        assertEquals(blockStart + blockSize - 24, p)
        assertEquals(listOf(0x7109871a, 0xf05368c0.toInt()), pairs.keys.toList())

        val digest = expectedDigest(bytes, blockStart, blockSize, s)
        for ((id, value) in pairs) {
            val signers = lp(value)
            val signer = lp(signers)
            assertTrue("one signer", !signers.hasRemaining())
            val signedDataBuf = lp(signer)
            val signedData = ByteArray(signedDataBuf.remaining()).also { signedDataBuf.duplicate().get(it) }
            if (id != 0x7109871a) {
                assertEquals(28, signer.getInt()); assertEquals(Int.MAX_VALUE, signer.getInt())
            }
            val sigs = lp(signer)
            val sig = lp(sigs)
            assertEquals(algorithm, sig.getInt())
            val signature = bytesOf(lp(sig))
            val publicKey = bytesOf(lp(signer))
            assertArrayEquals(keys.public.encoded, publicKey)
            assertTrue("signature verifies", Signature.getInstance(jca).run {
                initVerify(keys.public); update(signedData); verify(signature)
            })
            // Signed data: digests, certificates, (v3: min/max sdk), attributes.
            val sd = ByteBuffer.wrap(signedData).order(ByteOrder.LITTLE_ENDIAN)
            val d = lp(lp(sd))
            assertEquals(algorithm, d.getInt())
            assertArrayEquals("content digest", digest, bytesOf(lp(d)))
            assertArrayEquals(cert.encoded, bytesOf(lp(lp(sd))))
            if (id == 0x7109871a) {
                val attr = lp(lp(sd))
                assertEquals(0xbeeff00d.toInt(), attr.getInt()) // stripping protection: also signed with v3
                assertEquals(3, attr.getInt())
            } else {
                assertEquals(28, sd.getInt()); assertEquals(Int.MAX_VALUE, sd.getInt())
                assertEquals(0, lp(sd).remaining())
            }
        }
        expectFailure { ApkWriter.sign(signed, File(testOut, "twice.apk"), keys.private, cert) }
    }

    /** The chunked SHA-256 over entries, central directory and an end record pointing at the signing block. */
    private fun expectedDigest(apk: ByteArray, blockStart: Int, blockSize: Int, zip: TestParse.Zip): ByteArray {
        val eocd = apk.copyOfRange(zip.eocdOffset.toInt(), apk.size)
        ByteBuffer.wrap(eocd).order(ByteOrder.LITTLE_ENDIAN).putInt(16, blockStart)
        val sections = listOf(
            apk.copyOf(blockStart),
            apk.copyOfRange(blockStart + blockSize, zip.eocdOffset.toInt()),
            eocd,
        )
        val chunks = ArrayList<ByteArray>()
        for (s in sections) {
            var i = 0
            while (i < s.size) {
                val n = minOf(1 shl 20, s.size - i)
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xa5.toByte())
                md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array())
                md.update(s, i, n)
                chunks += md.digest()
                i += n
            }
        }
        assertEquals(5, chunks.size) // 3 for the entries (2.5 MB), 1 central directory, 1 end record
        val md = MessageDigest.getInstance("SHA-256")
        md.update(0x5a.toByte())
        md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(chunks.size).array())
        chunks.forEach { md.update(it) }
        return md.digest()
    }

    private fun slice(b: ByteBuffer, at: Int, len: Int): ByteBuffer =
        b.duplicate().position(at).limit(at + len).slice().order(ByteOrder.LITTLE_ENDIAN)

    /** Reads a u32 length-prefixed value and advances [b] past it. */
    private fun lp(b: ByteBuffer): ByteBuffer {
        val len = b.getInt()
        assertTrue(len >= 0 && len <= b.remaining())
        val v = slice(b, b.position(), len)
        b.position(b.position() + len)
        return v
    }

    private fun bytesOf(b: ByteBuffer) = ByteArray(b.remaining()).also { b.duplicate().get(it) }

    private fun expectFailure(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        } catch (_: IllegalStateException) {
            return
        }
        fail("expected a failure")
    }
}
