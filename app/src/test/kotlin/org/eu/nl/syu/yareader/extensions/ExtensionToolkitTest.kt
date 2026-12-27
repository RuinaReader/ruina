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

import java.math.BigInteger
import java.security.KeyFactory
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import kotlin.io.encoding.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionToolkitTest {

    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun assertRefused(reason: String, block: () -> Unit) {
        val message = assertThrows(ExtensionDataException::class.java, block).message.orEmpty()
        assertTrue("\"$message\" doesn't say \"$reason\"", reason in message)
    }

    @Test
    fun digestsAreThoseOfTheStandards() {
        val abc = "abc".toByteArray()
        assertArrayEquals(hex("900150983cd24fb0d6963f7d28e17f72"), ExtensionToolkit.digest("md5", abc))
        assertArrayEquals(hex("a9993e364706816aba3e25717850c26c9cd0d89d"), ExtensionToolkit.digest("sha1", abc))
        assertArrayEquals(hex("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"), ExtensionToolkit.digest("sha256", abc))
        assertRefused("no digest") { ExtensionToolkit.digest("SHA-512", abc) }
    }

    /** From NIST SP 800-38A, F.2 */
    @Test
    fun aesDecryptsTheExamplesOfTheStandard() {
        val iv = hex("000102030405060708090a0b0c0d0e0f")
        val text = hex("6bc1bee22e409f96e93d7e117393172aae2d8a571e03ac9c9eb76fac45af8e51")
        val examples = mapOf(
            "2b7e151628aed2a6abf7158809cf4f3c" to "7649abac8119b246cee98e9b12e9197d5086cb9b507219ee95db113a917678b2",
            "8e73b0f7da0e6452c810f32b809079e562f8ead2522c6b7b" to "4f021db243bc633d7178183a9fa071e8b4d9ada9ad7dedf4e5e738763f69145a",
            "603deb1015ca71be2b73aef0857d77811f352c073b6108d72d9810a30914dff4" to "f58c4c04d6e5f1ba779eabfb5f7bfbd69cfc4e967edb808d679f777bc6702c7d"
        )
        for ((key, encrypted) in examples) assertArrayEquals(text, ExtensionToolkit.aesCbcDecrypt(hex(key), hex(encrypted), iv, "none"))
    }

    @Test
    fun aesCanTakeThePaddingAway() {
        // openssl enc -aes-128-cbc -K 00..0f -iv 0 of "hello"
        val key = hex("000102030405060708090a0b0c0d0e0f")
        val encrypted = hex("5d8749e2af7531b2bf6661e9e5daf012")
        assertArrayEquals("hello".toByteArray(), ExtensionToolkit.aesCbcDecrypt(key, encrypted, null, "pkcs5"))
        assertArrayEquals("hello".toByteArray() + ByteArray(11) { 11 }, ExtensionToolkit.aesCbcDecrypt(key, encrypted, null, "none"))
        assertRefused("padding is wrong") { ExtensionToolkit.aesCbcDecrypt(key, ByteArray(32), null, "pkcs5") }
        assertRefused("padding is wrong") { ExtensionToolkit.aesCbcDecrypt(key, ByteArray(0), null, "pkcs5") }
    }

    @Test
    fun aesNeedsTheRightLengths() {
        val key = ByteArray(16)
        assertRefused("16, 24 or 32") { ExtensionToolkit.aesCbcDecrypt(ByteArray(15), ByteArray(16), null, "none") }
        assertRefused("multiple of 16") { ExtensionToolkit.aesCbcDecrypt(key, ByteArray(17), null, "none") }
        assertRefused("iv has to") { ExtensionToolkit.aesCbcDecrypt(key, ByteArray(16), ByteArray(8), "none") }
        assertRefused("no padding") { ExtensionToolkit.aesCbcDecrypt(key, ByteArray(16), null, "zero") }
        assertEquals(0, ExtensionToolkit.aesCbcDecrypt(key, ByteArray(0), null, "none").size)
    }

    @Test
    fun rsaTakesKeysOfBothKinds() {
        for (key in listOf(PKCS1, PKCS8)) {
            assertEquals("sixteen byte key", ExtensionToolkit.rsaDecrypt(Base64.decode(key), Base64.decode(RSA_ENCRYPTED)).decodeToString())
        }
        assertRefused("not a private RSA key") { ExtensionToolkit.rsaDecrypt("hello".toByteArray(), ByteArray(128)) }
        assertRefused("not a private RSA key") { ExtensionToolkit.rsaDecrypt(ByteArray(0), ByteArray(128)) }
        assertRefused("not a private RSA key") { ExtensionToolkit.rsaDecrypt(ByteArray(100_000), ByteArray(128)) }
        assertRefused("can't decrypt") { ExtensionToolkit.rsaDecrypt(Base64.decode(PKCS8), ByteArray(128) { 1 }) }
        assertRefused("can't decrypt") { ExtensionToolkit.rsaDecrypt(Base64.decode(PKCS8), ByteArray(200) { 1 }) }
        assertRefused("too much data") { ExtensionToolkit.rsaDecrypt(Base64.decode(PKCS8), ByteArray(2000)) }
    }

    /** From NIST SP 800-38A, F.2.1 */
    @Test
    fun aesEncryptsTheExampleOfTheStandard() {
        val key = hex("2b7e151628aed2a6abf7158809cf4f3c")
        val iv = hex("000102030405060708090a0b0c0d0e0f")
        val text = hex("6bc1bee22e409f96e93d7e117393172aae2d8a571e03ac9c9eb76fac45af8e51")
        assertArrayEquals(hex("7649abac8119b246cee98e9b12e9197d5086cb9b507219ee95db113a917678b2"), ExtensionToolkit.aesCbcEncrypt(key, text, iv, "none"))
        // As openssl does it, see aesCanTakeThePaddingAway
        assertArrayEquals(hex("5d8749e2af7531b2bf6661e9e5daf012"), ExtensionToolkit.aesCbcEncrypt(hex("000102030405060708090a0b0c0d0e0f"), "hello".toByteArray(), null, "pkcs5"))
        assertEquals(16, ExtensionToolkit.aesCbcEncrypt(key, ByteArray(0), null, "pkcs5").size)
        assertEquals(0, ExtensionToolkit.aesCbcEncrypt(key, ByteArray(0), null, "none").size)
        assertRefused("multiple of 16") { ExtensionToolkit.aesCbcEncrypt(key, ByteArray(17), null, "none") }
        assertRefused("16, 24 or 32") { ExtensionToolkit.aesCbcEncrypt(ByteArray(5), ByteArray(16), null, "none") }
        assertRefused("iv has to") { ExtensionToolkit.aesCbcEncrypt(key, ByteArray(16), ByteArray(8), "none") }
    }

    private fun publicKey(der: ByteArray = Base64.decode(PUBLIC_KEY)) =
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)) as RSAPublicKey

    /** What the padding of PKCS#1 looks like when a digest stands in it without its name. */
    private fun signatureBlock(content: ByteArray, size: Int) =
        byteArrayOf(0, 1) + ByteArray(size - content.size - 3) { -1 } + byteArrayOf(0) + content

    private fun ByteArray.power(key: RSAPublicKey) = BigInteger(1, this).modPow(key.publicExponent, key.modulus)

    @Test
    fun rawRsaLeavesThePaddingToTheScript() {
        val opened = ExtensionToolkit.openPkcs12(Base64.decode(PKCS12), "secret")!!
        val block = signatureBlock(ExtensionToolkit.digest("sha1", "hello".toByteArray()), 128)
        for (key in listOf(Base64.decode(PKCS1), Base64.decode(PKCS8), opened.privateKey)) {
            val signature = ExtensionToolkit.rsaDecryptRaw(key, block)
            assertEquals(128, signature.size)
            assertEquals(BigInteger(1, block), signature.power(publicKey()))
        }
        // Of all that was encrypted, padding and all
        val whole = ExtensionToolkit.rsaDecryptRaw(Base64.decode(PKCS8), Base64.decode(RSA_ENCRYPTED))
        assertEquals(128, whole.size)
        assertEquals(listOf<Byte>(0, 2), whole.take(2))
        assertEquals("sixteen byte key", whole.takeLast(16).toByteArray().decodeToString())
    }

    @Test
    fun rawRsaAlwaysGivesTheLengthOfTheModulus() {
        val key = Base64.decode(PKCS8)
        for (number in listOf(0, 1)) {
            val block = ByteArray(128).also { it[127] = number.toByte() }
            assertArrayEquals(block, ExtensionToolkit.rsaDecryptRaw(key, block))
        }
        // The result is a small number here
        val small = signatureBlock(ByteArray(20), 128).also { it.fill(0, 0, 100) }
        val encrypted = small.power(publicKey()).toByteArray().let { ByteArray(128 - it.takeLast(128).size) + it.takeLast(128) }
        assertArrayEquals(small, ExtensionToolkit.rsaDecryptRaw(key, encrypted))
        for (size in listOf(0, 20, 127, 129)) assertRefused("has to have 128 bytes") { ExtensionToolkit.rsaDecryptRaw(key, ByteArray(size)) }
        assertRefused("bigger number") { ExtensionToolkit.rsaDecryptRaw(key, ByteArray(128) { -1 }) }
        assertRefused("not a private RSA key") { ExtensionToolkit.rsaDecryptRaw(ByteArray(5), ByteArray(128)) }
    }

    @Test
    fun rsaEncryptsForACertificateOrItsKey() {
        for (key in listOf(CERTIFICATE, PUBLIC_KEY)) {
            for (text in listOf("", "hello", "x".repeat(117))) {
                val encrypted = ExtensionToolkit.rsaEncrypt(Base64.decode(key), text.toByteArray())
                assertEquals(128, encrypted.size)
                assertEquals(text, ExtensionToolkit.rsaDecrypt(Base64.decode(PKCS8), encrypted).decodeToString())
            }
            assertRefused("up to 117 bytes") { ExtensionToolkit.rsaEncrypt(Base64.decode(key), ByteArray(118)) }
        }
        for (key in listOf(ByteArray(0), "hello".toByteArray(), Base64.decode(PKCS8), ByteArray(100_000))) {
            assertRefused("neither a public RSA key") { ExtensionToolkit.rsaEncrypt(key, ByteArray(5)) }
        }
    }

    @Test
    fun signaturesAreThoseOfOpenssl() {
        for (key in listOf(PKCS1, PKCS8).map { Base64.decode(it) }) {
            assertArrayEquals(Base64.decode(SIGNED_SHA1), ExtensionToolkit.rsaSign(key, "hello".toByteArray(), "sha1"))
            assertArrayEquals(Base64.decode(SIGNED_SHA256), ExtensionToolkit.rsaSign(key, "hello".toByteArray(), "sha256"))
        }
        assertRefused("no signature with") { ExtensionToolkit.rsaSign(Base64.decode(PKCS8), ByteArray(1), "md5") }
        assertRefused("not a private RSA key") { ExtensionToolkit.rsaSign(ByteArray(1), ByteArray(1), "sha1") }
    }

    @Test
    fun aNewKeyWorksWithAllTheRest() {
        val pair = ExtensionToolkit.generateRsaKey(1024)
        val public = publicKey(pair.public.encoded)
        assertEquals(1024, public.modulus.bitLength())
        val signature = ExtensionToolkit.rsaSign(pair.private.encoded, "hello".toByteArray(), "sha256")
        assertTrue(Signature.getInstance("SHA256withRSA").run {
            initVerify(public)
            update("hello".toByteArray())
            verify(signature)
        })
        assertArrayEquals(byteArrayOf(1, 2), ExtensionToolkit.rsaDecrypt(pair.private.encoded, ExtensionToolkit.rsaEncrypt(pair.public.encoded, byteArrayOf(1, 2))))
        for (bits in listOf(0, 512, 1025, 1_000_000)) assertRefused("a key can have") { ExtensionToolkit.generateRsaKey(bits) }
    }

    @Test
    fun aKeyFileOpensWithItsPassword() {
        val opened = ExtensionToolkit.openPkcs12(Base64.decode(PKCS12), "secret")!!
        assertArrayEquals(Base64.decode(PKCS8), opened.privateKey)
        assertArrayEquals(Base64.decode(CERTIFICATE), opened.certificate)
        for (password in listOf("Secret", "", "secret ")) assertNull(ExtensionToolkit.openPkcs12(Base64.decode(PKCS12), password))
        for (data in listOf(ByteArray(0), "hello".toByteArray(), Base64.decode(CERTIFICATE), Base64.decode(PKCS12).copyOf(500))) {
            assertRefused("not a PKCS#12 file") { ExtensionToolkit.openPkcs12(data, "secret") }
        }
        assertRefused("more than 1 MB") { ExtensionToolkit.openPkcs12(ByteArray(1024 * 1024 + 1), "secret") }
    }

    @Test
    fun randomBytesHaveALimit() {
        assertEquals(1024, ExtensionToolkit.random(1024).size)
        assertEquals(0, ExtensionToolkit.random(0).size)
        assertFalse(ExtensionToolkit.random(32).contentEquals(ExtensionToolkit.random(32)))
        for (count in listOf(-1L, 1025L, Long.MAX_VALUE)) assertRefused("0 to 1024") { ExtensionToolkit.random(count) }
    }

    @Test
    fun whatIsDeflatedCanBeInflated() {
        val text = "to be or not to be, ".repeat(5000).toByteArray()
        val small = ExtensionToolkit.deflateRaw(text)
        assertTrue(small.size < text.size / 10)
        assertArrayEquals(text, ExtensionToolkit.inflateRaw(small))
        assertArrayEquals(text, ExtensionToolkit.inflateRaw(small + byteArrayOf(1, 2, 3)))
        // Python: zlib.compressobj(wbits=-15) of "hello"
        assertArrayEquals("hello".toByteArray(), ExtensionToolkit.inflateRaw(hex("cb48cdc9c90700")))
        assertEquals(0, ExtensionToolkit.inflateRaw(ExtensionToolkit.deflateRaw(ByteArray(0)))!!.size)
    }

    @Test
    fun whatIsNotDeflatedIsNull() {
        assertNull(ExtensionToolkit.inflateRaw(ByteArray(0)))
        assertNull(ExtensionToolkit.inflateRaw(ByteArray(100) { -1 }))
        assertNull(ExtensionToolkit.inflateRaw(ExtensionToolkit.deflateRaw(ByteArray(1000) { it.toByte() }).copyOf(50)))
    }

    @Test
    fun smallDataCanNotBecomeHuge() {
        val limit = 1024 * 1024
        assertEquals(limit, ExtensionToolkit.inflateRaw(ExtensionToolkit.deflateRaw(ByteArray(limit)), limit)!!.size)
        assertRefused("bigger than 1024 KB") { ExtensionToolkit.inflateRaw(ExtensionToolkit.deflateRaw(ByteArray(limit + 1)), limit) }
        assertRefused("bigger than") { ExtensionToolkit.inflateRaw(ExtensionToolkit.deflateRaw(ByteArray(ExtensionToolkit.MAX_BYTES + 1))) }
    }

    internal companion object {
        // Made with openssl for this test only
        const val PKCS1 = "MIICXQIBAAKBgQDDhFTeZMGmr1zIcogF+8KH7ccIxwoXgUdoW+E58rNuXSzJG+G+1OVjHyk+WahE5o7yFzR+6Vo+ApJ2BePPfDvxpB9wlr6U3FwP7h1PeQZQ" +
            "5yWcZhwBWGj+Ly510K+Mb4JfX3xFgj395XUdOkUYWzyIEsWVXHMmVEioibIkyppvBwIDAQABAoGAWp7zV0EMIN4W+zFaqqtONwKWxhK7MrnRByXO9rTvRbAa" +
            "Gfy6XWEAETlYPHYB8C2NA9iNlGVEVomKqPmB5aGHhmFO6v44d/EFjR3xhEsbosQ6nQew7t5Xtmwus4rvz67JxvaynBRNm+iOufciW3sfVZ1OAQ2i47TeU50W" +
            "C76o2QECQQDgpUbHKil2XtqMXrAlaGcr1Io+gfOpD5ZRn4Y3Tb+uuh6l01bogjsRm3IlsyFAWydb+PLLf3UiVMtoVzhpcd93AkEA3s5E8EAF6o+p/eeYi6UT" +
            "3xJ+NlEdiP+PV3sdxOh8dzaBlLMW3EOuagsib0iFYsupbESXi7orkUUJD3l1VzVw8QJBAIKGpbRNRCAaBwQudEyX9/JYoSamnSvq+Z1dgj+Z9jkQvYP+Yu3f" +
            "1XBqkI1lInnhPOJMqM4ita2H9VQf8ZAa8QsCQQChPL6Q6pQdehf34dj3/d+SiCyEHFF2ahMOqM8TR3eDQhOmS7AYeHZI0YP66o10wJP8AOt2t6R9vWrgIvJy" +
            "yP7RAkBYZb45QPJ/3PlTJ1OCrhIbRq3h+7HYlYuMvzlxFWOx/n+VXWYacCkf+IGHUubpqNm4xAFjzmt1bDjBFUhBRMIz"
        const val PKCS8 = "MIICdwIBADANBgkqhkiG9w0BAQEFAASCAmEwggJdAgEAAoGBAMOEVN5kwaavXMhyiAX7woftxwjHCheBR2hb4Tnys25dLMkb4b7U5WMfKT5ZqETmjvIXNH7p" +
            "Wj4CknYF4898O/GkH3CWvpTcXA/uHU95BlDnJZxmHAFYaP4vLnXQr4xvgl9ffEWCPf3ldR06RRhbPIgSxZVccyZUSKiJsiTKmm8HAgMBAAECgYBanvNXQQwg" +
            "3hb7MVqqq043ApbGErsyudEHJc72tO9FsBoZ/LpdYQAROVg8dgHwLY0D2I2UZURWiYqo+YHloYeGYU7q/jh38QWNHfGESxuixDqdB7Du3le2bC6ziu/PrsnG" +
            "9rKcFE2b6I659yJbex9VnU4BDaLjtN5TnRYLvqjZAQJBAOClRscqKXZe2oxesCVoZyvUij6B86kPllGfhjdNv666HqXTVuiCOxGbciWzIUBbJ1v48st/dSJU" +
            "y2hXOGlx33cCQQDezkTwQAXqj6n955iLpRPfEn42UR2I/49Xex3E6Hx3NoGUsxbcQ65qCyJvSIViy6lsRJeLuiuRRQkPeXVXNXDxAkEAgoaltE1EIBoHBC50" +
            "TJf38lihJqadK+r5nV2CP5n2ORC9g/5i7d/VcGqQjWUieeE84kyoziK1rYf1VB/xkBrxCwJBAKE8vpDqlB16F/fh2Pf935KILIQcUXZqEw6ozxNHd4NCE6ZL" +
            "sBh4dkjRg/rqjXTAk/wA63a3pH29auAi8nLI/tECQFhlvjlA8n/c+VMnU4KuEhtGreH7sdiVi4y/OXEVY7H+f5VdZhpwKR/4gYdS5umo2bjEAWPOa3VsOMEV" +
            "SEFEwjM="
        const val RSA_ENCRYPTED = "EWPv1vJCj8VI70Vm/ZkvC6EolOW3Nh5gmyIDx0gQm/jK0dG21Tj3YtUEvv31cZxbtLORIhhHfuT2Ph8vMn93LVlaBthifBIE8b4gzgPGNDY5zy2o98qQDEww" +
            "L+SxlOzExdYPckXPcQ7YLhACdb/FPdcWxlvWm/x8n/gGS78QaHk="

        // Of the same key. The password is "secret", and the encryption is the old one with 3DES.
        const val PUBLIC_KEY = "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDDhFTeZMGmr1zIcogF+8KH7ccIxwoXgUdoW+E58rNuXSzJG+G+1OVjHyk+WahE5o7yFzR+6Vo+ApJ2BePPfDvx" +
            "pB9wlr6U3FwP7h1PeQZQ5yWcZhwBWGj+Ly510K+Mb4JfX3xFgj395XUdOkUYWzyIEsWVXHMmVEioibIkyppvBwIDAQAB"
        const val CERTIFICATE = "MIICBDCCAW2gAwIBAgIUJnxQvGGydOLxUPiQhjUHbKy6lr0wDQYJKoZIhvcNAQELBQAwFzEVMBMGA1UEAwwMZXhhbXBsZS50ZXN0MCAXDTI2MTIyNjE4NTk1N1oY" +
            "DzIxMjYxMjAyMTg1OTU3WjAXMRUwEwYDVQQDDAxleGFtcGxlLnRlc3QwgZ8wDQYJKoZIhvcNAQEBBQADgY0AMIGJAoGBAMOEVN5kwaavXMhyiAX7woftxwjHCheB" +
            "R2hb4Tnys25dLMkb4b7U5WMfKT5ZqETmjvIXNH7pWj4CknYF4898O/GkH3CWvpTcXA/uHU95BlDnJZxmHAFYaP4vLnXQr4xvgl9ffEWCPf3ldR06RRhbPIgSxZVc" +
            "cyZUSKiJsiTKmm8HAgMBAAGjSzBJMB0GA1UdDgQWBBSrJBZOTL5aB2YSF1nwdu+fs0L8vjAPBgNVHRMBAf8EBTADAQH/MBcGA1UdEQQQMA6CDGV4YW1wbGUudGVz" +
            "dDANBgkqhkiG9w0BAQsFAAOBgQAiN6XWX5Ctm85Ijx0oOQbq75i3Ajfv181MJ/FhafkH1gkQxMvNPSIal1mi6Xxq3Wu8JuBleu6AxZBNLgie3YiE4YKV1tFov4zz" +
            "ddD9+uAnYWjfa+wepTHA02RqfFcdOhjZta2zWbOdzC9hqSOpmkq+OpnMFYPRRNT/ukN5wv6zlQ=="
        const val PKCS12 = "MIIGOgIBAzCCBfgGCSqGSIb3DQEHAaCCBekEggXlMIIF4TCCAscGCSqGSIb3DQEHBqCCArgwggK0AgEAMIICrQYJKoZIhvcNAQcBMBwGCiqGSIb3DQEMAQMwDgQI" +
            "xxMWJislNdoCAggAgIICgHR2q+v6BTMiLrMGJfOcdgZ3u9PdWv9zk5QRYm6VRbObMT+a0IV2O2FG3VPjeTueWeka75Hb9oGHpA/OcgN/QGYqas8bgHInMX3gbcQq" +
            "7X5rLRkX35R8q4OrwqcfuswHci/kN+LOXGQPtns9ihkO62XQk7t3mgD+hIPwmWRQFH4MrVOff4nN/UmHjy3XmbYrJYWe9F/CnmfMr4JvvsqogUHDjFC0oCfMArvU" +
            "Ep4/ujS6w5ubrby/lmTt4xIR1aQPFvqZgKFas1v58+IjJ0vhCoXhZFmiTPvAzmYSvaCoV1Tn0PdL4LltbZL84KVd7j5gfxtn5PC3ji/UEa+4qciwq2cCE0CCqgoH" +
            "9fYvbmuWy30PFyQaV82yK7D0GAvJzBeudI643h/3mF3w31/HOB0Fix6Y/kTjd8phietFATYu39esM/hNtKCjQRPAfXSmaznFCdDPh+4vC7tgps/9FJWePfYB1Kxj" +
            "3qPI1rq4iCfWDFlv1EeRnBhQqLqIuQBT+NktiOUDLmmMnh582WpLjC5jTI5M6U7k1lImmGznWo0yW17bcpcykER4Rupunmii4hCiX+RlvjqzkwPwFDwR1mD/bwsr" +
            "0j7ZOfOEIxtjXQOyBKy4JZRbKiDZ4fBgKrtpiPhVc/fG8E3YnV8IdQdoKkZQSWm6ZV44sVvbkJ6FayF2vbHfVq5TLGXknYRgqe6TQU2F2SpCxj6L8BnfMHBu7Hne" +
            "ISOiFGG654X4+iornDDsTVLyCpxYSM9eUOHGiHvaXNr1Hrbi/lL1WHm2Fp8s4oPv1Z182hg1ulh3l9qYKgx3If66tE7dbrcOJISWWtA9DjLjrRFkhUhyFDUl8qsg" +
            "ozYrBOowggMSBgkqhkiG9w0BBwGgggMDBIIC/zCCAvswggL3BgsqhkiG9w0BDAoBAqCCAqYwggKiMBwGCiqGSIb3DQEMAQMwDgQIFvUr7CblaaMCAggABIICgA57" +
            "DO0WUmT7xMxUqdzaeAL8VQrht9l73k4eCoeaPqB06e3OXW92Fd3khteeawL5TeQ4V1YonKtl/LbFTCXYhsXt+h0PVNDV4EGU6w8HXlaUF8BPfIKIHG5OiFrP+LKV" +
            "aFfBzRUiXa8BFAlccLJ3/YpLfd6xvouTzAWdgjhTLWWHndxSdm5c9tXlvhS9a1TX61Klz98MVOBHnV0S9jcfhJ2qJgb6GQuMptBZiMN7R+1qhStnGeRbnyRgshZy" +
            "l/apxZHXWnF91ViTXu3317W+fKsHGWuRjLjQthPWNugDnMyulzad5ICRWwD38TlkBvSnoEgiVHexbFwBRRS4O79e6gOLRQ4/vah3UTLX8Zzp7vREstqzODaTRfEW" +
            "JajKH+0jpIDc8dkAodQy3DH+vu/9EujpT1YW61gZ38T0mrv5WRCBIfvWDXJk2bWGCfC1DMdZOuKjeg3jHYyKnNVJDGhfXCQUtYg2ioEXjWmgWx7jqm/KaNaH54xB" +
            "K0lKX/hRzBys/dJepFg6+zRsLq9JSn6LEAZF6pIUnCUIg6WxsQ8zsROnJyxVrUGn+gVd24zsmtPYUJVUWSC7XFi3wRPw91WwbySIeQZ0ETBofa/kmDGO3mP0IQXa" +
            "NJhOZ7s3RWTzGiHIplAyBBkMHEedxNjZZ7QHyy08g03EwQWaE91dPX3BA7hIafM494xjfNZGGcm1BwDEzlVbOvmwQCNsenM2OEC8pC79E8eoocWRSvHo72ykRB+g" +
            "peNssgzb9e4vitySABjk+GDg8FBJo2HhyZTB15RH0SW1tG47y4OaL/LX/0kUQPxf1W0f1+OMNjH0baLaxTN0EQkvUIYx5Pnkc0jdGdbMRXExPjAXBgkqhkiG9w0B" +
            "CRQxCh4IAHQAZQBzAHQwIwYJKoZIhvcNAQkVMRYEFM/BWhNBSUypFBf/fQCtb0MFM14nMDkwITAJBgUrDgMCGgUABBTvB6fMmnH2rhh2hStyN+fO6a/ZrgQQrtKO" +
            "L02GYuD6LdCr5e3DsAICCAA="
        const val SIGNED_SHA1 = "qCucgSMZc6jSWkWlE5WERcxwUVI/3Oyn1tL4ZA4BCqpcK4/TuKcIRRsfnlXucoYYiCaqV2lgQnaC3qvpqqdRgoDBR8MAuS+5nP4HuaHLtxivlAngfwSk++BARUlE" +
            "0ZtoyWFweMAxHtOQFi+Srm1SM7SWvSHf1H0oJM3bWo0aYYo="
        const val SIGNED_SHA256 = "Cs9IzS+mqeOxRDZfhya6O/5ZtapPHaibi7Ek/DGZ4jO8fXLKxRvDA3ZxUPKYxnZUUhHbAL435DowZdlIjT9V3WC1z6VHOqPeTfenFuvvCLGRwFOCvysXsd6TWnFa" +
            "zmwH0nf8B6szSO4LTU1z2G1mkFyJ4pjtnYg7OP8nfMjTsl4="
    }
}
