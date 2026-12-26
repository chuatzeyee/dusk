package com.chuatzeyee.dusk.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Signing in with name and password against a made up Home Assistant. */
class LoginFlowTest {
    private val home = FakeHome()
    private fun flow() = LoginFlow(home, home.base)

    @Test fun `a right name and password sign in and give both tokens`() {
        val result = flow().begin("alex", "open sesame") as LoginResult.SignedIn
        assertEquals("made-up-refresh", result.refreshToken)
        assertEquals("access-1", result.access.token)
        assertEquals(1800L, result.access.expiresInSeconds)
        assertEquals(listOf("POST /auth/login_flow", "POST /auth/login_flow/flow-1", "POST /auth/token"), home.paths())
    }

    @Test fun `the calls are the ones the web login makes`() {
        flow().begin(" alex ", "open sesame")
        val (start, step, token) = home.asked
        assertEquals("""{"client_id":"https://dusk.invalid/","handler":["homeassistant",null],"redirect_uri":"https://dusk.invalid/signed-in"}""", start.body)
        assertEquals("""{"client_id":"https://dusk.invalid/","username":"alex","password":"open sesame"}""", step.body)
        assertEquals("grant_type=authorization_code&code=code-flow-1&client_id=https%3A%2F%2Fdusk.invalid%2F", token.body)
        assertTrue(token.form)
        assertFalse(start.form)
        assertTrue("signing in sends no token", home.asked.all { it.token == null })
    }

    @Test fun `the redirect address sits on the client id's own host, so no page is ever fetched`() {
        val client = java.net.URI(LoginIdentity.CLIENT_ID)
        val redirect = java.net.URI(LoginIdentity.REDIRECT_URI)
        assertEquals(client.scheme, redirect.scheme)
        assertEquals(client.authority, redirect.authority)
        assertEquals("/", client.path)
        assertTrue(client.host.endsWith(".invalid"))
        assertEquals(null, client.userInfo)
        assertEquals(null, client.fragment)
    }

    @Test fun `a wrong password is said plainly`() {
        assertEquals(LoginResult.Refused(LoginWords.WRONG_PASSWORD), flow().begin("alex", "nope"))
        assertEquals(LoginResult.Refused(LoginWords.WRONG_PASSWORD), flow().begin("someone", "open sesame"))
        assertEquals(0, home.count("/auth/token"))
    }

    @Test fun `an account with a two step code is asked for it, then signed in`() {
        home.mfaCode = "123456"
        val first = flow().begin("alex", "open sesame")
        assertEquals(LoginResult.NeedsCode("flow-1", wrong = false), first)
        val done = flow().code("flow-1", " 123 456 ")
        assertTrue(done is LoginResult.SignedIn)
        assertEquals("""{"client_id":"https://dusk.invalid/","code":"123456"}""", home.asked[2].body)
    }

    @Test fun `a wrong code asks again, and too many end the attempt`() {
        home.mfaCode = "123456"
        flow().begin("alex", "open sesame")
        assertEquals(LoginResult.NeedsCode("flow-1", wrong = true), flow().code("flow-1", "000000"))
        assertEquals(LoginResult.NeedsCode("flow-1", wrong = true), flow().code("flow-1", "000001"))
        assertEquals(LoginResult.Refused(LoginWords.TOO_MANY_CODES, startOver = true), flow().code("flow-1", "000002"))
        assertEquals("the attempt is gone", LoginResult.Refused(LoginWords.TOOK_TOO_LONG, startOver = true), flow().code("flow-1", "123456"))
    }

    @Test fun `with several kinds of code the first is chosen`() {
        home.mfaCode = "123456"
        home.modules = listOf("totp", "notify")
        assertEquals(LoginResult.NeedsCode("flow-1", wrong = false), flow().begin("alex", "open sesame"))
        assertEquals("""{"client_id":"https://dusk.invalid/","multi_factor_auth_module":"totp"}""", home.asked[2].body)
    }

    @Test fun `a blocked phone, a home only account and a refused app each get their sentence`() {
        fun begin(answer: HttpAnswer): LoginResult {
            val h = FakeHome()
            h.overrides["/auth/login_flow"] = answer
            return LoginFlow(h, h.base).begin("alex", "open sesame")
        }
        assertEquals(LoginResult.Refused(LoginWords.BLOCKED, startOver = true), begin(HttpAnswer.Got(403, "403: Forbidden")))
        assertEquals(LoginResult.Refused(LoginWords.NOT_ACCEPTED), begin(HttpAnswer.Got(400, """{"message":"Invalid client id"}""")))
        assertEquals(LoginResult.Refused(LoginWords.NO_PASSWORDS), begin(HttpAnswer.Got(404, """{"message":"Invalid handler specified"}""")))
        assertEquals(LoginResult.Trouble(Problem.NOT_HOME_ASSISTANT), begin(HttpAnswer.Got(404, "<html>")))
        assertEquals(LoginResult.Trouble(Problem.SERVER_TROUBLE), begin(HttpAnswer.Got(502, "")))
        assertEquals(LoginResult.Trouble(Problem.TIMED_OUT), begin(HttpAnswer.Failed(Problem.TIMED_OUT)))

        home.overrides["/auth/login_flow/flow-1"] = HttpAnswer.Got(403, """{"message":"Login blocked: User cannot authenticate remotely"}""")
        assertEquals(LoginResult.Refused(LoginWords.HOME_ONLY, startOver = true), flow().begin("alex", "open sesame"))
        home.overrides["/auth/login_flow/flow-2"] = HttpAnswer.Got(403, """{"message":"Invalid redirect URI"}""")
        assertEquals(LoginResult.Refused(LoginWords.NOT_ACCEPTED), flow().begin("alex", "open sesame"))
    }

    @Test fun `malformed answers are trouble, never a crash and never a sign in`() {
        fun with(path: String, answer: HttpAnswer): LoginResult {
            val h = FakeHome()
            h.overrides[path] = answer
            return LoginFlow(h, h.base).begin("alex", "open sesame")
        }
        assertEquals(LoginResult.Trouble(Problem.NOT_HOME_ASSISTANT), with("/auth/login_flow", ok("<html>a router</html>")))
        assertEquals(LoginResult.Trouble(Problem.BAD_ANSWER), with("/auth/login_flow", ok("""{"type":"form"}""")))
        assertEquals(LoginResult.Trouble(Problem.BAD_ANSWER), with("/auth/login_flow/flow-1", ok("[1,2")))
        assertEquals(LoginResult.Trouble(Problem.BAD_ANSWER), with("/auth/login_flow/flow-1", ok("""{"type":"surprise"}""")))
        assertEquals(LoginResult.Trouble(Problem.BAD_ANSWER), with("/auth/login_flow/flow-1", ok("""{"type":"create_entry"}""")))
        assertEquals(LoginResult.Refused(LoginWords.UNEXPECTED), with("/auth/login_flow/flow-1", ok("""{"type":"form","step_id":"new_thing"}""")))
        assertEquals(LoginResult.Trouble(Problem.BAD_ANSWER), with("/auth/token", ok("""{"access_token":"a"}""")))
        assertEquals(LoginResult.Trouble(Problem.BAD_ANSWER), with("/auth/token", ok("not json")))
        assertEquals(LoginResult.Refused(LoginWords.NOT_ACCEPTED), with("/auth/token", HttpAnswer.Got(400, """{"error":"invalid_request"}""")))
        assertEquals(LoginResult.Trouble(Problem.UNREACHABLE), with("/auth/token", HttpAnswer.Failed(Problem.UNREACHABLE)))
    }

    @Test fun `nothing that is printed holds a password or a token`() {
        val result = flow().begin("alex", "open sesame")
        val printed = home.asked.joinToString { it.toString() } + result + (result as LoginResult.SignedIn).access +
            Secret.Refresh("made-up-refresh") + Secret.LongLived("made-up-long-lived") + Connection(listOf(home.base), Secret.Refresh("made-up-refresh"))
        for (secret in listOf("open sesame", "made-up-refresh", "access-1", "made-up-long-lived")) assertFalse(secret, printed.contains(secret))
    }

    @Test fun `the token answer is read carefully`() {
        assertEquals(null, parseTokenAnswer(""))
        assertEquals(null, parseTokenAnswer("""{"access_token":""}"""))
        assertEquals(null, parseTokenAnswer("""{"access_token":5}"""))
        val bare = parseTokenAnswer("""{"access_token":"a","expires_in":"soon"}""")
        assertEquals(1800L, bare?.access?.expiresInSeconds)
        assertEquals(null, bare?.refreshToken)
        assertEquals("a=b+c&d=%26%3D", formOf("a" to "b c", "d" to "&="))
    }

    @Test fun `what is sealed tells a sign in from a long lived token`() {
        assertEquals("refresh:abc", Secret.Refresh("abc").encoded())
        assertEquals("abc", Secret.LongLived("abc").encoded())
        assertTrue(Secret.decode("refresh:abc") is Secret.Refresh)
        assertEquals("abc", Secret.decode("refresh:abc").value)
        assertTrue("a token saved by the first version still reads", Secret.decode("eyJ.made.up") is Secret.LongLived)
    }
}
