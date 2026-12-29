/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.sync.direct

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A code that can be typed, for a device that can't scan a [PairingCode]. That one is far too long for it, so this is only
 * the way to it: both devices make the same [place] out of the letters, where the one that shows them waits. There the
 * other one gets the long code, sealed with the [secret], and everything goes on as if it had been scanned.
 *
 * Eleven letters are chosen by chance, and the last one tells whether the others are right.
 */
class ShortCode private constructor(val letters: String) {
    // Slow on purpose: whoever wants to try all codes has to do this for each of them
    private val root: ByteArray by lazy {
        val spec = PBEKeySpec(letters.toCharArray(), "ruina/letters/1".toByteArray(), ROUNDS, 256)
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    /** The key by which the carrier finds the one that shows the code. Takes a moment. */
    val place: ByteArray get() = made("place")

    /** For [SealedPipe]. */
    val secret: ByteArray get() = made("secret")

    private fun made(purpose: String): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(root, "HmacSHA256"))
        doFinal(purpose.toByteArray())
    }

    companion object {
        const val LENGTH = 12
        const val GROUP = 4
        private const val ROUNDS = 200_000

        /** Without those that look like others: I, L, O and U. */
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

        fun random(): ShortCode {
            val random = SecureRandom()
            val start = String(CharArray(LENGTH - 1) { ALPHABET[random.nextInt(ALPHABET.length)] })
            return ShortCode(start + check(start))
        }

        /** What was typed, as it was meant: only letters that can be in a code. */
        fun clean(text: String): String = buildString {
            for (letter in text.uppercase()) when (letter) {
                'O' -> append('0')
                'I', 'L' -> append('1')
                in ALPHABET -> append(letter)
            }
        }

        /** @return null if a letter is wrong or missing. */
        fun parse(text: String): ShortCode? = clean(text).takeIf { it.length == LENGTH && check(it.dropLast(1)) == it.last() }?.let(::ShortCode)

        /** With an odd number for each place, every single wrong letter changes it, and nearly every two that were swapped. */
        private fun check(start: String): Char = ALPHABET[start.withIndex().sumOf { (i, letter) -> ALPHABET.indexOf(letter) * (2 * i + 1) } % ALPHABET.length]
    }
}
