package com.plexcinema.integrations.plex

import com.google.crypto.tink.subtle.Ed25519Sign
import com.plexcinema.domain.repository.SecretStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream

@Serializable
data class PlexJwk(
    val kty: String = "OKP",
    val crv: String = "Ed25519",
    val x: String,
    val kid: String,
    val alg: String = "EdDSA"
)

@Serializable
private data class DeviceJwtHeader(
    val alg: String = "EdDSA",
    val typ: String = "JWT",
    val kid: String,
    val jwk: PlexJwk
)

@Serializable
private data class DeviceJwtPayload(
    val nonce: String,
    val scope: String,
    val aud: String = "plex.tv",
    val iss: String,
    val iat: Long,
    val exp: Long
)

/**
 * Verwaltet das Ed25519-Schlüsselpaar für den modernen Plex-JWT-Authentifizierungsflow
 * und signiert kurzlebige `deviceJWT`-Challenges ohne GMS-/Firebase-Abhängigkeit.
 */
class PlexJwtSigner(
    private val secretStorage: SecretStorage
) {
    private val json = Json { encodeDefaults = true }

    data class KeyMaterial(
        val jwk: PlexJwk,
        val privateKey: ByteArray
    )

    suspend fun getOrCreateKeyMaterial(): KeyMaterial {
        val savedPrivB64 = secretStorage.getSecret(KEY_PRIVATE)
        val savedPubB64 = secretStorage.getSecret(KEY_PUBLIC)
        if (!savedPrivB64.isNullOrBlank() && !savedPubB64.isNullOrBlank()) {
            val priv = Base64UrlCodec.decode(savedPrivB64)
            val pub = Base64UrlCodec.decode(savedPubB64)
            if (priv.size == 32 && pub.size == 32) {
                return KeyMaterial(
                    jwk = buildJwk(savedPubB64),
                    privateKey = priv
                )
            }
        }

        val pair = Ed25519Sign.KeyPair.newKeyPair()
        val privB64 = Base64UrlCodec.encode(pair.privateKey)
        val pubB64 = Base64UrlCodec.encode(pair.publicKey)
        secretStorage.putSecret(KEY_PRIVATE, privB64)
        secretStorage.putSecret(KEY_PUBLIC, pubB64)
        return KeyMaterial(
            jwk = buildJwk(pubB64),
            privateKey = pair.privateKey
        )
    }

    suspend fun clearKeys() {
        secretStorage.clearSecret(KEY_PRIVATE)
        secretStorage.clearSecret(KEY_PUBLIC)
    }

    fun signDeviceJwt(
        keyMaterial: KeyMaterial,
        clientIdentifier: String,
        nonce: String,
        scope: String = "username,email,friendly_name",
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        ttlSeconds: Long = 300L
    ): String {
        val header = DeviceJwtHeader(
            kid = keyMaterial.jwk.kid,
            jwk = keyMaterial.jwk
        )
        val payload = DeviceJwtPayload(
            nonce = nonce,
            scope = scope,
            iss = clientIdentifier,
            iat = nowEpochSec,
            exp = nowEpochSec + ttlSeconds
        )
        val headerB64 = Base64UrlCodec.encode(json.encodeToString(header).toByteArray(Charsets.UTF_8))
        val payloadB64 = Base64UrlCodec.encode(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
        val signingInput = "$headerB64.$payloadB64"
        val signature = Ed25519Sign(keyMaterial.privateKey).sign(signingInput.toByteArray(Charsets.UTF_8))
        return "$signingInput.${Base64UrlCodec.encode(signature)}"
    }

    private fun buildJwk(pubB64Url: String): PlexJwk = PlexJwk(
        x = pubB64Url,
        kid = "plexflix-${pubB64Url.take(12)}"
    )

    companion object {
        const val KEY_PRIVATE = "plex_ed25519_priv_b64"
        const val KEY_PUBLIC = "plex_ed25519_pub_b64"
    }
}

/**
 * Abhängigkeitsfreier Base64URL-Codec (kompatibel ab API 25 ohne java.util.Base64).
 */
internal object Base64UrlCodec {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            out.append(ALPHABET[b0 ushr 2])
            out.append(ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) out.append(ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            if (hasB2) out.append(ALPHABET[b2 and 0x3F])
            i += 3
        }
        return out.toString()
    }

    fun decode(text: String): ByteArray {
        val clean = text.trim().trimEnd('=')
        if (clean.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream((clean.length * 3) / 4)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            val v = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '-', '+' -> 62
                '_', '/' -> 63
                else -> continue
            }
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }
}
