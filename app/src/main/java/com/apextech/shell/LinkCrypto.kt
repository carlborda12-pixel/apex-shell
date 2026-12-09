package com.apextech.shell

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado de la vinculación con Apex Deck: AES-256-GCM, nonce de 12 bytes al frente, etiqueta de 16 al final,
 * datos asociados "apexdeck1". Es el mismo formato que usa la PC (desktop/src-tauri/src/link.rs).
 */
object LinkCrypto {
    private val AAD = "apexdeck1".toByteArray()
    private val rnd = SecureRandom()

    fun key(b64url: String): ByteArray = Base64.getUrlDecoder().decode(b64url.trim()).also { require(it.size == 32) { "clave inválida" } }

    fun seal(key: ByteArray, json: String): String {
        val n = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, n))
        c.updateAAD(AAD)
        return Base64.getEncoder().encodeToString(n + c.doFinal(json.toByteArray(Charsets.UTF_8)))
    }

    fun open(key: ByteArray, body: String): String {
        val raw = Base64.getDecoder().decode(body.trim())
        require(raw.size > 28) { "respuesta dañada" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, raw, 0, 12))
        c.updateAAD(AAD)
        return String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }
}
