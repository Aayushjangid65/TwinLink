package com.twinlink.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.twinlink.app.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.runBlocking
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class KeystoreCryptoManager(
    private val preferencesRepository: UserPreferencesRepository
) {
    private val keyStoreAlias = "twinlink_keystore_master_v1"

    @Volatile
    private var cachedSyncKey: SecretKey? = null

    fun hashPin(pin: String): String {
        val salted = "twinlink_pin_salt_v1:$pin"
        val digest = MessageDigest.getInstance("SHA-256").digest(salted.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun configureSyncPassphrase(passphrase: String) {
        val clean = passphrase.trim()
        require(clean.length >= 6) { "Sync passphrase must be at least 6 characters." }

        val salt = "TwinLink-CrossDevice-AES256-Salt-v1".toByteArray(Charsets.UTF_8)
        val spec = PBEKeySpec(clean.toCharArray(), salt, 100_000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derivedBytes = factory.generateSecret(spec).encoded
        val syncKey = SecretKeySpec(derivedBytes, "AES")

        val wrapped = wrapWithAndroidKeystore(derivedBytes)
        preferencesRepository.setWrappedSyncKey(wrapped)
        cachedSyncKey = syncKey
    }

    suspend fun hasSyncKeyConfigured(): Boolean {
        if (cachedSyncKey != null) return true
        val wrapped = preferencesRepository.getWrappedSyncKeyOnce() ?: return false
        return unwrapWithAndroidKeystore(wrapped) != null
    }

    fun encrypt(plaintext: String): String {
        if (plaintext.isBlank()) return plaintext
        val key = getOrLoadSyncKey() ?: return plaintext

        return runCatching {
            val iv = ByteArray(12).apply { SecureRandom().nextBytes(this) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            "${PREFIX}${ivB64}:${dataB64}"
        }.getOrDefault(plaintext)
    }

    fun decrypt(value: String): String {
        if (!value.startsWith(PREFIX)) return value
        val key = getOrLoadSyncKey() ?: return "[Encrypted — enter Sync Passphrase]"

        return runCatching {
            val payload = value.removePrefix(PREFIX)
            val parts = payload.split(":", limit = 2)
            if (parts.size != 2) return value
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrDefault("[Cannot decrypt — check Sync Passphrase]")
    }

    private fun getOrLoadSyncKey(): SecretKey? {
        cachedSyncKey?.let { return it }
        val wrapped = runBlocking { preferencesRepository.getWrappedSyncKeyOnce() } ?: return null
        val unwrapped = unwrapWithAndroidKeystore(wrapped) ?: return null
        val key = SecretKeySpec(unwrapped, "AES")
        cachedSyncKey = key
        return key
    }

    private fun getOrCreateKeystoreMasterKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keyStoreAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyStoreAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        generator.init(spec)
        return generator.generateKey()
    }

    private fun wrapWithAndroidKeystore(rawKeyBytes: ByteArray): String {
        val masterKey = getOrCreateKeystoreMasterKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val encB64 = Base64.encodeToString(cipher.doFinal(rawKeyBytes), Base64.NO_WRAP)
        return "${ivB64}:${encB64}"
    }

    private fun unwrapWithAndroidKeystore(wrapped: String): ByteArray? {
        return runCatching {
            val parts = wrapped.split(":", limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val enc = Base64.decode(parts[1], Base64.NO_WRAP)
            val masterKey = getOrCreateKeystoreMasterKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(128, iv))
            cipher.doFinal(enc)
        }.getOrNull()
    }

    companion object {
        private const val PREFIX = "enc:v1:"
    }
}
