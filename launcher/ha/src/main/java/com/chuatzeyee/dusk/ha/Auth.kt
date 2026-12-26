package com.chuatzeyee.dusk.ha

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder

/**
 * Who this app says it is when it signs in. Home Assistant accepts any client id that is a web address with a
 * domain name, and any redirect address on the same scheme and host as the client id: for that case it never
 * fetches a page, so none has to exist. The reserved ending ".invalid" can never be registered by anyone.
 * If a later Home Assistant tightens these rules, these two lines are the only place to change.
 */
object LoginIdentity {
    const val CLIENT_ID: String = "https://dusk.invalid/"
    const val REDIRECT_URI: String = "https://dusk.invalid/signed-in"
}

/** What is kept sealed on the phone: a long lived access token, or the refresh token of a sign in. */
sealed interface Secret {
    val value: String

    class LongLived(override val value: String) : Secret {
        override fun toString(): String = "LongLived"
    }

    class Refresh(override val value: String) : Secret {
        override fun toString(): String = "Refresh"
    }

    /** The text that is sealed. A long lived token is stored bare, as the first version of this screen stored it. */
    fun encoded(): String = when (this) {
        is LongLived -> value
        is Refresh -> REFRESH_MARK + value
    }

    companion object {
        private const val REFRESH_MARK = "refresh:"
        fun decode(stored: String): Secret =
            if (stored.startsWith(REFRESH_MARK)) Refresh(stored.removePrefix(REFRESH_MARK)) else LongLived(stored)
    }
}

/** A short lived access token and how many seconds it is good for. Never printed. */
class Access(val token: String, val expiresInSeconds: Long) {
    override fun toString(): String = "Access"
}

/** `a=b&c=d` for a web form. */
internal fun formOf(vararg fields: Pair<String, String>): String =
    fields.joinToString("&") { (k, v) -> "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}" }

private const val DEFAULT_LIFETIME_S = 1_800L
private val REFUSALS = setOf("invalid_grant", "access_denied", "unauthorized_client", "invalid_client")

/** Reads the answer of `POST /auth/token`. [refreshToken] is only present after the first exchange. */
internal class TokenAnswer(val access: Access, val refreshToken: String?)

internal fun parseTokenAnswer(body: String): TokenAnswer? {
    val o = parseJson(body) as? JsonObject ?: return null
    val token = (o["access_token"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() } ?: return null
    val seconds = (o["expires_in"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: DEFAULT_LIFETIME_S
    val refresh = (o["refresh_token"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
    return TokenAnswer(Access(token, seconds), refresh)
}

/** `POST /auth/token` with `grant_type=refresh_token`. A refusal means the user must sign in again. */
internal fun refreshAccess(transport: Transport, base: String, refreshToken: String): Outcome<Access> {
    val form = formOf("grant_type" to "refresh_token", "refresh_token" to refreshToken, "client_id" to LoginIdentity.CLIENT_ID)
    return when (val answer = transport.send(HttpRequest("POST", "$base/auth/token", null, form, form = true))) {
        is HttpAnswer.Failed -> Outcome.Fail(answer.problem)
        is HttpAnswer.Got -> when {
            answer.code == 200 -> parseTokenAnswer(answer.body)?.let { Outcome.Ok(it.access) } ?: Outcome.Fail(Problem.BAD_ANSWER)
            refusal(answer) -> Outcome.Fail(Problem.SIGN_IN_AGAIN)
            else -> Outcome.Fail(problemOfStatus(answer.code, write = false))
        }
    }
}

private fun refusal(answer: HttpAnswer.Got): Boolean {
    val error = ((parseJson(answer.body) as? JsonObject)?.get("error") as? JsonPrimitive)?.content
    return error in REFUSALS || answer.code == 401
}

/**
 * Hands out the token for a request. A long lived token is simply itself. After a sign in, the short lived access
 * token is kept in memory only, renewed a minute before it runs out and whenever the server answers 401.
 */
class Credentials(
    private val secret: Secret,
    private val transport: Transport,
    private val clock: () -> Long,
    seed: Access? = null,
) {
    private var access: String? = seed?.token
    private var goodUntil: Long = seed?.let { clock() + it.expiresInSeconds * MS - EARLY_MS } ?: 0L

    /** Whether a refused token can be replaced without the user. */
    val renewable: Boolean get() = secret is Secret.Refresh

    @Synchronized
    fun token(base: String): Outcome<String> = when (secret) {
        is Secret.LongLived -> Outcome.Ok(secret.value)
        is Secret.Refresh -> access?.takeIf { clock() < goodUntil }?.let { Outcome.Ok(it) } ?: fetch(base, secret.value)
    }

    /** A token to replace [stale], which the server just refused. Another caller may already have fetched it. */
    @Synchronized
    fun renew(base: String, stale: String): Outcome<String> = when (secret) {
        is Secret.LongLived -> Outcome.Fail(Problem.TOKEN_REFUSED)
        is Secret.Refresh -> access?.takeIf { it != stale && clock() < goodUntil }?.let { Outcome.Ok(it) } ?: fetch(base, secret.value)
    }

    private fun fetch(base: String, refreshToken: String): Outcome<String> = refreshAccess(transport, base, refreshToken).then { fresh ->
        access = fresh.token
        goodUntil = clock() + fresh.expiresInSeconds * MS - EARLY_MS
        Outcome.Ok(fresh.token)
    }

    private companion object {
        const val MS = 1_000L
        const val EARLY_MS = 60_000L
    }
}
