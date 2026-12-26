/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.extensions

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.UnrecoverableKeyException
import java.security.cert.CertificateFactory
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/** What a script asked for can't be done. The message is for its author, so it isn't translated. */
internal class ExtensionDataException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Cryptography and compression for scripts: the page they run in has nothing of that. It knows of no format or scheme. */
internal object ExtensionToolkit {
    /** The most that goes to a script or comes from it at once. */
    const val MAX_BYTES = 16 * 1024 * 1024

    private const val AES_BLOCK = 16
    private const val MAX_RSA_KEY_BYTES = 16 * 1024

    /** A calculation can't be stopped, so its time has to have an end. */
    private const val MAX_RSA_BITS = 8192

    /** What PKCS#1 v1.5 needs at least. */
    private const val PKCS1_PADDING = 11
    private val RSA_KEY_BITS = listOf(1024, 2048, 4096)
    private const val MAX_CERTIFICATE_BYTES = 64 * 1024
    private const val MAX_RANDOM_BYTES = 1024
    private const val WRONG_AES_LENGTH = "the length of the data has to be a multiple of $AES_BLOCK"

    private const val MAX_PKCS12_BYTES = 1024 * 1024
    private const val PKCS12_TIMEOUT = 10_000L
    private const val NO_PKCS12 = "this is not a PKCS#12 file, or it is damaged"
    private const val PKCS12_TOO_SLOW = "the PKCS#12 file takes too long to open"

    /** One that was given up may still be calculating, and there must not be more of them. */
    private val pkcs12Turn = Semaphore(1)

    /** The version of a PKCS#8 key, and the id of RSA. */
    private val PKCS8_START = byteArrayOf(2, 1, 0, 0x30, 13, 6, 9, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 13, 1, 1, 1, 5, 0)

    fun digest(algorithm: String, data: ByteArray): ByteArray {
        val name = when (algorithm) {
            "md5" -> "MD5"
            "sha1" -> "SHA-1"
            "sha256" -> "SHA-256"
            else -> throw ExtensionDataException("there is no digest \"${algorithm.take(50)}\"")
        }
        return MessageDigest.getInstance(name).digest(data)
    }

    /** @param iv is all zero if it is null. */
    fun aesCbcDecrypt(key: ByteArray, data: ByteArray, iv: ByteArray?, padding: String): ByteArray {
        val cipher = aesCbc(Cipher.DECRYPT_MODE, key, iv, padding)
        if (data.size % AES_BLOCK != 0) throw ExtensionDataException(WRONG_AES_LENGTH)
        if (data.isEmpty()) {
            if (padding == "none") return data
            throw ExtensionDataException("the padding is wrong")
        }
        return try {
            cipher.doFinal(data)
        } catch (e: GeneralSecurityException) {
            throw ExtensionDataException("the padding is wrong", e)
        }
    }

    /** As [aesCbcDecrypt], the other way round. */
    fun aesCbcEncrypt(key: ByteArray, data: ByteArray, iv: ByteArray?, padding: String): ByteArray {
        val cipher = aesCbc(Cipher.ENCRYPT_MODE, key, iv, padding)
        if (padding == "none" && data.size % AES_BLOCK != 0) throw ExtensionDataException(WRONG_AES_LENGTH)
        return cipher.doFinal(data)
    }

    private fun aesCbc(mode: Int, key: ByteArray, iv: ByteArray?, padding: String): Cipher {
        if (key.size != 16 && key.size != 24 && key.size != 32) throw ExtensionDataException("the key has to have 16, 24 or 32 bytes")
        if (iv != null && iv.size != AES_BLOCK) throw ExtensionDataException("iv has to have $AES_BLOCK bytes")
        val name = when (padding) {
            "none" -> "NoPadding"
            "pkcs5" -> "PKCS5Padding"
            else -> throw ExtensionDataException("there is no padding \"${padding.take(50)}\"")
        }
        return Cipher.getInstance("AES/CBC/$name").apply { init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv ?: ByteArray(AES_BLOCK))) }
    }

    /** @param privateKey as PKCS#8 or as PKCS#1, both in DER. */
    fun rsaDecrypt(privateKey: ByteArray, data: ByteArray): ByteArray {
        val key = privateKeyOf(privateKey)
        if (data.size > MAX_RSA_BITS / 8) throw ExtensionDataException("there is too much data")
        return calculate("this key can't decrypt the data") {
            Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                init(Cipher.DECRYPT_MODE, key)
                doFinal(data)
            }
        }
    }

    /**
     * Only the calculation with the private key, which looks at no padding and leaves it to the script.
     *
     * @param data has the length of the modulus.
     * @return as many bytes, with zeroes at the start if the number is smaller.
     */
    fun rsaDecryptRaw(privateKey: ByteArray, data: ByteArray): ByteArray {
        val key = privateKeyOf(privateKey)
        val size = (key.modulus.bitLength() + 7) / 8
        if (data.size != size) throw ExtensionDataException("the data has to have $size bytes, as the modulus of the key")
        if (BigInteger(1, data) >= key.modulus) throw ExtensionDataException("the data is a bigger number than the modulus of the key")
        val result = calculate("this key can't be used with the data") {
            Cipher.getInstance("RSA/ECB/NoPadding").run {
                init(Cipher.DECRYPT_MODE, key)
                doFinal(data)
            }
        }
        // Not all versions of Android keep the zeroes
        return ByteArray(size - result.size) + result
    }

    /** @param publicKey an X.509 certificate, or only the key as it is in one (SubjectPublicKeyInfo), both in DER. */
    fun rsaEncrypt(publicKey: ByteArray, data: ByteArray): ByteArray {
        val key = readPublicRsaKey(publicKey) ?: throw ExtensionDataException("this is neither a public RSA key nor a certificate with one")
        if (key.modulus.bitLength() > MAX_RSA_BITS || key.publicExponent.bitLength() > MAX_RSA_BITS) throw ExtensionDataException("the key is too long")
        val limit = (key.modulus.bitLength() + 7) / 8 - PKCS1_PADDING
        if (data.size > limit) throw ExtensionDataException("this key can only encrypt up to $limit bytes")
        return calculate("this key can't encrypt the data") {
            Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                init(Cipher.ENCRYPT_MODE, key)
                doFinal(data)
            }
        }
    }

    /** With the padding of PKCS#1 v1.5, which names the digest. @param privateKey as in [rsaDecrypt]. */
    fun rsaSign(privateKey: ByteArray, data: ByteArray, digest: String): ByteArray {
        val name = when (digest) {
            "sha1" -> "SHA1withRSA"
            "sha256" -> "SHA256withRSA"
            else -> throw ExtensionDataException("there is no signature with \"${digest.take(50)}\"")
        }
        val key = privateKeyOf(privateKey)
        return calculate("this key can't sign the data") {
            Signature.getInstance(name).run {
                initSign(key)
                update(data)
                sign()
            }
        }
    }

    /** It can take many seconds and can't be stopped. */
    fun generateRsaKey(bits: Int): KeyPair {
        if (bits !in RSA_KEY_BITS) throw ExtensionDataException("a key can have ${RSA_KEY_BITS.joinToString()} bits")
        return calculate("the key can't be made") { KeyPairGenerator.getInstance("RSA").apply { initialize(bits) }.generateKeyPair() }
    }

    fun random(count: Long): ByteArray {
        if (count !in 0..MAX_RANDOM_BYTES) throw ExtensionDataException("there can be 0 to $MAX_RANDOM_BYTES random bytes at once")
        return ByteArray(count.toInt()).also(SecureRandom()::nextBytes)
    }

    /** @property privateKey as PKCS#8. @property certificate as X.509. Both are in DER. */
    class KeyWithCertificate(val privateKey: ByteArray, val certificate: ByteArray)

    /**
     * Opens a file of PKCS#12.
     *
     * @return the first private key with its certificate, or null if the password is wrong.
     */
    fun openPkcs12(data: ByteArray, password: String): KeyWithCertificate? {
        if (data.size > MAX_PKCS12_BYTES) throw ExtensionDataException("the data can't have more than ${MAX_PKCS12_BYTES / 1024 / 1024} MB")
        // The file itself says how much work it is to open it, up to hours, so the wait has to have an end
        if (!pkcs12Turn.tryAcquire(PKCS12_TIMEOUT, TimeUnit.MILLISECONDS)) throw ExtensionDataException(PKCS12_TOO_SLOW)
        val task = FutureTask { readPkcs12(data, password.toCharArray()) }
        thread(name = "pkcs12", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            try {
                task.run()
            } finally {
                pkcs12Turn.release()
            }
        }
        return try {
            task.get(PKCS12_TIMEOUT, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            throw ExtensionDataException(PKCS12_TOO_SLOW, e)
        } catch (e: ExecutionException) {
            throw e.cause as? ExtensionDataException ?: ExtensionDataException(NO_PKCS12, e)
        }
    }

    private fun readPkcs12(data: ByteArray, password: CharArray): KeyWithCertificate? {
        val store = KeyStore.getInstance("PKCS12")
        try {
            store.load(ByteArrayInputStream(data), password)
            for (alias in store.aliases()) {
                val key = store.getKey(alias, password) as? PrivateKey ?: continue
                val certificate = store.getCertificate(alias) ?: continue
                return KeyWithCertificate(key.encoded, certificate.encoded)
            }
        } catch (e: IOException) {
            // Java and Android have no error of their own for this, but both name it. Some files can only be checked by decrypting them.
            val message = e.message.orEmpty()
            if (e.cause is UnrecoverableKeyException || "password" in message || "decrypting" in message || "unwrapping" in message) return null
            throw ExtensionDataException(NO_PKCS12, e)
        } catch (_: UnrecoverableKeyException) {
            return null
        }
        throw ExtensionDataException("there is no private key with a certificate in it")
    }

    private fun privateKeyOf(der: ByteArray): RSAPrivateKey {
        val key = readRsaKey(der) ?: throw ExtensionDataException("this is not a private RSA key")
        if (key.modulus.bitLength() > MAX_RSA_BITS || key.privateExponent.bitLength() > MAX_RSA_BITS) throw ExtensionDataException("the key is too long")
        return key
    }

    private inline fun <T> calculate(problem: String, block: () -> T): T = try {
        block()
    } catch (e: GeneralSecurityException) {
        throw ExtensionDataException(problem, e)
    } catch (e: RuntimeException) {
        // Some versions of Android have providers that don't keep to the rules
        throw ExtensionDataException(problem, e)
    }

    private fun readPublicRsaKey(der: ByteArray): RSAPublicKey? {
        if (der.isEmpty() || der.size > MAX_CERTIFICATE_BYTES) return null
        val readers = sequenceOf<() -> PublicKey>(
            { KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)) },
            { CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)).publicKey }
        )
        return readers.firstNotNullOfOrNull {
            try {
                it() as? RSAPublicKey
            } catch (_: GeneralSecurityException) {
                null
            } catch (_: RuntimeException) {
                null
            }
        }
    }

    private fun readRsaKey(der: ByteArray): RSAPrivateKey? {
        if (der.isEmpty() || der.size > MAX_RSA_KEY_BYTES) return null
        val factory = KeyFactory.getInstance("RSA")
        return sequenceOf(der, pkcs8Of(der)).firstNotNullOfOrNull {
            try {
                factory.generatePrivate(PKCS8EncodedKeySpec(it)) as? RSAPrivateKey
            } catch (_: GeneralSecurityException) {
                null
            } catch (_: RuntimeException) {
                null
            }
        }
    }

    /** PKCS#8 has a PKCS#1 key as an octet string, after what kind of key it is. */
    private fun pkcs8Of(pkcs1: ByteArray): ByteArray = derValue(0x30, PKCS8_START + derValue(0x04, pkcs1))

    private fun derValue(tag: Int, content: ByteArray): ByteArray {
        val size = content.size
        val start = when {
            size < 0x80 -> byteArrayOf(tag.toByte(), size.toByte())
            size < 0x100 -> byteArrayOf(tag.toByte(), 0x81.toByte(), size.toByte())
            else -> byteArrayOf(tag.toByte(), 0x82.toByte(), (size shr 8).toByte(), size.toByte())
        }
        return start + content
    }

    /**
     * What follows the end of the compressed data is ignored.
     *
     * @return null if the data isn't compressed with deflate, or isn't complete.
     */
    fun inflateRaw(data: ByteArray, limit: Int = MAX_BYTES): ByteArray? {
        val inflater = Inflater(true)
        try {
            inflater.setInput(data)
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0 && !inflater.finished()) return null
                if (output.size() + count > limit) throw ExtensionDataException("the inflated data is bigger than ${limit / 1024} KB")
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        } catch (_: DataFormatException) {
            return null
        } finally {
            inflater.end()
        }
    }

    fun deflateRaw(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            deflater.setInput(data)
            deflater.finish()
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (!deflater.finished()) output.write(buffer, 0, deflater.deflate(buffer))
            return output.toByteArray()
        } finally {
            deflater.end()
        }
    }

    /** Reads to the end. @return null if there is more than [limit]. */
    fun readUpTo(input: InputStream, limit: Int): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return output.toByteArray()
            if (output.size() + count > limit) return null
            output.write(buffer, 0, count)
        }
    }
}
