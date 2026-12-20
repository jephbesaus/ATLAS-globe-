package com.atlasglobe.app.connect

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Protège une configuration copiée : seule l'application Atlas Globe sait la relire (AES-GCM). Le texte protégé commence par « atlas1: ». */
object AtlasVault {
    private const val PREFIX = "atlas1:"
    private const val FLAGS = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    private fun key() = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest("AtlasGlobe.vault.v1.k3y".toByteArray()), "AES")

    fun seal(plain: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return PREFIX + Base64.encodeToString(iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), FLAGS)
    }

    /** @return le texte en clair, ou null si ce n'est pas une configuration protégée Atlas. */
    fun open(text: String): String? {
        val t = text.trim(); if (!t.startsWith(PREFIX)) return null
        return runCatching {
            val raw = Base64.decode(t.removePrefix(PREFIX), FLAGS)
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            String(c.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
        }.getOrNull()
    }
}
