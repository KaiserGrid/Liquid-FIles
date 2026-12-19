package com.example.data.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive Google OAuth tokens (refresh token, optional client secret, pending PKCE verifier)
 * at rest using an Android Keystore AES-256-GCM key.
 */
class SecureTokenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveRefreshToken(token: String?) {
        putEncrypted(KEY_REFRESH_TOKEN, token)
    }

    fun getRefreshToken(): String? = getDecrypted(KEY_REFRESH_TOKEN)

    fun saveClientSecret(secret: String?) {
        putEncrypted(KEY_CLIENT_SECRET, secret?.trim()?.takeIf { it.isNotEmpty() })
    }

    fun getClientSecret(): String? = getDecrypted(KEY_CLIENT_SECRET)

    fun savePendingOAuthPkce(state: String, codeVerifier: String, clientId: String) {
        putEncrypted(KEY_PENDING_STATE, state)
        putEncrypted(KEY_PENDING_VERIFIER, codeVerifier)
        putEncrypted(KEY_PENDING_CLIENT_ID, clientId)
    }

    fun consumePendingOAuthPkce(): Triple<String, String, String>? {
        val state = getDecrypted(KEY_PENDING_STATE)
        val verifier = getDecrypted(KEY_PENDING_VERIFIER)
        val clientId = getDecrypted(KEY_PENDING_CLIENT_ID)
        clearPendingOAuthPkce()
        return if (!state.isNullOrBlank() && !verifier.isNullOrBlank() && !clientId.isNullOrBlank()) {
            Triple(state, verifier, clientId)
        } else null
    }

    fun clearPendingOAuthPkce() {
        prefs.edit()
            .remove(KEY_PENDING_STATE)
            .remove(KEY_PENDING_VERIFIER)
            .remove(KEY_PENDING_CLIENT_ID)
            .apply()
    }

    fun clearTokens() {
        prefs.edit()
            .remove(KEY_REFRESH_TOKEN)
            .apply()
        clearPendingOAuthPkce()
    }

    fun saveSecret(key: String, value: String?) {
        putEncrypted("sec_$key", value)
    }

    fun getSecret(key: String): String? = getDecrypted("sec_$key")

    fun hasAppPin(): Boolean = !getDecrypted("sec_app_pin_hash").isNullOrBlank()

    fun setAppPin(pin: String) {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hash = hashPin(pin, salt)
        putEncrypted("sec_app_pin_salt", saltB64)
        putEncrypted("sec_app_pin_hash", hash)
    }

    fun verifyAppPin(pin: String): Boolean {
        val saltB64 = getDecrypted("sec_app_pin_salt") ?: return false
        val expected = getDecrypted("sec_app_pin_hash") ?: return false
        val salt = runCatching { Base64.decode(saltB64, Base64.NO_WRAP) }.getOrNull() ?: return false
        val actual = hashPin(pin, salt)
        return java.security.MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())
    }

    fun clearAppPin() {
        prefs.edit().remove("sec_app_pin_salt").remove("sec_app_pin_hash").apply()
    }

    private fun hashPin(pin: String, salt: ByteArray): String {
        val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), salt, 12_000, 256)
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun putEncrypted(key: String, value: String?) {
        if (value.isNullOrEmpty()) {
            prefs.edit().remove(key).apply()
            return
        }
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val packed = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, packed, 0, iv.size)
            System.arraycopy(ciphertext, 0, packed, iv.size, ciphertext.size)
            val encoded = Base64.encodeToString(packed, Base64.NO_WRAP)
            prefs.edit().putString(key, encoded).apply()
        }
    }

    private fun getDecrypted(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return runCatching {
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            if (packed.size <= GCM_IV_LENGTH) return null
            val iv = packed.copyOfRange(0, GCM_IV_LENGTH)
            val ciphertext = packed.copyOfRange(GCM_IV_LENGTH, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "liquid_files_drive_oauth_key"
        private const val PREFS_NAME = "liquid_files_secure_drive"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_LENGTH = 128

        private const val KEY_REFRESH_TOKEN = "enc_refresh_token"
        private const val KEY_CLIENT_SECRET = "enc_client_secret"
        private const val KEY_PENDING_STATE = "enc_pending_state"
        private const val KEY_PENDING_VERIFIER = "enc_pending_verifier"
        private const val KEY_PENDING_CLIENT_ID = "enc_pending_client_id"
    }
}
