package com.chuatzeyee.dusk.ha

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** The user's choices. Addresses are stored checked (see [checkAddress]); pins and hidden rooms are server ids. */
@Serializable
data class HaPrefs(
    val address: String = "",
    val awayAddress: String = "",
    val pinned: List<String> = emptyList(),
    val hiddenRooms: List<String> = emptyList(),
    /** The home's own name, as Home Assistant gives it. Empty when not known. */
    val homeName: String = "",
) {
    val addresses: List<String> get() = listOf(address, awayAddress).filter { it.isNotEmpty() }
    fun withPin(key: String): HaPrefs = if (key in pinned) this else copy(pinned = pinned + key)
    fun withoutPin(key: String): HaPrefs = copy(pinned = pinned - key)
    fun hiding(roomId: String): HaPrefs = if (roomId in hiddenRooms) this else copy(hiddenRooms = hiddenRooms + roomId)
    fun showing(roomId: String): HaPrefs = copy(hiddenRooms = hiddenRooms - roomId)
}

/** Text form of [HaPrefs]. Anything unreadable gives the defaults, which means "not set up": the setup page then shows. */
internal fun decodePrefs(text: String?): HaPrefs {
    if (text.isNullOrEmpty()) return HaPrefs()
    return try {
        HaJson.decodeFromString(HaPrefs.serializer(), text)
    } catch (e: SerializationException) {
        HaPrefs()   // a damaged preferences entry: start over at setup rather than crash
    } catch (e: IllegalArgumentException) {
        HaPrefs()   // the same, for values of the wrong shape
    }
}

internal fun encodePrefs(prefs: HaPrefs): String = HaJson.encodeToString(HaPrefs.serializer(), prefs)

/** Where the connection and the user's choices are kept. The screen talks to this, so it can be tested without a phone. */
interface Vault {
    fun prefs(): HaPrefs
    fun savePrefs(value: HaPrefs)
    fun token(): Outcome<String>
    fun saveToken(token: String): Outcome<Unit>
    fun forget()

    /** Changes whenever the address or the sign in is saved again. Never the token itself. */
    fun stamp(): String = prefs().addresses.joinToString(" ") + " " + (token() is Outcome.Ok)

    /** What [token] holds: a long lived token, or the refresh token of a sign in with name and password. */
    fun secret(): Outcome<Secret> = token().then { Outcome.Ok(Secret.decode(it)) }

    /** The saved connection, or the reason there is none. */
    fun connection(): Outcome<Connection> {
        val addresses = prefs().addresses
        if (addresses.isEmpty()) return Outcome.Fail(Problem.NOT_SET_UP)
        return secret().then { Outcome.Ok(Connection(addresses, it)) }
    }
}

/**
 * Settings in SharedPreferences, and the token sealed with an Android Keystore AES-GCM key. The token is never
 * written in the clear and never logged. All calls touch disk or the Keystore: use a background dispatcher.
 */
class HaStore(context: Context) : Vault {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun prefs(): HaPrefs = decodePrefs(prefs.getString(KEY_PREFS, null))

    override fun savePrefs(value: HaPrefs) {
        prefs.edit().putString(KEY_PREFS, encodePrefs(value)).apply()
    }

    /** The sealed token as stored, for noticing that it changed without opening it. */
    fun sealedToken(): String? = prefs.getString(KEY_TOKEN, null)

    override fun stamp(): String = prefs().addresses.joinToString(" ") + " " + sealedToken()

    /** The token, [Problem.NOT_SET_UP] when none is saved, [Problem.TOKEN_LOST] when it cannot be opened any more. */
    override fun token(): Outcome<String> {
        val sealed = sealedToken() ?: return Outcome.Fail(Problem.NOT_SET_UP)
        return key().then { TokenCipher.open(it, sealed) }
    }

    override fun saveToken(token: String): Outcome<Unit> = key().then { TokenCipher.seal(it, token) }.then { sealed ->
        prefs.edit().putString(KEY_TOKEN, sealed).apply()
        Outcome.Ok(Unit)
    }

    /** Forgets the address, the token and its key. Pins and hidden rooms go too: they belong to that home. */
    override fun forget() {
        prefs.edit().clear().apply()
        try {
            KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(KEY_ALIAS)
        } catch (e: GeneralSecurityException) {
            // The sealed token is already gone, so an orphaned key protects nothing. It is replaced on the next save.
        } catch (e: IOException) {
            // As above: the Keystore could not be opened, and there is nothing left for the key to open.
        }
    }

    private fun key(): Outcome<SecretKey> = try {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        Outcome.Ok(existing ?: newKey())
    } catch (e: GeneralSecurityException) {
        Outcome.Fail(Problem.TOKEN_LOST)   // the Keystore refused: the screen asks for the token again
    } catch (e: IOException) {
        Outcome.Fail(Problem.TOKEN_LOST)
    } catch (e: ProviderException) {
        Outcome.Fail(Problem.TOKEN_LOST)
    }

    private fun newKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val FILE = "dusk_ha"
        const val KEY_PREFS = "prefs"
        const val KEY_TOKEN = "token_sealed"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "dusk_ha_token"
        const val KEY_BITS = 256
    }
}
