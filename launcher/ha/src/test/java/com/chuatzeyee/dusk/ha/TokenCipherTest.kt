package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.Base64
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** The sealing itself, with a plain AES key standing in for the Android Keystore key. */
class TokenCipherTest {
    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val key = newKey()
    private val token = "a.made.up-token_for-tests.0123456789"

    private fun seal(text: String) = (TokenCipher.seal(key, text) as Outcome.Ok).value

    @Test fun `a sealed token opens to the same token`() {
        assertEquals(Outcome.Ok(token), TokenCipher.open(key, seal(token)))
        assertEquals(Outcome.Ok(""), TokenCipher.open(key, seal("")))
    }

    @Test fun `the sealed form does not contain the token`() {
        val sealed = seal(token)
        assertFalse(sealed.contains(token))
        assertFalse(String(Base64.getDecoder().decode(sealed), Charsets.ISO_8859_1).contains(token))
    }

    @Test fun `sealing twice gives different text, a fresh nonce each time`() {
        assertNotEquals(seal(token), seal(token))
    }

    @Test fun `another key cannot open it`() {
        assertEquals(Outcome.Fail(Problem.TOKEN_LOST), TokenCipher.open(newKey(), seal(token)))
    }

    @Test fun `changed, cut or nonsense text is refused, never guessed at`() {
        val bytes = Base64.getDecoder().decode(seal(token))
        val flipped = bytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
        val lost = Outcome.Fail(Problem.TOKEN_LOST)
        assertEquals(lost, TokenCipher.open(key, Base64.getEncoder().encodeToString(flipped)))
        assertEquals(lost, TokenCipher.open(key, Base64.getEncoder().encodeToString(bytes.copyOf(10))))
        assertEquals(lost, TokenCipher.open(key, Base64.getEncoder().encodeToString(bytes.copyOf(13))))
        assertEquals(lost, TokenCipher.open(key, ""))
        assertEquals(lost, TokenCipher.open(key, "not base64 at all!"))
        assertEquals(lost, TokenCipher.open(key, Base64.getEncoder().encodeToString(byteArrayOf(99, 1, 2, 3))))
    }

    @Test fun `preferences survive a round trip and damage means not set up`() {
        val prefs = HaPrefs("http://homeassistant.local:8123", "https://away.example.org", listOf("light.a"), listOf("study"))
        assertEquals(prefs, decodePrefs(encodePrefs(prefs)))
        assertEquals(HaPrefs(), decodePrefs(null))
        assertEquals(HaPrefs(), decodePrefs(""))
        assertEquals(HaPrefs(), decodePrefs("{not json"))
        assertEquals(HaPrefs(), decodePrefs("""{"pinned":"wrong shape"}"""))
        assertEquals(HaPrefs(address = "http://x"), decodePrefs("""{"address":"http://x","future":true}"""))
        assertEquals(listOf("http://homeassistant.local:8123", "https://away.example.org"), prefs.addresses)
        assertEquals(listOf("light.a", "lock.b"), prefs.withPin("lock.b").withPin("light.a").pinned)
        assertEquals(emptyList<String>(), prefs.withoutPin("light.a").pinned)
        assertEquals(listOf("study", "hall"), prefs.hiding("hall").hiding("study").hiddenRooms)
        assertEquals(emptyList<String>(), prefs.showing("study").hiddenRooms)
    }
}
