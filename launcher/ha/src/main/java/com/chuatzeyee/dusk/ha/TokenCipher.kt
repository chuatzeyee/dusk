package com.chuatzeyee.dusk.ha

import java.security.GeneralSecurityException
import java.security.ProviderException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-GCM sealing of the access token. The key comes from the caller (on the phone, an Android Keystore key that
 * never leaves secure hardware), so this part is plain Java crypto and can be tested off the device.
 * The sealed form is base64 of: one byte with the nonce length, the nonce, the ciphertext with its tag.
 */
object TokenCipher {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val MIN_NONCE = 12
    private const val MAX_NONCE = 16

    /** Seals [plain]. The cipher picks a fresh random nonce each time, as the Keystore requires. */
    fun seal(key: SecretKey, plain: String): Outcome<String> = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val nonce = cipher.iv
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Outcome.Ok(Base64.getEncoder().encodeToString(byteArrayOf(nonce.size.toByte()) + nonce + sealed))
    } catch (e: GeneralSecurityException) {
        Outcome.Fail(Problem.TOKEN_LOST)   // the key is gone or unusable: the user is asked for the token again
    } catch (e: ProviderException) {
        Outcome.Fail(Problem.TOKEN_LOST)   // the Keystore itself failed: same answer, ask again
    }

    /** Opens what [seal] made. Anything tampered with, cut short or sealed with another key is a [Problem.TOKEN_LOST]. */
    fun open(key: SecretKey, sealed: String): Outcome<String> {
        val bytes = try {
            Base64.getDecoder().decode(sealed)
        } catch (e: IllegalArgumentException) {
            return Outcome.Fail(Problem.TOKEN_LOST)   // not base64: the stored value is damaged
        }
        val nonceSize = bytes.firstOrNull()?.toInt() ?: return Outcome.Fail(Problem.TOKEN_LOST)
        if (nonceSize !in MIN_NONCE..MAX_NONCE || bytes.size <= 1 + nonceSize) return Outcome.Fail(Problem.TOKEN_LOST)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 1, nonceSize))
            Outcome.Ok(String(cipher.doFinal(bytes, 1 + nonceSize, bytes.size - 1 - nonceSize), Charsets.UTF_8))
        } catch (e: GeneralSecurityException) {
            Outcome.Fail(Problem.TOKEN_LOST)   // wrong key or changed bytes: never guess at a token
        } catch (e: ProviderException) {
            Outcome.Fail(Problem.TOKEN_LOST)   // the Keystore itself failed: ask for the token again
        }
    }
}
