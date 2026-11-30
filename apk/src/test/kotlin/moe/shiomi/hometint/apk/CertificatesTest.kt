// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.apk

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Self-signed certificates the JDK's own parser reads back and verifies, and that a PKCS #12 file carries. */
class CertificatesTest {
    private fun date(year: Int): Date = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(year, 0, 1) }.time

    @Test
    fun ecAndRsaCertificatesVerify() {
        for ((alg, init) in listOf<Pair<String, KeyPairGenerator.() -> Unit>>(
            "EC" to { initialize(ECGenParameterSpec("secp256r1")) },
            "RSA" to { initialize(2048) },
        )) {
            val keys = KeyPairGenerator.getInstance(alg).apply(init).generateKeyPair()
            val cert = Certificates.selfSigned(keys, "汐見未央 icons", date(2026), date(2056), BigInteger.valueOf(12345))
            cert.verify(keys.public)
            cert.checkValidity(date(2040))
            assertEquals(3, cert.version)
            assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
            assertTrue(cert.subjectX500Principal.getName("RFC2253"), cert.subjectX500Principal.getName("RFC2253").contains("icons"))
            assertEquals(keys.public, cert.publicKey)
            assertEquals(BigInteger.valueOf(12345), cert.serialNumber)
            // (2056 needs GeneralizedTime: read back as written.)
            assertEquals(date(2056), cert.notAfter)
        }
    }

    @Test
    fun aPkcs12FileCarriesKeyAndCertificate() {
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val cert = Certificates.selfSigned(keys, "Mio", date(2026), date(2060), BigInteger.ONE)
        val password = "correct horse".toCharArray()
        val bytes = ByteArrayOutputStream().also { out ->
            KeyStore.getInstance("PKCS12").apply {
                load(null, null)
                setKeyEntry("key", keys.private, password, arrayOf(cert))
            }.store(out, password)
        }.toByteArray()
        val back = KeyStore.getInstance("PKCS12").apply { load(ByteArrayInputStream(bytes), password) }
        assertEquals(keys.private, back.getKey("key", password) as PrivateKey)
        assertEquals(cert, back.getCertificate("key") as X509Certificate)
    }
}
