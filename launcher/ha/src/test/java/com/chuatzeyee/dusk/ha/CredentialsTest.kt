package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Keeping the short lived access token fresh. Time is a number the test moves. */
class CredentialsTest {
    private val home = FakeHome()
    private var now = 0L
    private val toggle = ServiceCall("light", "turn_on", "light.a", said = "Turning on A")

    private fun api(secret: Secret = Secret.Refresh(home.refreshToken), seed: Access? = null, vararg more: String) =
        HaApi(Connection(listOf(home.base) + more, secret), home, { now }, seed)

    @Test fun `the first request fetches an access token, the next ones reuse it`() {
        val api = api()
        assertTrue(api.states() is Outcome.Ok)
        assertTrue(api.states() is Outcome.Ok)
        assertEquals(listOf("POST /auth/token", "GET /api/states", "GET /api/states"), home.paths())
        assertEquals("grant_type=refresh_token&refresh_token=made-up-refresh&client_id=https%3A%2F%2Fdusk.invalid%2F", home.asked[0].body)
        assertEquals("access-1", home.asked[1].token)
    }

    @Test fun `the token from signing in is used without asking again`() {
        val signedIn = LoginFlow(home, home.base).begin("alex", "open sesame") as LoginResult.SignedIn
        val api = api(seed = signedIn.access)
        assertTrue(api.states() is Outcome.Ok)
        assertEquals(1, home.count("/auth/token"))
    }

    @Test fun `it is renewed a minute before it runs out`() {
        val api = api()
        api.states()
        now = (1800 - 61) * 1000L
        api.states()
        assertEquals(1, home.count("/auth/token"))
        now = (1800 - 59) * 1000L
        api.states()
        assertEquals(2, home.count("/auth/token"))
        assertEquals("access-2", home.asked.last().token)
    }

    @Test fun `a 401 renews the token and asks once more`() {
        val api = api()
        api.states()
        home.expireAccess()
        assertTrue(api.states() is Outcome.Ok)
        assertEquals(listOf("POST /auth/token", "GET /api/states", "GET /api/states", "POST /auth/token", "GET /api/states"), home.paths())
    }

    @Test fun `a service call refused for a stale token is sent again once, with the new token`() {
        val api = api()
        api.states()
        home.expireAccess()
        assertEquals(Outcome.Ok(Unit), api.call(toggle))
        assertEquals(2, home.count("/api/services/light/turn_on"))
        assertEquals("access-2", home.asked.last().token)
    }

    @Test fun `a refused refresh token means sign in again`() {
        val api = api()
        api.states()
        home.refreshValid = false
        home.expireAccess()
        assertEquals(Outcome.Fail(Problem.SIGN_IN_AGAIN), api.states())
        assertTrue(Problem.SIGN_IN_AGAIN.needsNewToken)
        assertEquals(Outcome.Fail(Problem.SIGN_IN_AGAIN), api(Secret.Refresh("revoked")).states())
    }

    @Test fun `a new token that is refused at once also means sign in again`() {
        val api = api()
        home.overrides["/api/states"] = HttpAnswer.Got(401, "")
        assertEquals(Outcome.Fail(Problem.SIGN_IN_AGAIN), api.states())
        assertEquals("asked twice, not for ever", 2, home.count("/api/states"))
    }

    @Test fun `a server that cannot be reached while renewing is not a sign out`() {
        val api = api()
        api.states()
        home.expireAccess()
        home.overrides["/auth/token"] = HttpAnswer.Failed(Problem.TIMED_OUT)
        assertEquals(Outcome.Fail(Problem.TIMED_OUT), api.states())
        home.overrides["/auth/token"] = HttpAnswer.Got(502, "")
        assertEquals(Outcome.Fail(Problem.SERVER_TROUBLE), api.states())
        home.overrides["/auth/token"] = ok("not json")
        assertEquals(Outcome.Fail(Problem.BAD_ANSWER), api.states())
        home.overrides.clear()
        assertTrue("and it recovers by itself", api.states() is Outcome.Ok)
    }

    @Test fun `rooms refused to someone who is not an administrator do not sign them out`() {
        home.admin = false
        val api = api()
        assertTrue(api.states() is Outcome.Ok)
        assertEquals(Outcome.Fail(Problem.TOKEN_REFUSED), api.areas())
        assertEquals("the token is not renewed for that", 1, home.count("/auth/token"))
        assertTrue(api.states() is Outcome.Ok)
    }

    @Test fun `a long lived token is sent as it is and a 401 is final`() {
        val api = api(Secret.LongLived(home.longLived))
        assertTrue(api.states() is Outcome.Ok)
        assertEquals(listOf("GET /api/states"), home.paths())
        assertEquals(Outcome.Fail(Problem.TOKEN_REFUSED), api(Secret.LongLived("old")).states())
        assertEquals(0, home.count("/auth/token"))
    }

    @Test fun `away from home the token is renewed at the address that answers`() {
        val away = FakeHome("https://away.test")
        away.refreshToken = home.refreshToken
        val both = Transport { if (it.url.startsWith(home.base)) HttpAnswer.Failed(Problem.UNREACHABLE) else away.send(it) }
        val api = HaApi(Connection(listOf(home.base, away.base), Secret.Refresh(home.refreshToken)), both, { now })
        assertTrue(api.states() is Outcome.Ok)
        assertTrue(api.usingAway)
        assertEquals(listOf("POST /auth/token", "GET /api/states"), away.paths())
    }

    @Test fun `the home's name is read from its settings`() {
        assertEquals(Outcome.Ok("Our Home"), api().homeName())
        home.name = null
        assertEquals(Outcome.Ok(null), api().homeName())
    }
}
