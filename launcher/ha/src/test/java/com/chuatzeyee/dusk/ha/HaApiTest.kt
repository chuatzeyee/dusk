package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HaApiTest {
    private val home = "http://home.test:8123"
    private val away = "https://away.test"
    private val token = "made-up-token"
    private val toggle = ServiceCall("light", "turn_on", "light.a", said = "Turning on A")

    private fun api(transport: Transport, vararg bases: String = arrayOf(home)) = HaApi(Connection(bases.toList(), token), transport)

    @Test fun `ping asks the api root with the bearer token`() {
        val transport = FakeTransport { ok(API_RUNNING) }
        assertEquals(Outcome.Ok(Unit), api(transport).ping())
        assertEquals(listOf("GET $home/api/"), transport.paths())
        assertEquals(token, transport.asked.single().token)
    }

    @Test fun `each kind of failure gets its own plain sentence`() {
        fun ping(answer: HttpAnswer) = (api(FakeTransport { answer }).ping() as Outcome.Fail).problem
        assertEquals(Problem.TOKEN_REFUSED, ping(HttpAnswer.Got(401, "401: Unauthorized")))
        assertEquals(Problem.NOT_HOME_ASSISTANT, ping(HttpAnswer.Got(404, "<html>not found</html>")))
        assertEquals(Problem.NOT_HOME_ASSISTANT, ping(HttpAnswer.Got(200, "<html>a router's page</html>")))
        assertEquals(Problem.NOT_HOME_ASSISTANT, ping(HttpAnswer.Got(302, "")))
        assertEquals(Problem.SERVER_TROUBLE, ping(HttpAnswer.Got(502, "Bad gateway")))
        assertEquals(Problem.NOT_ALLOWED, ping(HttpAnswer.Got(403, "")))
        assertEquals(Problem.UNREACHABLE, ping(HttpAnswer.Failed(Problem.UNREACHABLE)))
        assertEquals(Problem.TIMED_OUT, ping(HttpAnswer.Failed(Problem.TIMED_OUT)))
        assertTrue(Problem.TOKEN_REFUSED.sentence.contains("refused the access token"))
        assertTrue(Problem.UNREACHABLE.sentence.contains("not answering"))
        assertTrue(Problem.NOT_HOME_ASSISTANT.sentence.contains("not Home Assistant"))
    }

    @Test fun `states are fetched and parsed, and malformed json is a bad answer`() {
        val good = api(FakeTransport { ok(statesJson(light("a", true))) }).states()
        assertEquals(listOf("light.a"), (good as Outcome.Ok).value.map { it.id })
        assertEquals(Outcome.Fail(Problem.BAD_ANSWER), api(FakeTransport { ok("[{\"entity_id\":") }).states())
        assertEquals(Outcome.Fail(Problem.TOKEN_REFUSED), api(FakeTransport { HttpAnswer.Got(401, "") }).states())
    }

    @Test fun `reads move to the away address when home does not answer, and stay there`() {
        val transport = FakeTransport { if (it.url.startsWith(home)) HttpAnswer.Failed(Problem.TIMED_OUT) else ok("[]") }
        val api = api(transport, home, away)
        assertFalse(api.usingAway)
        assertTrue(api.states() is Outcome.Ok)
        assertTrue(api.usingAway)
        assertTrue(api.states() is Outcome.Ok)
        assertEquals(listOf("GET $home/api/states", "GET $away/api/states", "GET $away/api/states"), transport.paths())
    }

    @Test fun `it comes back to the home address when the away one stops answering`() {
        var homeUp = false
        val transport = FakeTransport { if (it.url.startsWith(home) == homeUp) ok("[]") else HttpAnswer.Failed(Problem.UNREACHABLE) }
        val api = api(transport, home, away)
        api.states()
        assertTrue(api.usingAway)
        homeUp = true
        assertTrue(api.states() is Outcome.Ok)
        assertFalse(api.usingAway)
    }

    @Test fun `a refused token is not tried on the other address`() {
        val transport = FakeTransport { HttpAnswer.Got(401, "") }
        assertEquals(Outcome.Fail(Problem.TOKEN_REFUSED), api(transport, home, away).states())
        assertEquals(1, transport.asked.size)
    }

    @Test fun `when no address answers the first problem is reported`() {
        val transport = FakeTransport { if (it.url.startsWith(home)) HttpAnswer.Failed(Problem.TIMED_OUT) else HttpAnswer.Failed(Problem.CERTIFICATE) }
        assertEquals(Outcome.Fail(Problem.TIMED_OUT), api(transport, home, away).states())
        assertEquals(Outcome.Fail(Problem.NOT_SET_UP), HaApi(Connection(emptyList(), token), transport).states())
    }

    @Test fun `a service call posts the entity and its data`() {
        val transport = FakeTransport { ok("[]") }
        val call = ServiceCall("climate", "set_temperature", "climate.a", mapOf("temperature" to kotlinx.serialization.json.JsonPrimitive(23.5)), "A to 23.5")
        assertEquals(Outcome.Ok(Unit), api(transport).call(call))
        val sent = transport.asked.single()
        assertEquals("POST $home/api/services/climate/set_temperature", "${sent.method} ${sent.url}")
        assertEquals("""{"entity_id":"climate.a","temperature":23.5}""", sent.body)
    }

    @Test fun `a service call that timed out is never sent a second time`() {
        val transport = FakeTransport { HttpAnswer.Failed(Problem.TIMED_OUT) }
        assertEquals(Outcome.Fail(Problem.TIMED_OUT), api(transport, home, away).call(toggle))
        assertEquals("a slow answer may still have switched the lamp", 1, transport.asked.size)
    }

    @Test fun `a service call moves on only when the address was never reached`() {
        val transport = FakeTransport { if (it.url.startsWith(home)) HttpAnswer.Failed(Problem.UNREACHABLE) else ok("[]") }
        assertEquals(Outcome.Ok(Unit), api(transport, home, away).call(toggle))
        assertEquals(2, transport.asked.size)
    }

    @Test fun `service call failures are explained`() {
        fun call(code: Int) = (api(FakeTransport { HttpAnswer.Got(code, "") }).call(toggle) as Outcome.Fail).problem
        assertEquals(Problem.CANNOT_DO, call(400))
        assertEquals(Problem.CANNOT_DO, call(404))
        assertEquals(Problem.TOKEN_REFUSED, call(401))
        assertEquals(Problem.NOT_ALLOWED, call(403))
        assertEquals(Problem.SERVER_TROUBLE, call(500))
    }

    @Test fun `areas are asked through the template endpoint`() {
        val transport = FakeTransport { ok("""{"areas":[{"id":"hall","name":"Hall","entities":["light.a"]}],"important":[]}""") }
        val areas = (api(transport).areas() as Outcome.Ok).value
        assertEquals(listOf(Area("hall", "Hall", listOf("light.a"))), areas.areas)
        val sent = transport.asked.single()
        assertEquals("POST $home/api/template", "${sent.method} ${sent.url}")
        assertTrue(sent.body.orEmpty().startsWith("""{"template":"""))
        assertTrue(sent.body.orEmpty().contains("label_entities"))
    }

    @Test fun `an older server gets the basic template`() {
        val transport = FakeTransport {
            if (it.body.orEmpty().contains("label_entities")) HttpAnswer.Got(400, """{"message":"Error rendering template"}""")
            else ok("""{"areas":[{"id":"hall","name":"Hall","entities":[]}]}""")
        }
        assertEquals(listOf("hall"), (api(transport).areas() as Outcome.Ok).value.areas.map { it.id })
        assertEquals(2, transport.asked.size)
    }

    @Test fun `rooms that cannot be read leave a note, not a failure`() {
        val entities = listOf(light("a", true))
        val refused = snapshotOf(entities, Outcome.Fail(Problem.TOKEN_REFUSED))
        assertEquals(entities, refused.entities)
        assertTrue(refused.areas.isEmpty())
        assertTrue(refused.areasNote.orEmpty().contains("administrator"))
        assertTrue(snapshotOf(entities, Outcome.Fail(Problem.BAD_ANSWER)).areasNote.orEmpty().contains("could not be read"))
        val fine = snapshotOf(entities, Outcome.Ok(AreasPayload(listOf(Area("hall", "Hall", listOf("light.a"))), setOf("light.a"))))
        assertNull(fine.areasNote)
        assertEquals(setOf("light.a"), fine.important)
    }

    @Test fun `a request never prints its token`() {
        val request = HttpRequest("GET", "$home/api/", token)
        assertFalse(request.toString().contains(token))
        assertFalse(Connection(listOf(home), token).toString().contains(token))
    }
}
