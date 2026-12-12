package com.plexcinema.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.plexcinema.core.common.AppLogger
import com.plexcinema.domain.repository.SecretStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

private val Context.secretDataStore by preferencesDataStore(name = "plex_cinema_secrets")

/**
 * Speichert Secrets verschlüsselt über Android Keystore AES-256-GCM + DataStore (ADR-006).
 * Verwendet bewusst KEIN deprecated androidx.security:security-crypto.
 */
@Singleton
class SecureStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger
) : SecretStorage {
    private val keyAlias = "plex_cinema_master_aes_gcm"

    override suspend fun putSecret(key: String, plainValue: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainValue.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        context.secretDataStore.edit { prefs ->
            prefs[stringPreferencesKey(key)] = encoded
        }
    }

    override suspend fun getSecret(key: String): String? {
        val raw = context.secretDataStore.data.map { it[stringPreferencesKey(key)] }.first() ?: return null
        return try {
            val parts = raw.split(":", limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (t: Throwable) {
            logger.w("SEC", "Keystore-Entschlüsselung fehlgeschlagen (${t::class.simpleName}); lösche betroffenen Eintrag.")
            clearSecret(key)
            null
        }
    }

    override suspend fun clearSecret(key: String) {
        context.secretDataStore.edit { it.remove(stringPreferencesKey(key)) }
    }

    override suspend fun hasKey(key: String): Boolean =
        context.secretDataStore.data.map { it.contains(stringPreferencesKey(key)) }.first()

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
