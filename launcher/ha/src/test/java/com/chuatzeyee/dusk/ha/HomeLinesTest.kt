package com.chuatzeyee.dusk.ha

import com.chuatzeyee.dusk.kit.HomeLine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeLinesTest {
    private val interval = 60_000L
    private val connection = Outcome.Ok(Connection(listOf("http://home.test:8123"), "made-up-token"))

    private fun TestScope.lines(transport: Transport, saved: () -> SavedConnection) =
        homeLines(saved, transport, interval, StandardTestDispatcher(testScheduler))

    @Test fun `no line when nothing is set up, and the server is not asked`() = runTest {
        val transport = FakeTransport { ok("[]") }
        assertNull(lines(transport) { SavedConnection(Outcome.Fail(Problem.NOT_SET_UP), "") }.first())
        assertTrue(transport.asked.isEmpty())
    }

    @Test fun `the line describes the home`() = runTest {
        val transport = FakeTransport { ok(statesJson(light("a", true), light("b", true), light("c", true))) }
        assertEquals(HomeLine("Home, 3 lights on"), lines(transport) { SavedConnection(connection, "s") }.first())
    }

    @Test fun `no line when the server cannot be reached`() = runTest {
        val transport = FakeTransport { HttpAnswer.Failed(Problem.UNREACHABLE) }
        assertNull(lines(transport) { SavedConnection(connection, "s") }.first())
    }

    @Test fun `it asks once a minute while collected, tells only changes, and stops when collection stops`() = runTest {
        var body = statesJson(light("a", true))
        val transport = FakeTransport { ok(body) }
        val seen = mutableListOf<HomeLine?>()
        val job = launch { lines(transport) { SavedConnection(connection, "s") }.toList(seen) }
        runCurrent()
        assertEquals(1, transport.asked.size)
        advanceTimeBy(interval * 2 + 1)
        assertEquals(3, transport.asked.size)
        assertEquals("the same line is not told twice", listOf(HomeLine("Home, 1 light on")), seen)

        body = statesJson(lock("front_door", "unlocked", "Front door"))
        advanceTimeBy(interval)
        assertEquals(HomeLine("Front door unlocked", urgent = true), seen.last())

        job.cancel()
        val asked = transport.asked.size
        advanceTimeBy(interval * 5)
        assertEquals("nothing is asked once collection has stopped", asked, transport.asked.size)
    }

    @Test fun `a refused token is not tried again until the connection is saved anew`() = runTest {
        var refuse = true
        var stamp = "old"
        val transport = FakeTransport { if (refuse) HttpAnswer.Got(401, "") else ok(statesJson(light("a", false))) }
        val seen = mutableListOf<HomeLine?>()
        val job = launch { lines(transport) { SavedConnection(connection, stamp) }.toList(seen) }
        runCurrent()
        advanceTimeBy(interval * 5)
        assertEquals("asking again with a bad token can get the phone banned", 1, transport.asked.size)
        assertEquals(listOf<HomeLine?>(null), seen)

        refuse = false
        stamp = "new"
        advanceTimeBy(interval)
        assertEquals(2, transport.asked.size)
        assertEquals(HomeLine("Home, all quiet"), seen.last())
        job.cancel()
    }

    @Test fun `it recovers by itself after the server was unreachable`() = runTest {
        var up = false
        val transport = FakeTransport { if (up) ok(statesJson(light("a", true))) else HttpAnswer.Failed(Problem.TIMED_OUT) }
        val seen = mutableListOf<HomeLine?>()
        val job = launch { lines(transport) { SavedConnection(connection, "s") }.toList(seen) }
        runCurrent()
        up = true
        advanceTimeBy(interval + 1)
        assertEquals(listOf(null, HomeLine("Home, 1 light on")), seen)
        job.cancel()
    }
}
