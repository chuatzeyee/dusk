package com.chuatzeyee.dusk.deck

import com.chuatzeyee.deck.core.validateHost
import com.chuatzeyee.deck.ssh.SshjSetup
import com.chuatzeyee.deck.ssh.sshFingerprint
import com.hierynomus.sshj.userauth.keyprovider.OpenSSHKeyV1KeyFile
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.KeyType
import java.io.StringReader
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Base64

/** A setup file is a few hundred bytes. Anything over this is not one. */
const val MAX_SETUP_BYTES: Int = 64 * 1024
const val SETUP_VERSION: Int = 1
private const val DEFAULT_PORT = 22
private const val MAX_NAME = 40
private const val OPENSSH_BEGIN = "-----BEGIN OPENSSH PRIVATE KEY-----"
private const val OPENSSH_END = "-----END OPENSSH PRIVATE KEY-----"
private const val OPENSSH_MAGIC = "openssh-key-v1\u0000"
private const val ED25519 = "ssh-ed25519"
private const val MAX_FIELD = 1 shl 20

/**
 * Everything a valid setup file says. [pinnedHostKey] is the server's own key as the fingerprint
 * Deckie pins (`SHA256:...`), or `null` when the file did not carry one.
 */
class SetupFile(
    val name: String,
    val address: String,
    val port: Int,
    val user: String,
    val pinnedHostKey: String?,
    val privateKey: String,
) {
    /** Never prints the key: this object may end up in a log line or a test failure. */
    override fun toString(): String = "SetupFile(name=$name, address=$address, port=$port, user=$user, key hidden)"
}

/** What reading a setup file came to: the file, or one sentence saying what is wrong with it. */
sealed interface SetupParse {
    class Ok(val file: SetupFile) : SetupParse
    data class Bad(val sentence: String) : SetupParse
}

private class Reject(val sentence: String) : Exception(sentence)

private fun reject(sentence: String): Nothing = throw Reject(sentence)

/**
 * Reads and checks a setup file, changing nothing. The file is JSON:
 * `{"dusk_setup": 1, "host": ..., "user": ..., "private_key": ..., "name": ..., "port": ..., "host_key": ...}`
 * where `name` (defaults to the host), `port` (defaults to 22) and `host_key` are optional and
 * unknown fields are ignored. Every field present is validated; the first problem found is
 * returned as a sentence for the user.
 */
fun parseSetupFile(bytes: ByteArray): SetupParse = try {
    SetupParse.Ok(read(bytes))
} catch (e: Reject) {
    SetupParse.Bad(e.sentence)
}

private fun read(bytes: ByteArray): SetupFile {
    if (bytes.size > MAX_SETUP_BYTES) reject("That file is too big to be a setup file.")
    val fields = jsonObject(decodeUtf8(bytes))
    checkVersion(fields["dusk_setup"])
    val address = string(fields, "host") ?: reject("The setup file has no server address in it.")
    val user = string(fields, "user") ?: reject("The setup file has no login name in it.")
    val privateKey = string(fields, "private_key") ?: reject("The setup file has no key in it.")
    val port = port(fields["port"])
    val name = string(fields, "name")?.trim()?.ifEmpty { null } ?: address.take(MAX_NAME)
    val errors = validateHost(name, address, port.toString(), user)
    if ("address" in errors) reject("The server address in the setup file is not a hostname or an IP address. It cannot have spaces or start with ssh://.")
    if ("user" in errors) reject("The login name in the setup file is not one a server would accept.")
    if ("name" in errors) reject("The name in the setup file is longer than $MAX_NAME characters.")
    privateKeyProblem(privateKey)?.let { reject(it) }
    val hostKey = fields["host_key"]?.takeUnless { it is JsonNull }
    val pin = hostKey?.let { element ->
        val line = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
        line?.let(::hostKeyPin) ?: reject("The server's own key in the setup file cannot be read.")
    }
    return SetupFile(name, address, port, user, pin, privateKey)
}

private fun decodeUtf8(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()
} catch (e: CharacterCodingException) {
    reject("That is not a setup file. Choose the one called dusk-setup.json.")
}

private fun jsonObject(text: String): JsonObject {
    val element = try {
        Json.parseToJsonElement(text)
    } catch (e: SerializationException) {
        reject("That is not a setup file. Choose the one called dusk-setup.json.")
    }
    return element as? JsonObject ?: reject("That is not a setup file. Choose the one called dusk-setup.json.")
}

private fun checkVersion(element: JsonElement?) {
    val version = (element as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        ?: reject("That is not a setup file. Choose the one called dusk-setup.json.")
    if (version != SETUP_VERSION) reject("This setup file was made for a different version. Make a new one on the server.")
}

private fun string(fields: JsonObject, key: String): String? =
    (fields[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

private fun port(element: JsonElement?): Int {
    if (element == null || element is JsonNull) return DEFAULT_PORT
    val port = (element as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
    return port?.takeIf { it in 1..65535 } ?: reject("The port in the setup file is not a number from 1 to 65535.")
}

private const val WRONG_KIND = "The key in the setup file is not a kind this phone can use. It has to be an ed25519 key without a passphrase."
private const val DAMAGED = "The key in the setup file is damaged. Make a new setup file on the server."

/**
 * The sentence for a private key this phone cannot use, or `null` when [pem] is what the engine's
 * key store accepts from a setup file: an OpenSSH format ed25519 key with no passphrase. The
 * header is read first so the sentence can say which rule was broken; the engine's own parser then
 * has the last word.
 */
internal fun privateKeyProblem(pem: String): String? {
    if (OPENSSH_BEGIN !in pem || OPENSSH_END !in pem) return if ("PRIVATE KEY" in pem) WRONG_KIND else DAMAGED
    val body = pem.substringAfter(OPENSSH_BEGIN).substringBefore(OPENSSH_END).filterNot { it.isWhitespace() }
    return try {
        val buffer = ByteBuffer.wrap(Base64.getDecoder().decode(body))
        val magic = ByteArray(OPENSSH_MAGIC.length).also { buffer.get(it) }
        if (String(magic, Charsets.US_ASCII) != OPENSSH_MAGIC) return DAMAGED
        val cipher = String(field(buffer), Charsets.US_ASCII)
        if (cipher != "none") return "The key in the setup file is locked with a passphrase. Make a new setup file with a key that has none."
        field(buffer) // kdf name
        field(buffer) // kdf options
        buffer.int // number of keys
        val type = String(field(ByteBuffer.wrap(field(buffer))), Charsets.US_ASCII)
        if (type != ED25519) WRONG_KIND else engineProblem(pem)
    } catch (e: IllegalArgumentException) {
        DAMAGED
    } catch (e: BufferUnderflowException) {
        DAMAGED
    }
}

/** One length prefixed field of the OpenSSH wire format. */
private fun field(buffer: ByteBuffer): ByteArray {
    val length = buffer.int
    require(length in 0..MAX_FIELD && length <= buffer.remaining()) { "field length out of range" }
    return ByteArray(length).also { buffer.get(it) }
}

/** Parses [pem] exactly as the key store will, so a file that passes here cannot fail there. */
private fun engineProblem(pem: String): String? = try {
    SshjSetup.ensure()
    val key = OpenSSHKeyV1KeyFile().apply { init(StringReader(pem)) }
    if (KeyType.fromKey(key.public) == KeyType.ED25519 && key.private != null) null else WRONG_KIND
} catch (e: Exception) {
    // sshj reports a truncated or corrupt key with several unrelated exception types. None carries key material.
    DAMAGED
}

/**
 * The fingerprint Deckie pins for a public host key [line] such as `ssh-ed25519 AAAA... comment`
 * (what `/etc/ssh/ssh_host_ed25519_key.pub` holds), or `null` when the line is not a public key.
 * It is computed by the same function the connection uses on the key a server presents.
 */
internal fun hostKeyPin(line: String): String? {
    val parts = line.trim().split(Regex("\\s+"))
    if (parts.size < 2) return null
    return try {
        SshjSetup.ensure()
        val key = Buffer.PlainBuffer(Base64.getDecoder().decode(parts[1])).readPublicKey()
        sshFingerprint(key).takeIf { KeyType.fromKey(key).toString() == parts[0] }
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: Buffer.BufferException) {
        null
    } catch (e: java.security.GeneralSecurityException) {
        null
    }
}
