package com.chuatzeyee.dusk.ha

/** Made up homes for the tests. No name, id or address here belongs to a real household. */

fun light(id: String, on: Boolean, name: String = nameFromId("light.$id"), group: Boolean = false) =
    Entity("light.$id", if (on) "on" else "off", name, isGroup = group)

fun lock(id: String, state: String, name: String = nameFromId("lock.$id")) = Entity("lock.$id", state, name)

fun person(id: String, home: Boolean, name: String = nameFromId("person.$id")) =
    Entity("person.$id", if (home) "home" else "not_home", name)

fun routine(id: String, name: String, running: Boolean = false) = Entity("script.routine_$id", if (running) "on" else "off", name)

fun houseMode(current: String) = Entity(HOUSE_MODE_ID, current, "House mode", options = listOf("Home", "Away", "Night"))

fun sensor(id: String, state: String, deviceClass: String?, unit: String? = null, name: String = nameFromId("sensor.$id")) =
    Entity("sensor.$id", state, name, deviceClass = deviceClass, unit = unit)

fun binary(id: String, on: Boolean, deviceClass: String?, name: String = nameFromId("binary_sensor.$id")) =
    Entity("binary_sensor.$id", if (on) "on" else "off", name, deviceClass = deviceClass)

fun climate(id: String, state: String, target: Double? = null, current: Double? = null, name: String = nameFromId("climate.$id")) =
    Entity("climate.$id", state, name, targetTemperature = target, currentTemperature = current, temperatureStep = 1.0, minTemperature = 16.0, maxTemperature = 30.0)

/** A transport that answers from a script and remembers what it was asked. */
class FakeTransport(private val answer: (HttpRequest) -> HttpAnswer) : Transport {
    val asked = mutableListOf<HttpRequest>()
    override fun send(request: HttpRequest): HttpAnswer {
        asked += request
        return answer(request)
    }
    fun paths(): List<String> = asked.map { "${it.method} ${it.url}" }
}

fun ok(body: String) = HttpAnswer.Got(200, body)

const val API_RUNNING = """{"message": "API running."}"""

fun statesJson(vararg entities: Entity): String = entities.joinToString(",", "[", "]") { e ->
    """{"entity_id":"${e.id}","state":"${e.state}","attributes":{"friendly_name":"${e.name}"}}"""
}

/** A vault in memory. */
class FakeVault(var saved: HaPrefs = HaPrefs(), var secret: Outcome<String> = Outcome.Fail(Problem.NOT_SET_UP)) : Vault {
    var forgotten = false
    override fun prefs(): HaPrefs = saved
    override fun savePrefs(value: HaPrefs) { saved = value }
    override fun token(): Outcome<String> = secret
    override fun saveToken(token: String): Outcome<Unit> { secret = Outcome.Ok(token); return Outcome.Ok(Unit) }
    override fun forget() { saved = HaPrefs(); secret = Outcome.Fail(Problem.NOT_SET_UP); forgotten = true }
}

/**
 * A made up Home Assistant that speaks the calls this module makes: the list of sign in providers, the login flow,
 * the token endpoint and a little of the API. It is a [Transport], so nothing leaves the test.
 */
class FakeHome(val base: String = "http://192.168.50.10:8123") : Transport {
    var user = "alex"
    var password = "open sesame"
    var mfaCode: String? = null
    var modules: List<String> = emptyList()
    var refreshToken = "made-up-refresh"
    var refreshValid = true
    var longLived = "made-up-long-lived"
    var admin = true
    var name: String? = "Our Home"
    var statesBody = "[]"
    var areasBody = """{"areas":[],"important":[]}"""
    var providers = """{"providers":[{"name":"Home Assistant Local","id":null,"type":"homeassistant"}],"preselect_remember_me":true}"""
    var lifetime = 1800
    /** When set, every request gets this instead. */
    var down: HttpAnswer? = null
    /** When set, answers for one path are replaced. */
    val overrides = mutableMapOf<String, HttpAnswer>()
    val asked = mutableListOf<HttpRequest>()
    val validAccess = mutableSetOf<String>()
    private val stages = mutableMapOf<String, String>()
    private var wrongCodes = 0
    private var issued = 0

    fun paths(): List<String> = asked.map { "${it.method} ${it.url.removePrefix(base)}" }
    fun count(path: String): Int = asked.count { it.url == base + path }
    fun expireAccess() = validAccess.clear()

    private fun newAccess(): String = "access-${++issued}".also { validAccess += it }
    private fun field(body: String?, key: String): String? =
        ((parseJson(body.orEmpty()) as? kotlinx.serialization.json.JsonObject)?.get(key) as? kotlinx.serialization.json.JsonPrimitive)?.content
    private fun form(body: String?, key: String): String? =
        body.orEmpty().split('&').map { it.split('=', limit = 2) }.firstOrNull { it[0] == key }?.getOrNull(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }

    override fun send(request: HttpRequest): HttpAnswer {
        asked += request
        if (!request.url.startsWith("$base/")) return HttpAnswer.Failed(Problem.UNREACHABLE)
        down?.let { return it }
        val path = request.url.removePrefix(base)
        overrides[path]?.let { return it }
        return when {
            path == "/auth/providers" -> ok(providers)
            path == "/auth/login_flow" -> {
                if (field(request.body, "client_id") != LoginIdentity.CLIENT_ID) return HttpAnswer.Got(400, """{"message":"Invalid client id"}""")
                val id = "flow-${stages.size + 1}"
                stages[id] = "init"
                ok("""{"type":"form","flow_id":"$id","handler":["homeassistant",null],"step_id":"init","data_schema":[{"name":"username"},{"name":"password"}],"errors":{}}""")
            }
            path.startsWith("/auth/login_flow/") -> step(path.substringAfterLast('/'), request)
            path == "/auth/token" -> token(request)
            path.startsWith("/api/") -> api(path, request)
            else -> HttpAnswer.Got(404, "404: Not Found")
        }
    }

    private fun step(id: String, request: HttpRequest): HttpAnswer {
        val entry = """{"type":"create_entry","flow_id":"$id","result":"code-$id","version":1}"""
        fun mfa(error: String?) = ok(
            """{"type":"form","flow_id":"$id","step_id":"mfa","data_schema":[{"name":"code","type":"string"}],"errors":{${if (error == null) "" else """"base":"$error""""}}}""",
        )
        return when (stages[id]) {
            null -> HttpAnswer.Got(404, """{"message":"Invalid flow specified"}""")
            "init" -> when {
                field(request.body, "username") != user || field(request.body, "password") != password ->
                    ok("""{"type":"form","flow_id":"$id","step_id":"init","data_schema":[],"errors":{"base":"invalid_auth"}}""")
                modules.size > 1 -> {
                    stages[id] = "select"
                    ok("""{"type":"form","flow_id":"$id","step_id":"select_mfa_module","data_schema":[{"name":"multi_factor_auth_module","options":[${modules.joinToString(",") { """["$it","$it"]""" }}]}],"errors":{}}""")
                }
                mfaCode != null -> { stages[id] = "mfa"; mfa(null) }
                else -> { stages.remove(id); ok(entry) }
            }
            "select" -> if (field(request.body, "multi_factor_auth_module") == modules.first()) { stages[id] = "mfa"; mfa(null) } else HttpAnswer.Got(400, "")
            else -> when {
                field(request.body, "code") == mfaCode -> { stages.remove(id); ok(entry) }
                ++wrongCodes >= 3 -> { stages.remove(id); ok("""{"type":"abort","flow_id":"$id","reason":"too_many_retry"}""") }
                else -> mfa("invalid_code")
            }
        }
    }

    private fun token(request: HttpRequest): HttpAnswer {
        if (!request.form || form(request.body, "client_id") != LoginIdentity.CLIENT_ID) return HttpAnswer.Got(400, """{"error":"invalid_request"}""")
        return when (form(request.body, "grant_type")) {
            "authorization_code" ->
                if (form(request.body, "code").orEmpty().startsWith("code-flow-")) {
                    ok("""{"access_token":"${newAccess()}","token_type":"Bearer","refresh_token":"$refreshToken","expires_in":$lifetime,"ha_auth_provider":"homeassistant"}""")
                } else HttpAnswer.Got(400, """{"error":"invalid_request","error_description":"Invalid code"}""")
            "refresh_token" ->
                if (refreshValid && form(request.body, "refresh_token") == refreshToken) ok("""{"access_token":"${newAccess()}","token_type":"Bearer","expires_in":$lifetime}""")
                else HttpAnswer.Got(400, """{"error":"invalid_grant"}""")
            else -> HttpAnswer.Got(400, """{"error":"unsupported_grant_type"}""")
        }
    }

    private fun api(path: String, request: HttpRequest): HttpAnswer {
        if (request.token == null || (request.token != longLived && request.token !in validAccess)) return HttpAnswer.Got(401, "401: Unauthorized")
        return when {
            path == "/api/" -> ok(API_RUNNING)
            path == "/api/states" -> ok(statesBody)
            path == "/api/config" -> ok(if (name == null) "{}" else """{"location_name":"$name","version":"2026.10.0"}""")
            path == "/api/template" -> if (admin) ok(areasBody) else HttpAnswer.Got(401, "401: Unauthorized")
            path.startsWith("/api/services/") -> ok("[]")
            else -> HttpAnswer.Got(404, "")
        }
    }
}

/** A network in memory. Announcements never end by themselves, like the real search. */
class FakeLan(
    var net: WifiNet? = WifiNet("192.168.50.77", 24),
    var announced: List<Announced> = emptyList(),
    var open: Set<String> = emptySet(),
    var names: Map<String, String> = emptyMap(),
    /** False makes the announcements end at once, so a search finishes without waiting. */
    var endless: Boolean = true,
    var vpnOn: Boolean = false,
    /** True makes listening fail to start, as when the phone's discovery service refuses. */
    var deaf: Boolean = false,
) : Lan {
    val portsAsked = java.util.concurrent.CopyOnWriteArrayList<String>()
    var listening = 0
    override fun announcements() = kotlinx.coroutines.flow.flow {
        if (deaf) throw ListenFailed()
        listening++
        try {
            announced.forEach { emit(it) }
            if (endless) kotlinx.coroutines.awaitCancellation()
        } finally {
            listening--
        }
    }
    override fun wifi(): WifiNet? = net
    override fun vpn(): Boolean = vpnOn
    /** [open] holds `host:port` entries. */
    override fun portOpen(host: String, port: Int, timeoutMs: Int): Boolean { portsAsked += "$host:$port"; return "$host:$port" in open }
    override fun addressOf(host: String): String? = names[host]
}
