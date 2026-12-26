package com.chuatzeyee.dusk.ha

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.atomic.AtomicInteger

/** Where and how to reach the server. [addresses] are checked bases, home first, then the away one if any. */
class Connection(val addresses: List<String>, val secret: Secret) {
    /** A connection by long lived access token. */
    constructor(addresses: List<String>, token: String) : this(addresses, Secret.LongLived(token))

    override fun toString(): String = "Connection(${addresses.size} addresses)"
}

private const val HTTP_OK = 200
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_FORBIDDEN = 403
private const val HTTP_NOT_FOUND = 404

/**
 * Home Assistant's official REST API: `GET /api/`, `GET /api/states`, `POST /api/template`,
 * `POST /api/services/<domain>/<service>`. Blocking; call from a background dispatcher.
 *
 * Reads try the address that worked last and move to the other one when nothing useful answered. A service call is
 * only sent again elsewhere when the first address could not be reached at all, so a slow answer never toggles twice.
 */
class HaApi(
    private val connection: Connection,
    private val transport: Transport,
    clock: () -> Long = { System.nanoTime() / 1_000_000L },
    seed: Access? = null,
) {
    private val preferred = AtomicInteger(0)
    private val credentials = Credentials(connection.secret, transport, clock, seed)

    /** True while the address in use is not the first one, that is the away address. */
    val usingAway: Boolean get() = preferred.get() > 0

    fun ping(): Outcome<Unit> = read { base -> pingAt(base) }

    fun states(): Outcome<List<Entity>> = read { base ->
        get(base, "/api/states").then(::parseStates)
    }

    /**
     * A picture from the server itself: a camera still (`/api/camera_proxy/<entity id>`) or the art an entity offers.
     * Only a path on the server is asked for, with the token; an address elsewhere is never followed. Null when
     * there is no picture to be had, which the screen draws as a placeholder.
     */
    fun picture(path: String): ByteArray? {
        if (!path.startsWith("/") || path.startsWith("//")) return null
        val base = connection.addresses.getOrNull(preferred.get()) ?: return null
        val token = (credentials.token(base) as? Outcome.Ok)?.value ?: return null
        return transport.bytes(HttpRequest("GET", base + path, token))
    }

    /** The home's own name from `GET /api/config`, or null when the server gives none. */
    fun homeName(): Outcome<String?> = read { base ->
        get(base, "/api/config").then { body ->
            val name = ((parseJson(body) as? JsonObject)?.get("location_name") as? JsonPrimitive)?.takeIf { it.isString }?.content
            Outcome.Ok(name?.trim()?.takeIf { it.isNotEmpty() })
        }
    }

    /** The rooms, asked with the full template first and the basic one when the server cannot render that. */
    fun areas(): Outcome<AreasPayload> = read { base ->
        when (val full = template(base, AREAS_TEMPLATE).then(::parseAreas)) {
            is Outcome.Ok -> full
            is Outcome.Fail ->
                if (full.problem == Problem.CANNOT_DO || full.problem == Problem.BAD_ANSWER) {
                    template(base, AREAS_TEMPLATE_BASIC).then(::parseAreas)
                } else {
                    full
                }
        }
    }

    fun call(call: ServiceCall): Outcome<Unit> {
        val path = "/api/services/${call.domain}/${call.service}"
        return across(onlyIfUnreached = true) { base ->
            when (val answer = send(base, "POST", path, call.body())) {
                is HttpAnswer.Failed -> Outcome.Fail(answer.problem)
                is HttpAnswer.Got -> if (answer.code == HTTP_OK) Outcome.Ok(Unit) else Outcome.Fail(problemOfStatus(answer.code, write = true))
            }
        }
    }

    private fun pingAt(base: String): Outcome<Unit> = get(base, "/api/").then { body ->
        if (looksLikeHomeAssistant(body)) Outcome.Ok(Unit) else Outcome.Fail(Problem.NOT_HOME_ASSISTANT)
    }

    /**
     * Rendering a template is for administrators only, and the server says 401 to anyone else. That is not a stale
     * token, so this one request is never renewed: the caller lists the home without rooms instead.
     */
    private fun template(base: String, template: String): Outcome<String> {
        val body = JsonObject(mapOf("template" to JsonPrimitive(template))).toString()
        return when (val answer = send(base, "POST", "/api/template", body, renew = false)) {
            is HttpAnswer.Failed -> Outcome.Fail(answer.problem)
            is HttpAnswer.Got -> if (answer.code == HTTP_OK) Outcome.Ok(answer.body) else Outcome.Fail(problemOfStatus(answer.code, write = true))
        }
    }

    private fun get(base: String, path: String): Outcome<String> =
        when (val answer = send(base, "GET", path, null)) {
            is HttpAnswer.Failed -> Outcome.Fail(answer.problem)
            is HttpAnswer.Got -> if (answer.code == HTTP_OK) Outcome.Ok(answer.body) else Outcome.Fail(problemOfStatus(answer.code, write = false))
        }

    /**
     * One authorised request. After a sign in, a 401 means the short lived token ran out: a new one is fetched and the
     * request is made once more (a 401 means nothing was done, so asking again is safe). A second 401 means the
     * sign in itself is no longer accepted.
     */
    private fun send(base: String, method: String, path: String, body: String?, renew: Boolean = true): HttpAnswer {
        val token = when (val current = credentials.token(base)) {
            is Outcome.Fail -> return HttpAnswer.Failed(current.problem)
            is Outcome.Ok -> current.value
        }
        val answer = transport.send(HttpRequest(method, base + path, token, body))
        if (!renew || !credentials.renewable || (answer as? HttpAnswer.Got)?.code != HTTP_UNAUTHORIZED) return answer
        return when (val fresh = credentials.renew(base, token)) {
            is Outcome.Fail -> HttpAnswer.Failed(fresh.problem)
            is Outcome.Ok -> {
                val again = transport.send(HttpRequest(method, base + path, fresh.value, body))
                if ((again as? HttpAnswer.Got)?.code == HTTP_UNAUTHORIZED) HttpAnswer.Failed(Problem.SIGN_IN_AGAIN) else again
            }
        }
    }

    private fun <T> read(ask: (String) -> Outcome<T>): Outcome<T> = across(onlyIfUnreached = false, ask)

    private fun <T> across(onlyIfUnreached: Boolean, ask: (String) -> Outcome<T>): Outcome<T> {
        val bases = connection.addresses
        if (bases.isEmpty()) return Outcome.Fail(Problem.NOT_SET_UP)
        val start = preferred.get().coerceIn(0, bases.lastIndex)
        var first: Outcome.Fail? = null
        for (offset in bases.indices) {
            val index = (start + offset) % bases.size
            when (val result = ask(bases[index])) {
                is Outcome.Ok -> { preferred.set(index); return result }
                is Outcome.Fail -> {
                    first = first ?: result
                    val tryNext = if (onlyIfUnreached) result.problem == Problem.UNREACHABLE else result.problem.worthAnotherAddress
                    if (!tryNext) return result
                }
            }
        }
        return first ?: Outcome.Fail(Problem.UNREACHABLE)
    }
}

/** What a status other than 200 means. A redirect or a 404 on the API means some other web server answered. */
internal fun problemOfStatus(code: Int, write: Boolean): Problem = when {
    code == HTTP_UNAUTHORIZED -> Problem.TOKEN_REFUSED
    code == HTTP_FORBIDDEN -> Problem.NOT_ALLOWED
    code == HTTP_NOT_FOUND -> if (write) Problem.CANNOT_DO else Problem.NOT_HOME_ASSISTANT
    code in 300..399 -> Problem.NOT_HOME_ASSISTANT
    code in 400..499 -> if (write) Problem.CANNOT_DO else Problem.BAD_ANSWER
    code >= 500 -> Problem.SERVER_TROUBLE
    else -> Problem.BAD_ANSWER
}

/**
 * States and rooms as one picture. Rooms that cannot be read are not a failure: the home is then listed without
 * them, with a note. The states came back with this token, so a refusal for rooms means it is not an administrator's.
 */
fun snapshotOf(entities: List<Entity>, areas: Outcome<AreasPayload>): Snapshot = when (areas) {
    is Outcome.Ok -> Snapshot(entities, areas.value.areas, areas.value.important)
    is Outcome.Fail -> Snapshot(entities, areasNote = areasNoteFor(areas.problem))
}

internal fun areasNoteFor(problem: Problem): String = when (problem) {
    Problem.NOT_ALLOWED, Problem.TOKEN_REFUSED -> "Rooms need a token from an administrator, so everything is listed together."
    else -> "Rooms could not be read just now, so everything is listed together."
}
