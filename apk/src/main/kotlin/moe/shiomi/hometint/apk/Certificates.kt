// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * A self-signed X.509 v3 certificate for an APK signing key (the platform only reads its public key; stores want it
 * valid for long), written in DER by hand: Android has no public API for this outside its keystore, whose keys can't
 * be exported. Only what is needed: version 3, serial, issuer = subject (one common name), validity, the key.
 */
object Certificates {
    private const val SEQUENCE = 0x30
    private const val SET = 0x31
    private const val INTEGER = 0x02
    private const val BIT_STRING = 0x03
    private const val NULL = 0x05
    private const val OID = 0x06
    private const val UTF8 = 0x0C
    private const val UTC_TIME = 0x17
    private const val GENERALIZED_TIME = 0x18

    /** Signs [keys]' public key with its private key: [commonName] as subject and issuer, valid from [from] to [until]. */
    fun selfSigned(keys: KeyPair, commonName: String, from: Date, until: Date, serial: BigInteger): X509Certificate {
        require(serial.signum() > 0) { "serial must be positive" }
        val (sigOid, jca, nullParams) = when (keys.private.algorithm) {
            "EC" -> Triple(intArrayOf(1, 2, 840, 10045, 4, 3, 2), "SHA256withECDSA", false) // ecdsa-with-SHA256
            "RSA" -> Triple(intArrayOf(1, 2, 840, 113549, 1, 1, 11), "SHA256withRSA", true) // sha256WithRSAEncryption
            else -> throw IllegalArgumentException("unsupported key algorithm ${keys.private.algorithm}")
        }
        val algorithm = tlv(SEQUENCE, oid(sigOid) + if (nullParams) tlv(NULL, ByteArray(0)) else ByteArray(0))
        val name = tlv(SEQUENCE, tlv(SET, tlv(SEQUENCE, oid(intArrayOf(2, 5, 4, 3)) + tlv(UTF8, commonName.toByteArray(Charsets.UTF_8)))))
        val tbs = tlv(
            SEQUENCE,
            tlv(0xA0, tlv(INTEGER, byteArrayOf(2))) + // [0] version: v3
                tlv(INTEGER, serial.toByteArray()) +
                algorithm +
                name +
                tlv(SEQUENCE, time(from) + time(until)) +
                name +
                keys.public.encoded, // SubjectPublicKeyInfo, as the key encodes itself
        )
        val signature = Signature.getInstance(jca).run {
            initSign(keys.private)
            update(tbs)
            sign()
        }
        val der = tlv(SEQUENCE, tbs + algorithm + tlv(BIT_STRING, byteArrayOf(0) + signature))
        return CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
    }

    /** UTCTime up to 2049, GeneralizedTime from 2050 (RFC 5280 4.1.2.5). */
    private fun time(d: Date): ByteArray {
        val utc = TimeZone.getTimeZone("UTC")
        val year = SimpleDateFormat("yyyy", Locale.ROOT).apply { timeZone = utc }.format(d).toInt()
        return if (year < 2050) tlv(UTC_TIME, SimpleDateFormat("yyMMddHHmmss'Z'", Locale.ROOT).apply { timeZone = utc }.format(d).toByteArray())
        else tlv(GENERALIZED_TIME, SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.ROOT).apply { timeZone = utc }.format(d).toByteArray())
    }

    private fun oid(parts: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (p in parts.drop(2)) {
            val bytes = ArrayList<Int>()
            var v = p
            bytes.add(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                bytes.add(0x80 or (v and 0x7F))
                v = v ushr 7
            }
            bytes.reversed().forEach(out::write)
        }
        return tlv(OID, out.toByteArray())
    }

    private fun tlv(tag: Int, value: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val n = value.size
        when {
            n < 0x80 -> out.write(n)
            n < 0x100 -> { out.write(0x81); out.write(n) }
            n < 0x10000 -> { out.write(0x82); out.write(n ushr 8); out.write(n and 0xFF) }
            else -> { out.write(0x83); out.write(n ushr 16); out.write((n ushr 8) and 0xFF); out.write(n and 0xFF) }
        }
        out.write(value)
        return out.toByteArray()
    }
}
