package com.chuatzeyee.dusk.deck

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupFileTest {
    private fun file(vararg changes: Pair<String, Any?>): ByteArray {
        val fields = linkedMapOf<String, Any?>(
            "dusk_setup" to 1, "name" to "My server", "host" to "203.0.113.5", "port" to 22, "user" to "someone",
            "host_key" to KeyFixtures.HOST_KEY_LINE, "private_key" to KeyFixtures.ED25519,
        )
        changes.forEach { (key, value) -> if (value === REMOVE) fields.remove(key) else fields[key] = value }
        return buildJsonObject {
            fields.forEach { (key, value) ->
                when (value) {
                    null -> put(key, JsonNull)
                    is Int -> put(key, value)
                    is Double -> put(key, value)
                    is Boolean -> put(key, value)
                    else -> put(key, JsonPrimitive(value.toString()))
                }
            }
        }.toString().toByteArray()
    }

    private fun ok(bytes: ByteArray): SetupFile = (parseSetupFile(bytes) as SetupParse.Ok).file
    private fun bad(bytes: ByteArray): String = (parseSetupFile(bytes) as SetupParse.Bad).sentence

    @Test
    fun `a valid file gives the server, its pinned key and the private key`() {
        val setup = ok(file())
        assertEquals("My server", setup.name)
        assertEquals("203.0.113.5", setup.address)
        assertEquals(22, setup.port)
        assertEquals("someone", setup.user)
        assertEquals(KeyFixtures.HOST_KEY_FINGERPRINT, setup.pinnedHostKey)
        assertEquals(KeyFixtures.ED25519, setup.privateKey)
    }

    @Test
    fun `name, port and host key are optional and unknown fields are ignored`() {
        val setup = ok(file("name" to REMOVE, "port" to REMOVE, "host_key" to REMOVE, "made_by" to "helper 1.0"))
        assertEquals("203.0.113.5", setup.name)
        assertEquals(22, setup.port)
        assertNull(setup.pinnedHostKey)
        assertNull(ok(file("host_key" to null)).pinnedHostKey)
    }

    @Test
    fun `hostnames and other ports are accepted`() {
        val setup = ok(file("host" to "dev.example.com", "port" to 2222))
        assertEquals("dev.example.com", setup.address)
        assertEquals(2222, setup.port)
    }

    @Test
    fun `the private key never appears when the file is printed`() {
        val printed = ok(file()).toString()
        assertFalse(printed.contains("PRIVATE KEY"))
        assertTrue(printed.contains("key hidden"))
    }

    @Test
    fun `a wrong or missing version is refused`() {
        assertEquals("This setup file was made for a different version. Make a new one on the server.", bad(file("dusk_setup" to 2)))
        assertTrue(bad(file("dusk_setup" to REMOVE)).startsWith("That is not a setup file."))
        assertTrue(bad(file("dusk_setup" to "1")).startsWith("That is not a setup file."))
    }

    @Test
    fun `each missing field is named`() {
        assertEquals("The setup file has no server address in it.", bad(file("host" to REMOVE)))
        assertEquals("The setup file has no login name in it.", bad(file("user" to REMOVE)))
        assertEquals("The setup file has no key in it.", bad(file("private_key" to REMOVE)))
        assertEquals("The setup file has no server address in it.", bad(file("host" to "  ")))
    }

    @Test
    fun `a bad port is refused`() {
        val sentence = "The port in the setup file is not a number from 1 to 65535."
        assertEquals(sentence, bad(file("port" to 0)))
        assertEquals(sentence, bad(file("port" to 70000)))
        assertEquals(sentence, bad(file("port" to "22")))
        assertEquals(sentence, bad(file("port" to 22.5)))
    }

    @Test
    fun `a host with spaces or a scheme is refused`() {
        assertTrue(bad(file("host" to "my server")).startsWith("The server address in the setup file is not a hostname"))
        assertTrue(bad(file("host" to "ssh://203.0.113.5")).startsWith("The server address in the setup file is not a hostname"))
        assertTrue(bad(file("host" to "203.0.113.5:22")).startsWith("The server address in the setup file is not a hostname"))
        assertTrue(bad(file("host" to " 203.0.113.5")).startsWith("The server address in the setup file is not a hostname"))
    }

    @Test
    fun `a login name a server would not take is refused`() {
        assertEquals("The login name in the setup file is not one a server would accept.", bad(file("user" to "Some One")))
        assertEquals("The login name in the setup file is not one a server would accept.", bad(file("user" to "me; rm -rf")))
    }

    @Test
    fun `a name that is too long is refused`() {
        assertEquals("The name in the setup file is longer than 40 characters.", bad(file("name" to "x".repeat(41))))
    }

    @Test
    fun `an RSA key is refused with what is supported`() {
        val sentence = "The key in the setup file is not a kind this phone can use. It has to be an ed25519 key without a passphrase."
        assertEquals(sentence, bad(file("private_key" to KeyFixtures.RSA)))
        assertEquals(sentence, bad(file("private_key" to KeyFixtures.RSA_PEM_HEAD)))
    }

    @Test
    fun `a key locked with a passphrase is refused`() {
        assertEquals(
            "The key in the setup file is locked with a passphrase. Make a new setup file with a key that has none.",
            bad(file("private_key" to KeyFixtures.ED25519_ENCRYPTED)),
        )
    }

    @Test
    fun `a damaged key is refused`() {
        val damaged = "The key in the setup file is damaged. Make a new setup file on the server."
        val lines = KeyFixtures.ED25519.lines()
        assertEquals(damaged, bad(file("private_key" to (lines.take(3) + lines.takeLast(2)).joinToString("\n"))))
        assertEquals(damaged, bad(file("private_key" to "not a key at all")))
        assertEquals(damaged, bad(file("private_key" to "-----BEGIN OPENSSH PRIVATE KEY-----\n!!!!\n-----END OPENSSH PRIVATE KEY-----\n")))
    }

    @Test
    fun `a host key that is not a public key line is refused`() {
        val sentence = "The server's own key in the setup file cannot be read."
        assertEquals(sentence, bad(file("host_key" to "ssh-ed25519")))
        assertEquals(sentence, bad(file("host_key" to "ssh-ed25519 not-base64!")))
        assertEquals(sentence, bad(file("host_key" to KeyFixtures.HOST_KEY_FINGERPRINT)))
        assertEquals("the type word must match the key", sentence, bad(file("host_key" to KeyFixtures.HOST_KEY_LINE.replace("ssh-ed25519", "ssh-rsa"))))
        assertEquals(sentence, bad(file("host_key" to 5)))
    }

    @Test
    fun `the host key pin is exactly what ssh-keygen prints, with or without a comment`() {
        assertEquals(KeyFixtures.HOST_KEY_FINGERPRINT, hostKeyPin(KeyFixtures.HOST_KEY_LINE))
        assertEquals(KeyFixtures.HOST_KEY_FINGERPRINT, hostKeyPin("  " + KeyFixtures.HOST_KEY_LINE.split(" ").take(2).joinToString("   ") + "\n"))
        assertTrue(hostKeyPin(KeyFixtures.RSA_PUBLIC_LINE).orEmpty().startsWith("SHA256:"))
    }

    @Test
    fun `junk that is not JSON is refused`() {
        val sentence = "That is not a setup file. Choose the one called dusk-setup.json."
        assertEquals(sentence, bad("hello".toByteArray()))
        assertEquals(sentence, bad(ByteArray(0)))
        assertEquals(sentence, bad("[1, 2]".toByteArray()))
        assertEquals(sentence, bad(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x41)))
        assertEquals(sentence, bad(KeyFixtures.ED25519.toByteArray()))
    }

    @Test
    fun `an oversized file is refused before it is read`() {
        assertEquals("That file is too big to be a setup file.", bad(ByteArray(MAX_SETUP_BYTES + 1) { ' '.code.toByte() }))
        val padded = String(file()).replaceFirst("{", "{" + " ".repeat(MAX_SETUP_BYTES - file().size))
        assertEquals(MAX_SETUP_BYTES, padded.toByteArray().size)
        assertEquals("My server", ok(padded.toByteArray()).name)
    }

    private companion object {
        val REMOVE = Any()
    }
}
