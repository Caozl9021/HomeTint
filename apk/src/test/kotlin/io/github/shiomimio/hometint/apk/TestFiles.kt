// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.apk

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.concurrent.thread

/** A minimal RGBA PNG encoder (8 bits per channel, no filtering). [argb] gives each pixel. */
object TestPng {
    fun encode(width: Int, height: Int, argb: (x: Int, y: Int) -> Int): ByteArray {
        val raw = ByteArrayOutputStream()
        for (y in 0 until height) {
            raw.write(0) // filter type None
            for (x in 0 until width) {
                val c = argb(x, y)
                raw.write(c ushr 16 and 0xFF)
                raw.write(c ushr 8 and 0xFF)
                raw.write(c and 0xFF)
                raw.write(c ushr 24 and 0xFF)
            }
        }
        val z = ByteArrayOutputStream()
        DeflaterOutputStream(z, Deflater(9)).use { it.write(raw.toByteArray()) }
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        d.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        val ihdr = ByteArrayOutputStream().also {
            DataOutputStream(it).apply { writeInt(width); writeInt(height); write(byteArrayOf(8, 6, 0, 0, 0)) }
        }
        chunk(d, "IHDR", ihdr.toByteArray())
        chunk(d, "IDAT", z.toByteArray())
        chunk(d, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun chunk(d: DataOutputStream, type: String, data: ByteArray) {
        val t = type.toByteArray(Charsets.US_ASCII)
        d.writeInt(data.size)
        d.write(t)
        d.write(data)
        val crc = CRC32()
        crc.update(t)
        crc.update(data)
        d.writeInt(crc.value.toInt())
    }

    /** A white glyph on transparent: a filled circle. */
    fun glyph(size: Int): ByteArray = encode(size, size) { x, y ->
        val dx = x - size / 2.0 + 0.5
        val dy = y - size / 2.0 + 0.5
        if (dx * dx + dy * dy <= (size * 0.3) * (size * 0.3)) 0xFFFFFFFF.toInt() else 0
    }
}

/** A minimal DER writer for self-signed X.509 certificates (the JDK has no public certificate builder). */
object TestCert {
    private fun tlv(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val n = content.size
        when {
            n < 0x80 -> out.write(n)
            n < 0x100 -> { out.write(0x81); out.write(n) }
            n < 0x10000 -> { out.write(0x82); out.write(n ushr 8); out.write(n and 0xFF) }
            else -> { out.write(0x83); out.write(n ushr 16); out.write(n ushr 8 and 0xFF); out.write(n and 0xFF) }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun cat(vararg parts: ByteArray) = ByteArrayOutputStream().also { o -> parts.forEach { o.write(it) } }.toByteArray()
    private fun seq(vararg items: ByteArray) = tlv(0x30, cat(*items))
    private fun set(vararg items: ByteArray) = tlv(0x31, cat(*items))
    private fun int(v: BigInteger) = tlv(0x02, v.toByteArray())
    private fun ascii(tag: Int, s: String) = tlv(tag, s.toByteArray(Charsets.US_ASCII))

    private fun oid(dotted: String): ByteArray {
        val arcs = dotted.split('.').map { it.toLong() }
        val out = ByteArrayOutputStream()
        out.write((arcs[0] * 40 + arcs[1]).toInt())
        for (a in arcs.drop(2)) {
            val groups = ArrayList<Int>()
            var v = a
            do { groups += (v and 0x7F).toInt(); v = v ushr 7 } while (v != 0L)
            for (i in groups.indices.reversed()) out.write(groups[i] or if (i > 0) 0x80 else 0)
        }
        return tlv(0x06, out.toByteArray())
    }

    fun ecKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    fun rsaKeyPair(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    fun selfSigned(keys: KeyPair, commonName: String = "HomeTint test"): X509Certificate {
        val ec = keys.private.algorithm == "EC"
        val algorithm = if (ec) seq(oid("1.2.840.10045.4.3.2")) else seq(oid("1.2.840.113549.1.1.11"), byteArrayOf(5, 0))
        val name = seq(set(seq(oid("2.5.4.3"), tlv(0x0C, commonName.toByteArray(Charsets.UTF_8)))))
        val tbs = seq(
            tlv(0xA0, int(BigInteger.valueOf(2))), // [0] version v3
            int(BigInteger(63, java.util.Random(1)).add(BigInteger.ONE)),
            algorithm,
            name,
            seq(ascii(0x17, "260101000000Z"), ascii(0x18, "20991231235959Z")), // UTCTime, GeneralizedTime (≥ 2050)
            name,
            keys.public.encoded,
        )
        val s = Signature.getInstance(if (ec) "SHA256withECDSA" else "SHA256withRSA")
        s.initSign(keys.private)
        s.update(tbs)
        val der = seq(tbs, algorithm, tlv(0x03, cat(byteArrayOf(0), s.sign())))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
    }
}

/** The Android SDK tools the tests check against, when they are installed. */
object Sdk {
    val dir: File? = listOfNotNull(
        System.getProperty("android.sdk"), System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"),
        System.getProperty("user.home") + "\\AppData\\Local\\Android\\Sdk",
    ).map(::File).firstOrNull { it.isDirectory }

    private val windows = System.getProperty("os.name").startsWith("Windows")

    private val buildTools: File? = dir?.resolve("build-tools")?.let { bt ->
        bt.resolve("37.0.0").takeIf { it.isDirectory } ?: bt.listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.name }
    }

    val androidJar: File? = dir?.resolve("platforms")?.let { p ->
        p.resolve("android-37.2/android.jar").takeIf { it.isFile }
            ?: p.listFiles()?.map { it.resolve("android.jar") }?.filter { it.isFile }?.maxByOrNull { it.parentFile.name }
    }

    val aapt2: File? = buildTools?.resolve(if (windows) "aapt2.exe" else "aapt2")?.takeIf { it.isFile }
    val apksigner: File? = buildTools?.resolve(if (windows) "apksigner.bat" else "apksigner")?.takeIf { it.isFile }
    val zipalign: File? = buildTools?.resolve(if (windows) "zipalign.exe" else "zipalign")?.takeIf { it.isFile }

    class Result(val exit: Int, val output: String)

    /** Runs [command] in [dir] (relative file names avoid quoting trouble with cmd.exe), with a timeout. */
    fun run(dir: File, vararg command: String, timeoutSeconds: Long = 180): Result {
        val cmd = if (windows && command[0].endsWith(".bat")) listOf("cmd", "/c") + command else command.toList()
        val pb = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true)
        pb.environment()["JAVA_HOME"] = System.getProperty("java.home") // apksigner runs on the test's JDK
        val p = pb.start()
        val out = ByteArrayOutputStream()
        val reader = thread { p.inputStream.use { it.copyTo(out) } }
        if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            throw AssertionError("timed out: $cmd")
        }
        reader.join()
        return Result(p.exitValue(), out.toString(Charsets.UTF_8))
    }
}

/** Test output directory (apk/build/test-out). */
val testOut: File = File(System.getProperty("apk.testOut") ?: "build/test-out").also { it.mkdirs() }
