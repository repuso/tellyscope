// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope

import app.tellyscope.data.PemEnvelope
import javax.crypto.KeyGenerator
import org.junit.Assert.*
import org.junit.Test

class EncryptedAdbKeyStoreTest {
    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test fun encryptsAndAuthenticatesThePem() {
        val k = key()
        val pem = "test PEM fixture only".toByteArray()
        val a = PemEnvelope.encrypt(k, pem)
        val b = PemEnvelope.encrypt(k, pem)
        assertFalse(a.contentEquals(b))
        assertFalse(a.decodeToString().contains(pem.decodeToString()))
        assertArrayEquals(pem, PemEnvelope.decrypt(k, a))
        assertThrows(Exception::class.java) { PemEnvelope.decrypt(key(), a) }
        val corrupt = a.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
        assertThrows(Exception::class.java) { PemEnvelope.decrypt(k, corrupt) }
        assertThrows(IllegalArgumentException::class.java) { PemEnvelope.decrypt(k, byteArrayOf(1)) }
    }
}
