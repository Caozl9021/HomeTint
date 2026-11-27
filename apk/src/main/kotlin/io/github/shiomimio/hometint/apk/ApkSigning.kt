// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.apk

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.spec.X509EncodedKeySpec

/**
 * APK Signature Scheme v2 and v3 (source.android.com/docs/security/features/apksigning/v2 and v3): the APK Signing
 * Block goes between the zip entries and the central directory, and the end record's central directory offset moves
 * by its size. Both schemes sign the same chunked SHA-256 digest of the entries, the central directory and the end
 * record (whose offset field, as the spec requires, then still holds the offset of the signing block).
 */
internal object ApkSigning {
    private const val CHUNK = 1 shl 20
    private const val V2_BLOCK_ID = 0x7109871a
    private const val V3_BLOCK_ID = 0xf05368c0.toInt()

    // v2 attribute that says the APK is also v3-signed, so stripping the v3 block fails verification (as apksigner).
    private const val STRIPPING_PROTECTION_ID = 0xbeeff00d.toInt()
    private const val V3_SCHEME = 3

    private const val V3_MIN_SDK = 28 // v3 exists since Android 9
    private const val V3_MAX_SDK = Int.MAX_VALUE
    private val MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

    private class Zip(val cdOffset: Long, val cdSize: Long, val eocdOffset: Long, val eocd: ByteArray)

    fun sign(unsigned: File, signed: File, key: PrivateKey, cert: X509Certificate, v3: Boolean) {
        val (algorithm, jca) = when (key.algorithm) {
            "EC" -> 0x0201 to "SHA256withECDSA" // SIGNATURE_ECDSA_WITH_SHA256
            "RSA" -> 0x0103 to "SHA256withRSA" // SIGNATURE_RSA_PKCS1_V1_5_WITH_SHA256
            else -> throw IllegalArgumentException("unsupported key algorithm ${key.algorithm}")
        }
        require(unsigned.absoluteFile != signed.absoluteFile) { "sign into another file" }
        val certificate = cert.encoded
        val publicKey = cert.publicKey.encoded // SubjectPublicKeyInfo
        // A software copy of the public key for the self-check, whichever provider holds the certificate's key.
        val verifyKey = KeyFactory.getInstance(key.algorithm).generatePublic(X509EncodedKeySpec(publicKey))

        FileChannel.open(unsigned.toPath(), READ).use { src ->
            val zip = findZip(src)
            val digest = contentDigest(src, zip)
            val digests = seq(LeBuffer().u32(algorithm).bytes(lp(digest)).toByteArray())
            val certificates = seq(certificate)

            fun sign(data: ByteArray): ByteArray {
                val s = Signature.getInstance(jca)
                s.initSign(key)
                s.update(data)
                val signature = s.sign()
                // A key that does not belong to the certificate would make an APK that no one can install.
                val check = Signature.getInstance(jca)
                check.initVerify(verifyKey)
                check.update(data)
                require(check.verify(signature)) { "the key does not match the certificate" }
                return signature
            }

            val v2Attributes = if (v3) seq(LeBuffer().u32(STRIPPING_PROTECTION_ID).u32(V3_SCHEME).toByteArray()) else seq()
            val v2Data = LeBuffer().bytes(digests).bytes(certificates).bytes(v2Attributes).toByteArray()
            val v2Signer = LeBuffer().bytes(lp(v2Data))
                .bytes(seq(LeBuffer().u32(algorithm).bytes(lp(sign(v2Data))).toByteArray()))
                .bytes(lp(publicKey)).toByteArray()
            val pairs = mutableListOf(V2_BLOCK_ID to seq(v2Signer))

            if (v3) {
                val v3Data = LeBuffer().bytes(digests).bytes(certificates).u32(V3_MIN_SDK).u32(V3_MAX_SDK)
                    .bytes(seq()).toByteArray() // no attributes (no key rotation)
                val v3Signer = LeBuffer().bytes(lp(v3Data)).u32(V3_MIN_SDK).u32(V3_MAX_SDK)
                    .bytes(seq(LeBuffer().u32(algorithm).bytes(lp(sign(v3Data))).toByteArray()))
                    .bytes(lp(publicKey)).toByteArray()
                pairs += V3_BLOCK_ID to seq(v3Signer)
            }

            val block = signingBlock(pairs)
            FileChannel.open(signed.toPath(), CREATE, TRUNCATE_EXISTING, WRITE).use { dst ->
                copy(src, 0, zip.cdOffset, dst)
                writeFully(dst, block)
                copy(src, zip.cdOffset, zip.cdSize, dst)
                val eocd = zip.eocd.copyOf()
                ByteBuffer.wrap(eocd).order(ByteOrder.LITTLE_ENDIAN).putInt(16, (zip.cdOffset + block.size).toInt())
                writeFully(dst, eocd)
            }
        }
    }

    /** Finds the end record (searching back over a possible comment) and checks the zip has no signing block yet. */
    private fun findZip(ch: FileChannel): Zip {
        val fileSize = ch.size()
        require(fileSize >= 22) { "not a zip" }
        val tailSize = minOf(fileSize, 22L + 0xFFFF).toInt()
        val tail = read(ch, fileSize - tailSize, tailSize)
        val t = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
        var at = tailSize - 22
        while (at >= 0) {
            if (t.getInt(at) == 0x06054b50 && (t.getShort(at + 20).toInt() and 0xFFFF) == tailSize - 22 - at) break
            at--
        }
        require(at >= 0) { "no zip end record" }
        val cdSize = t.getInt(at + 12).toLong() and 0xFFFF_FFFFL
        val cdOffset = t.getInt(at + 16).toLong() and 0xFFFF_FFFFL
        val eocdOffset = fileSize - tailSize + at
        require(cdOffset + cdSize == eocdOffset) { "the central directory does not end at the end record (zip64?)" }
        if (cdOffset >= 24) {
            val m = read(ch, cdOffset - 16, 16)
            require(!m.contentEquals(MAGIC)) { "already signed" }
        }
        return Zip(cdOffset, cdSize, eocdOffset, tail.copyOfRange(at, tailSize))
    }

    // Chunked SHA-256: each 1 MiB chunk is hashed as 0xa5 ‖ u32 length ‖ bytes, then 0x5a ‖ u32 count ‖ chunk hashes.
    private fun contentDigest(ch: FileChannel, zip: Zip): ByteArray {
        val chunkDigests = ArrayList<ByteArray>()
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteBuffer.allocate(CHUNK)
        val prefix = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
        fun section(start: Long, length: Long) {
            var p = start
            val end = start + length
            while (p < end) {
                val n = minOf(CHUNK.toLong(), end - p).toInt()
                buf.clear().limit(n)
                while (buf.hasRemaining()) {
                    val r = ch.read(buf, p + buf.position())
                    check(r >= 0) { "unexpected end of file" }
                }
                prefix.clear()
                prefix.put(0xa5.toByte()).putInt(n)
                md.update(prefix.array(), 0, 5)
                md.update(buf.array(), 0, n)
                chunkDigests += md.digest()
                p += n
            }
        }
        section(0, zip.cdOffset)
        section(zip.cdOffset, zip.cdSize)
        section(zip.eocdOffset, ch.size() - zip.eocdOffset)
        prefix.clear()
        prefix.put(0x5a.toByte()).putInt(chunkDigests.size)
        md.update(prefix.array(), 0, 5)
        chunkDigests.forEach { md.update(it) }
        return md.digest()
    }

    // u64 size ‖ (u64 length ‖ u32 id ‖ value)* ‖ u64 size ‖ magic; size counts everything after the first field.
    private fun signingBlock(pairs: List<Pair<Int, ByteArray>>): ByteArray {
        val body = LeBuffer()
        for ((id, value) in pairs) body.u64(4L + value.size).u32(id).bytes(value)
        val size = body.size + 8L + MAGIC.size
        return LeBuffer(body.size + 32).u64(size).buffer(body).u64(size).bytes(MAGIC).toByteArray()
    }

    /** u32 length ‖ bytes. */
    private fun lp(b: ByteArray): ByteArray = LeBuffer(b.size + 4).u32(b.size).bytes(b).toByteArray()

    /** A length-prefixed sequence of length-prefixed items. */
    private fun seq(vararg items: ByteArray): ByteArray {
        val inner = LeBuffer()
        for (i in items) inner.bytes(lp(i))
        return lp(inner.toByteArray())
    }

    private fun read(ch: FileChannel, at: Long, len: Int): ByteArray {
        val b = ByteBuffer.allocate(len)
        while (b.hasRemaining()) check(ch.read(b, at + b.position()) >= 0) { "unexpected end of file" }
        return b.array()
    }

    private fun copy(src: FileChannel, at: Long, len: Long, dst: FileChannel) {
        var done = 0L
        while (done < len) {
            val n = src.transferTo(at + done, len - done, dst)
            check(n > 0) { "copy failed" }
            done += n
        }
    }

    private fun writeFully(dst: FileChannel, bytes: ByteArray) {
        val b = ByteBuffer.wrap(bytes)
        while (b.hasRemaining()) dst.write(b)
    }
}
