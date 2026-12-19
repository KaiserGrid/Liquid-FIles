package com.example.data.wireless

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * Generates an ephemeral in-memory self-signed X.509 v3 RSA certificate and TLS SSLContext
 * using only standard Android JCA APIs (no external crypto dependencies required).
 */
object SelfSignedCertFactory {

    fun createServerSslContext(commonName: String): SSLContext {
        val keyPairGen = KeyPairGenerator.getInstance("RSA")
        keyPairGen.initialize(2048, SecureRandom())
        val keyPair = keyPairGen.generateKeyPair()

        val now = Date()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val notBefore = cal.time
        cal.add(Calendar.YEAR, 1)
        val notAfter = cal.time

        val serial = BigInteger(64, SecureRandom()).abs().max(BigInteger.ONE)

        val tbsBytes = buildTbsCertificate(
            serial = serial,
            commonName = commonName,
            notBefore = notBefore,
            notAfter = notAfter,
            spkiBytes = keyPair.public.encoded
        )

        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(keyPair.private)
        sig.update(tbsBytes)
        val signatureBytes = sig.sign()

        val certDer = derSequence(
            tbsBytes,
            sha256WithRsaAlgorithmIdentifier(),
            derBitString(signatureBytes)
        )

        val certFactory = CertificateFactory.getInstance("X.509")
        val x509Cert = certFactory.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate

        val password = "liquidfiles-local-tls".toCharArray()
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setKeyEntry("liquid-wireless", keyPair.private, password, arrayOf(x509Cert))
        }

        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, password)
        }

        return SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, SecureRandom())
        }
    }

    private fun buildTbsCertificate(
        serial: BigInteger,
        commonName: String,
        notBefore: Date,
        notAfter: Date,
        spkiBytes: ByteArray
    ): ByteArray {
        val version = derContextSpecific(0, derInteger(BigInteger.valueOf(2))) // v3
        val serialDer = derInteger(serial)
        val sigAlg = sha256WithRsaAlgorithmIdentifier()
        val dn = buildCommonNameDn(commonName)
        val validity = derSequence(derUtcTime(notBefore), derUtcTime(notAfter))
        val basicConstraints = derSequence(
            derOid(intArrayOf(2, 5, 29, 19)),
            derBoolean(true),
            derOctetString(derSequence(derBoolean(true)))
        )
        val extensions = derContextSpecific(3, derSequence(basicConstraints))

        return derSequence(
            version,
            serialDer,
            sigAlg,
            dn, // issuer
            validity,
            dn, // subject
            spkiBytes,
            extensions
        )
    }

    private fun sha256WithRsaAlgorithmIdentifier(): ByteArray {
        // OID 1.2.840.113549.1.1.11 (sha256WithRSAEncryption) + NULL
        return derSequence(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)),
            byteArrayOf(0x05, 0x00)
        )
    }

    private fun buildCommonNameDn(cn: String): ByteArray {
        val safeCn = cn.take(64).ifBlank { "LiquidFiles" }
        val rdnAttr = derSequence(
            derOid(intArrayOf(2, 5, 4, 3)),
            derUtf8String(safeCn)
        )
        return derSequence(derSet(rdnAttr))
    }

    private fun derSequence(vararg items: ByteArray): ByteArray = wrap(0x30, concat(*items))
    private fun derSet(vararg items: ByteArray): ByteArray = wrap(0x31, concat(*items))
    private fun derOctetString(data: ByteArray): ByteArray = wrap(0x04, data)
    private fun derUtf8String(text: String): ByteArray = wrap(0x0C, text.toByteArray(Charsets.UTF_8))
    private fun derBoolean(value: Boolean): ByteArray = byteArrayOf(0x01, 0x01, if (value) 0xFF.toByte() else 0x00)
    private fun derInteger(value: BigInteger): ByteArray = wrap(0x02, value.toByteArray())
    private fun derContextSpecific(tag: Int, data: ByteArray): ByteArray = wrap(0xA0 or tag, data)

    private fun derBitString(bytes: ByteArray): ByteArray {
        val content = ByteArray(bytes.size + 1)
        content[0] = 0x00
        System.arraycopy(bytes, 0, content, 1, bytes.size)
        return wrap(0x03, content)
    }

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return wrap(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derOid(parts: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            writeBase128(out, parts[i])
        }
        return wrap(0x06, out.toByteArray())
    }

    private fun writeBase128(out: ByteArrayOutputStream, value: Int) {
        var v = value
        val stack = IntArray(5)
        var count = 0
        do {
            stack[count++] = v and 0x7F
            v = v ushr 7
        } while (v > 0)
        for (i in count - 1 downTo 0) {
            val b = if (i > 0) stack[i] or 0x80 else stack[i]
            out.write(b)
        }
    }

    private fun wrap(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        writeLength(out, content.size)
        out.write(content)
        return out.toByteArray()
    }

    private fun writeLength(out: ByteArrayOutputStream, length: Int) {
        if (length < 128) {
            out.write(length)
        } else {
            val bytes = mutableListOf<Int>()
            var n = length
            while (n > 0) {
                bytes.add(n and 0xFF)
                n = n ushr 8
            }
            out.write(0x80 or bytes.size)
            for (i in bytes.size - 1 downTo 0) {
                out.write(bytes[i])
            }
        }
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        arrays.forEach { out.write(it) }
        return out.toByteArray()
    }
}
