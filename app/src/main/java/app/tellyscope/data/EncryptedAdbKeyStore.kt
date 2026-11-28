// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.flyfishxu.kadb.cert.KadbPrivateKeyStore
import java.io.File
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Android Keystore protects the AES wrapping key. Kadb still needs the decrypted PEM in process
 * memory for ADB's RSA and pairing routines. This is encryption at rest, not hardware-backed RSA.
 * A missing key, invalid tag, or unreadable ciphertext fails closed; no silent key rotation.
 */
internal class EncryptedAdbKeyStore(
    path: File,
    private val alias: String = "tellyscope.local.adb.pem.v1",
) : KadbPrivateKeyStore {
    private val file = AtomicFile(path)
    private fun hasCommittedFile() = file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()
    private fun hasStagedFile() = File(file.baseFile.path + ".new").exists()

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey {
        val ks = store()
        val existing = ks.getKey(alias, null)
        if (existing != null) return existing as? SecretKey ?: throw IOException("Unexpected ADB wrapping key type")
        if (!create) throw IOException("ADB wrapping key unavailable")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build())
            generateKey()
        }
    }

    @Synchronized
    override fun readPrivateKeyPem(): ByteArray? {
        if (!hasCommittedFile()) {
            // A previously created wrapping key without a committed file is not a fresh install.
            if (store().containsAlias(alias) || hasStagedFile()) throw IOException("Encrypted ADB key file missing")
            return null
        }
        val encrypted = file.openRead().use {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                if (out.size() + n > PemEnvelope.MAX_ENVELOPE) throw IOException("Invalid ADB key envelope length")
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
        return PemEnvelope.decrypt(key(create = false), encrypted)
    }

    @Synchronized
    override fun writePrivateKeyPemAtomic(privateKeyPem: ByteArray) {
        val encrypted = PemEnvelope.encrypt(key(create = !hasCommittedFile() && !hasStagedFile()), privateKeyPem)
        file.baseFile.parentFile?.mkdirs()
        val output = file.startWrite()
        try {
            output.write(encrypted)
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
        // AtomicFile.finishWrite may log a filesystem failure rather than throw.
        val verified = readPrivateKeyPem() ?: throw IOException("Encrypted ADB key was not persisted")
        try {
            if (!verified.contentEquals(privateKeyPem)) throw IOException("Encrypted ADB key verification failed")
        } finally {
            verified.fill(0)
        }
    }

    @Synchronized
    override fun clear() {
        file.delete()
        store().deleteEntry(alias)
    }
}

internal object PemEnvelope {
    private val MAGIC = byteArrayOf(0x54, 0x4c, 0x4b, 0x01)
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val MAX_PEM = 64 * 1024
    const val MAX_ENVELOPE = MAX_PEM + 4 + IV_BYTES + TAG_BITS / 8

    fun encrypt(key: SecretKey, pem: ByteArray): ByteArray {
        require(pem.isNotEmpty() && pem.size <= MAX_PEM) { "Invalid ADB PEM length" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Android Keystore generates the nonce; never supply or reuse a caller-chosen IV.
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(MAGIC)
        return MAGIC + cipher.iv + cipher.doFinal(pem)
    }

    fun decrypt(key: SecretKey, envelope: ByteArray): ByteArray {
        require(envelope.size in (MAGIC.size + IV_BYTES + TAG_BITS / 8 + 1)..MAX_ENVELOPE &&
            envelope.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) { "Invalid ADB key envelope" }
        val ivEnd = MAGIC.size + IV_BYTES
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, envelope.copyOfRange(MAGIC.size, ivEnd)))
        cipher.updateAAD(MAGIC)
        return cipher.doFinal(envelope, ivEnd, envelope.size - ivEnd)
    }
}
