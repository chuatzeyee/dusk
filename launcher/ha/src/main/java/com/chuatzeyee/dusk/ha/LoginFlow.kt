package com.chuatzeyee.dusk.ha

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** How a step of signing in ended. Every refusal carries the sentence to show and the most likely fix. */
sealed interface LoginResult {
    /** Signed in: the refresh token to keep sealed and the first access token. */
    class SignedIn(val refreshToken: String, val access: Access) : LoginResult {
        override fun toString(): String = "SignedIn"
    }

    /** The account wants a two step code. [wrong] is true when a code was just refused. */
    data class NeedsCode(val flowId: String, val wrong: Boolean) : LoginResult

    /** Not signed in. [startOver] means the name and password must be entered again. */
    data class Refused(val sentence: String, val startOver: Boolean = false) : LoginResult

    /** The server could not be asked at all. */
    data class Trouble(val problem: Problem) : LoginResult
}

/** The sentences of signing in, in one place so they can be checked against the writing rules. */
object LoginWords {
    const val WRONG_PASSWORD = "Wrong name or password. Check capital letters and try again."
    const val WRONG_CODE = "That code was not accepted. Wait for a new one and try again."
    const val TOO_MANY_CODES = "Too many wrong codes. Enter your name and password again."
    const val BLOCKED = "Home Assistant has blocked this phone after too many wrong tries. Whoever looks after it can unblock it."
    const val HOME_ONLY = "This account may only sign in at home. Join your home Wi-Fi and try again."
    const val TOOK_TOO_LONG = "That took too long. Enter your name and password again."
    const val NO_PASSWORDS = "This Home Assistant does not sign people in by name and password. Use an access token instead."
    const val NOT_ACCEPTED = "Home Assistant did not accept this app's sign in. Use an access token instead."
    const val UNEXPECTED = "Home Assistant asked for something this screen does not know. Use an access token instead."
}

/**
 * Home Assistant's own sign in, the same calls its web page makes:
 * `POST /auth/login_flow`, then `POST /auth/login_flow/<flow id>` with the name and password, once more with a two
 * step code when the account has one, and last `POST /auth/token` to turn the result into tokens.
 * Blocking. The password is used for one request and kept nowhere.
 */
class LoginFlow(private val transport: Transport, private val base: String) {

    fun begin(username: String, password: String): LoginResult {
        val start = JsonObject(
            mapOf(
                "client_id" to JsonPrimitive(LoginIdentity.CLIENT_ID),
                "handler" to JsonArray(listOf(JsonPrimitive("homeassistant"), JsonNull)),
                "redirect_uri" to JsonPrimitive(LoginIdentity.REDIRECT_URI),
            ),
        )
        val opened = when (val answer = post("/auth/login_flow", start)) {
            is Posted.Result -> return answer.result
            is Posted.Body -> answer.json
        }
        val flowId = opened.text("flow_id") ?: return LoginResult.Trouble(Problem.BAD_ANSWER)
        if (opened.text("type") != "form") return read(opened, flowId, depth = 0)
        return step(flowId, mapOf("username" to JsonPrimitive(username.trim()), "password" to JsonPrimitive(password)), depth = 0)
    }

    fun code(flowId: String, code: String): LoginResult =
        step(flowId, mapOf("code" to JsonPrimitive(code.filterNot { it.isWhitespace() })), depth = 0)

    private fun step(flowId: String, fields: Map<String, JsonElement>, depth: Int): LoginResult {
        val body = JsonObject(mapOf("client_id" to JsonPrimitive(LoginIdentity.CLIENT_ID)) + fields)
        return when (val answer = post("/auth/login_flow/$flowId", body, inFlow = true)) {
            is Posted.Result -> answer.result
            is Posted.Body -> read(answer.json, flowId, depth)
        }
    }

    private fun read(o: JsonObject, flowId: String, depth: Int): LoginResult {
        val error = (o["errors"] as? JsonObject)?.text("base")
        return when (o.text("type")) {
            "create_entry" -> o.text("result")?.let(::exchange) ?: LoginResult.Trouble(Problem.BAD_ANSWER)
            "abort" -> when (o.text("reason")) {
                "too_many_retry" -> LoginResult.Refused(LoginWords.TOO_MANY_CODES, startOver = true)
                else -> LoginResult.Refused(LoginWords.TOOK_TOO_LONG, startOver = true)
            }
            "form" -> when (o.text("step_id")) {
                "mfa" -> LoginResult.NeedsCode(flowId, wrong = error != null)
                "select_mfa_module" -> firstChoice(o)?.takeIf { depth < MAX_DEPTH }
                    ?.let { step(flowId, mapOf("multi_factor_auth_module" to JsonPrimitive(it)), depth + 1) }
                    ?: LoginResult.Refused(LoginWords.UNEXPECTED)
                "init" -> if (error != null) LoginResult.Refused(LoginWords.WRONG_PASSWORD) else LoginResult.Refused(LoginWords.UNEXPECTED)
                else -> LoginResult.Refused(LoginWords.UNEXPECTED)
            }
            else -> LoginResult.Trouble(Problem.BAD_ANSWER)
        }
    }

    /** The first kind of two step code on offer, when the account has several. */
    private fun firstChoice(o: JsonObject): String? {
        val field = (o["data_schema"] as? JsonArray)?.firstOrNull() as? JsonObject
        return when (val first = (field?.get("options") as? JsonArray)?.firstOrNull()) {
            is JsonArray -> (first.firstOrNull() as? JsonPrimitive)?.content
            is JsonPrimitive -> first.content
            else -> null
        }
    }

    private fun exchange(code: String): LoginResult {
        val form = formOf("grant_type" to "authorization_code", "code" to code, "client_id" to LoginIdentity.CLIENT_ID)
        return when (val answer = transport.send(HttpRequest("POST", "$base/auth/token", null, form, form = true))) {
            is HttpAnswer.Failed -> LoginResult.Trouble(answer.problem)
            is HttpAnswer.Got -> {
                val tokens = if (answer.code == HTTP_OK) parseTokenAnswer(answer.body) else null
                val refresh = tokens?.refreshToken
                when {
                    tokens != null && refresh != null -> LoginResult.SignedIn(refresh, tokens.access)
                    answer.code == HTTP_OK -> LoginResult.Trouble(Problem.BAD_ANSWER)
                    else -> LoginResult.Refused(LoginWords.NOT_ACCEPTED)
                }
            }
        }
    }

    private sealed interface Posted {
        class Body(val json: JsonObject) : Posted
        class Result(val result: LoginResult) : Posted
    }

    private fun post(path: String, body: JsonObject, inFlow: Boolean = false): Posted =
        when (val answer = transport.send(HttpRequest("POST", base + path, null, body.toString()))) {
            is HttpAnswer.Failed -> Posted.Result(LoginResult.Trouble(answer.problem))
            is HttpAnswer.Got -> when {
                answer.code == HTTP_OK -> (parseJson(answer.body) as? JsonObject)?.let { Posted.Body(it) }
                    ?: Posted.Result(LoginResult.Trouble(if (inFlow) Problem.BAD_ANSWER else Problem.NOT_HOME_ASSISTANT))
                else -> Posted.Result(refusalOf(answer, inFlow))
            }
        }

    /** What a status other than 200 means while signing in. */
    private fun refusalOf(answer: HttpAnswer.Got, inFlow: Boolean): LoginResult = when {
        answer.code == HTTP_FORBIDDEN && "Login blocked" in answer.body -> LoginResult.Refused(LoginWords.HOME_ONLY, startOver = true)
        answer.code == HTTP_FORBIDDEN && "redirect" in answer.body.lowercase() -> LoginResult.Refused(LoginWords.NOT_ACCEPTED)
        answer.code == HTTP_FORBIDDEN -> LoginResult.Refused(LoginWords.BLOCKED, startOver = true)
        answer.code == HTTP_NOT_FOUND && inFlow -> LoginResult.Refused(LoginWords.TOOK_TOO_LONG, startOver = true)
        answer.code == HTTP_NOT_FOUND && "handler" in answer.body.lowercase() -> LoginResult.Refused(LoginWords.NO_PASSWORDS)
        answer.code == HTTP_NOT_FOUND -> LoginResult.Trouble(Problem.NOT_HOME_ASSISTANT)
        answer.code == HTTP_BAD_REQUEST && !inFlow -> LoginResult.Refused(LoginWords.NOT_ACCEPTED)
        answer.code == HTTP_BAD_REQUEST -> LoginResult.Refused(LoginWords.TOOK_TOO_LONG, startOver = true)
        answer.code >= HTTP_SERVER_ERROR -> LoginResult.Trouble(Problem.SERVER_TROUBLE)
        else -> LoginResult.Trouble(Problem.BAD_ANSWER)
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private companion object {
        const val HTTP_OK = 200
        const val HTTP_BAD_REQUEST = 400
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
        const val HTTP_SERVER_ERROR = 500
        const val MAX_DEPTH = 2
    }
}
