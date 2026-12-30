package com.controltv.core

import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/** La identidad de este celular ante los televisores: una llave RSA y su certificado autofirmado. */
class Identity private constructor(val privateKey: PrivateKey, val certificate: X509Certificate) {
    val publicKey get() = certificate.publicKey as RSAPublicKey

    /** Firma el reto de ADB: el "token" ya es un resumen SHA-1, no se vuelve a resumir. */
    fun signAdbToken(token: ByteArray): ByteArray = Signature.getInstance("NONEwithRSA").run {
        initSign(privateKey)
        update(SHA1_PREFIX + token)
        sign()
    }

    /** La llave pública en el formato propio de ADB. */
    fun adbPublicKey(label: String): String {
        val n = publicKey.modulus
        val word = BigInteger.ONE.shiftLeft(32)
        val buffer = ByteBuffer.allocate(12 + 2 * KEY_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(KEY_BYTES / 4)
        buffer.putInt(n.mod(word).modInverse(word).negate().mod(word).toInt())
        buffer.put(littleEndian(n))
        buffer.put(littleEndian(BigInteger.ONE.shiftLeft(KEY_BYTES * 16).mod(n)))
        buffer.putInt(publicKey.publicExponent.toInt())
        return Base64.getEncoder().encodeToString(buffer.array()) + " " + label
    }

    companion object {
        private const val KEY_BYTES = 256
        private val SHA1_PREFIX = hex("3021300906052b0e03021a05000414")

        fun loadOrCreate(folder: File): Identity {
            folder.mkdirs()
            val keyFile = File(folder, "identity.key")
            val certFile = File(folder, "identity.crt")
            if (keyFile.exists() && certFile.exists()) {
                runCatching { read(keyFile.readBytes(), certFile.readBytes()) }.getOrNull()?.let { return it }
            }
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(KEY_BYTES * 8) }.generateKeyPair()
            val cert = selfSigned(pair.private, pair.public.encoded)
            keyFile.writeBytes(pair.private.encoded)
            certFile.writeBytes(cert)
            return read(pair.private.encoded, cert)
        }

        private fun read(key: ByteArray, cert: ByteArray) = Identity(
            KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key)),
            CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(cert)) as X509Certificate,
        )

        private fun littleEndian(value: BigInteger): ByteArray {
            val big = value.unsigned()
            return ByteArray(KEY_BYTES) { i -> if (i < big.size) big[big.size - 1 - i] else 0 }
        }

        private fun der(tag: Int, vararg parts: ByteArray): ByteArray {
            val body = Wire.message(*parts)
            val size = when {
                body.size < 0x80 -> byteArrayOf(body.size.toByte())
                body.size < 0x100 -> byteArrayOf(0x81.toByte(), body.size.toByte())
                else -> byteArrayOf(0x82.toByte(), (body.size shr 8).toByte(), body.size.toByte())
            }
            return byteArrayOf(tag.toByte()) + size + body
        }

        private fun selfSigned(key: PrivateKey, publicKeyInfo: ByteArray): ByteArray {
            val sha256Rsa = der(0x30, hex("06092a864886f70d01010b"), hex("0500"))
            // Nombre único por celular: con uno compartido, el TV reemplaza un celular por otro al vincularlo.
            val owner = "Control TV " + BigInteger(48, SecureRandom()).toString(16)
            val name = der(0x30, der(0x31, der(0x30, hex("0603550403"), der(0x0c, owner.toByteArray()))))
            val validity = der(0x30, der(0x17, "200101000000Z".toByteArray()), der(0x17, "491231235959Z".toByteArray()))
            val serial = der(0x02, BigInteger(63, SecureRandom()).add(BigInteger.ONE).toByteArray())
            val body = der(0x30, der(0xa0, der(0x02, byteArrayOf(2))), serial, sha256Rsa, name, validity, name, publicKeyInfo)
            val signature = Signature.getInstance("SHA256withRSA").run { initSign(key); update(body); sign() }
            return der(0x30, body, sha256Rsa, der(0x03, byteArrayOf(0), signature))
        }
    }
}

internal fun hex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

internal fun BigInteger.unsigned(): ByteArray =
    toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
