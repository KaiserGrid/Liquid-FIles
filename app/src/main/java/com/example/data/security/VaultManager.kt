package com.example.data.security

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.data.local.FileDao
import com.example.data.local.VaultItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Biometric-protected AES-256-GCM Encrypted App Vault ("Safe Folder").
 * Stores encrypted `.lvault` blobs inside internal app storage (no system thumbnails).
 */
class VaultManager(
    private val context: Context,
    private val dao: FileDao
) {
    private val vaultDir: File
        get() = File(context.filesDir, "safe_vault").apply {
            mkdirs()
            // Ensure media scanners ignore the vault directory
            val nomedia = File(this, ".nomedia")
            if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        }

    private val decryptedTempDir: File
        get() = File(context.cacheDir, "vault_preview").apply { mkdirs() }

    suspend fun lockFile(sourceFile: File, mimeType: String, deleteOriginal: Boolean = true): Result<VaultItemEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!sourceFile.exists() || !sourceFile.isFile) error("File not found.")
                val id = UUID.randomUUID().toString()
                val encryptedFile = File(vaultDir, "$id.lvault")
                encryptStreamToFile(FileInputStream(sourceFile), encryptedFile)
                val entity = VaultItemEntity(
                    id = id,
                    originalName = sourceFile.name,
                    originalPath = sourceFile.absolutePath,
                    encryptedFilePath = encryptedFile.absolutePath,
                    mimeType = mimeType,
                    sizeBytes = sourceFile.length()
                )
                dao.upsertVaultItem(entity)
                if (deleteOriginal) sourceFile.delete()
                entity
            }
        }

    suspend fun lockUri(uri: Uri): Result<VaultItemEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var name = "vault_item_${System.currentTimeMillis()}"
            var size = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val id = UUID.randomUUID().toString()
            val encryptedFile = File(vaultDir, "$id.lvault")
            resolver.openInputStream(uri)?.use { ins ->
                encryptStreamToFile(ins, encryptedFile)
            } ?: error("Cannot read selected file.")
            val entity = VaultItemEntity(
                id = id,
                originalName = name,
                originalPath = uri.toString(),
                encryptedFilePath = encryptedFile.absolutePath,
                mimeType = mime,
                sizeBytes = if (size > 0L) size else encryptedFile.length()
            )
            dao.upsertVaultItem(entity)
            entity
        }
    }

    suspend fun decryptToTempFile(item: VaultItemEntity): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val enc = File(item.encryptedFilePath)
            if (!enc.exists()) error("Encrypted blob missing.")
            val safeName = item.originalName.replace(Regex("[/\\\\:*?\"<>|]"), "_")
            val out = File(decryptedTempDir, "${item.id}_$safeName")
            decryptFileTo(enc, out)
            out
        }
    }

    suspend fun restoreItem(item: VaultItemEntity, fallbackDir: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val enc = File(item.encryptedFilePath)
            if (!enc.exists()) error("Encrypted blob missing.")
            val target = if (item.originalPath.startsWith("/")) {
                val orig = File(item.originalPath)
                if (orig.parentFile?.exists() == true && orig.parentFile?.canWrite() == true) orig
                else File(fallbackDir, item.originalName)
            } else {
                File(fallbackDir, item.originalName)
            }
            target.parentFile?.mkdirs()
            decryptFileTo(enc, target)
            enc.delete()
            dao.deleteVaultItem(item.id)
            target
        }
    }

    suspend fun deletePermanently(item: VaultItemEntity) = withContext(Dispatchers.IO) {
        runCatching { File(item.encryptedFilePath).delete() }
        dao.deleteVaultItem(item.id)
    }

    fun clearPreviewCache() {
        runCatching { decryptedTempDir.listFiles()?.forEach { it.delete() } }
    }

    private fun encryptStreamToFile(ins: java.io.InputStream, dest: File) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateVaultKey())
        val iv = cipher.iv
        FileOutputStream(dest).use { fos ->
            fos.write(iv.size)
            fos.write(iv)
            CipherOutputStream(fos, cipher).use { cos ->
                ins.copyTo(cos, 64 * 1024)
            }
        }
    }

    private fun decryptFileTo(enc: File, dest: File) {
        FileInputStream(enc).use { fis ->
            val ivLen = fis.read()
            if (ivLen <= 0 || ivLen > 32) error("Corrupted vault header.")
            val iv = ByteArray(ivLen)
            if (fis.read(iv) != ivLen) error("Truncated vault IV.")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateVaultKey(), GCMParameterSpec(128, iv))
            CipherInputStream(fis, cipher).use { cis ->
                FileOutputStream(dest).use { fos ->
                    cis.copyTo(fos, 64 * 1024)
                }
            }
        }
    }

    private fun getOrCreateVaultKey(): SecretKey {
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
        private const val KEY_ALIAS = "liquid_files_vault_aes256_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun canAuthenticateBiometric(context: Context): Boolean {
            val mgr = BiometricManager.from(context)
            val res = mgr.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            return res == BiometricManager.BIOMETRIC_SUCCESS
        }

        fun showBiometricPrompt(
            activity: FragmentActivity,
            title: String,
            subtitle: String,
            onSuccess: () -> Unit,
            onError: (String) -> Unit
        ) {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        onError(errString.toString())
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
            prompt.authenticate(info)
        }
    }
}
