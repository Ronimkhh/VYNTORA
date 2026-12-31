package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeyVault(context: Context) {
    private val alias = "ai_motion_secret_vault_key"
    private val vaultDir = File(context.filesDir, "vault").apply { mkdirs() }

    fun saveSecret(id: String, rawValue: String) {
        val clean = rawValue.trim()
        val file = secretFile(id)
        if (clean.isEmpty()) {
            if (file.exists()) file.delete()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        val payload = "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(encrypted, Base64.NO_WRAP)}"
        file.writeText(payload)
    }

    fun readSecret(id: String): String? {
        val file = secretFile(id)
        if (!file.exists()) return null
        return runCatching {
            val parts = file.readText().split(":", limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()
    }

    fun deleteSecret(id: String) {
        val file = secretFile(id)
        if (file.exists()) file.delete()
    }

    fun maskKey(rawValue: String): String {
        val t = rawValue.trim()
        if (t.isEmpty()) return ""
        return if (t.length <= 8) "••••••••" else "${t.take(4)}••••••••${t.takeLast(4)}"
    }

    private fun secretFile(id: String): File {
        val safe = id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        return File(vaultDir, "$safe.enc")
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        keyGen.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return keyGen.generateKey()
    }
}
