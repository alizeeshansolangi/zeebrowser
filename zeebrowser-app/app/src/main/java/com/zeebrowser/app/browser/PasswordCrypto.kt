package com.zeebrowser.app.browser

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object PasswordCrypto {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "zeebrowser_hw_vault_v1"
    private const val AES_GCM = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERS = 100_000
    private val rng = SecureRandom()

    private fun getOrCreateHardwareKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        kg.init(spec)
        return kg.generateKey()
    }

    fun deleteHardwareKey() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
            ks.load(null)
            if (ks.containsAlias(KEY_ALIAS)) {
                ks.deleteEntry(KEY_ALIAS)
            }
        }
    }

    fun encrypt(plainText: String): Pair<String, String> {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateHardwareKey())
        val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val enc = Base64.getEncoder()
        return enc.encodeToString(ct) to enc.encodeToString(cipher.iv)
    }

    fun decrypt(cipherB64: String, ivB64: String): String? {
        return runCatching {
            val dec = Base64.getDecoder()
            val ct = dec.decode(cipherB64)
            val iv = dec.decode(ivB64)
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateHardwareKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    fun generateStrongPassword(length: Int = 16): String {
        val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        val lower = "abcdefghijkmnopqrstuvwxyz"
        val digits = "23456789"
        val symbols = "!@#\$%^&*_-+="
        val all = upper + lower + digits + symbols
        val targetLen = length.coerceIn(10, 32)
        val chars = ArrayList<Char>(targetLen)
        chars += upper[rng.nextInt(upper.length)]
        chars += lower[rng.nextInt(lower.length)]
        chars += digits[rng.nextInt(digits.length)]
        chars += symbols[rng.nextInt(symbols.length)]
        while (chars.size < targetLen) {
            chars += all[rng.nextInt(all.length)]
        }
        chars.shuffle(rng)
        return chars.joinToString("")
    }

    fun encryptWithPassphrase(plainJson: String, passphrase: String): String {
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val key = derivePassphraseKey(passphrase, salt)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        val enc = Base64.getEncoder()
        return "ZEEVAULT1:${enc.encodeToString(salt)}:${enc.encodeToString(iv)}:${enc.encodeToString(ct)}"
    }

    fun decryptWithPassphrase(blob: String, passphrase: String): String? {
        return runCatching {
            val parts = blob.trim().split(':')
            if (parts.size != 4 || parts[0] != "ZEEVAULT1") return null
            val dec = Base64.getDecoder()
            val salt = dec.decode(parts[1])
            val iv = dec.decode(parts[2])
            val ct = dec.decode(parts[3])
            val key = derivePassphraseKey(passphrase, salt)
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun derivePassphraseKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGO)
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERS, 256)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}
