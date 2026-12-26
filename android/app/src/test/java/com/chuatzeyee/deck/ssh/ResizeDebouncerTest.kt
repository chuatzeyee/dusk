package com.chuatzeyee.deck.ssh

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ResizeDebouncerTest {

    @Test fun `a rapid burst coalesces into one apply with the latest size`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val applied = mutableListOf<Pair<Int, Int>>()
        val debouncer = ResizeDebouncer(this, dispatcher, delayMs = 120L) { c, r -> applied += c to r }

        debouncer.onResize(80, 24)
        advanceTimeBy(50)
        debouncer.onResize(81, 24)
        advanceTimeBy(50)
        debouncer.onResize(82, 25)
        advanceTimeBy(130)
        runCurrent()

        assertEquals(listOf(82 to 25), applied)
    }

    @Test fun `a single resize applies once the quiet window elapses`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val applied = mutableListOf<Pair<Int, Int>>()
        val debouncer = ResizeDebouncer(this, dispatcher, delayMs = 120L) { c, r -> applied += c to r }

        debouncer.onResize(100, 40)
        advanceTimeBy(130)
        runCurrent()

        assertEquals(listOf(100 to 40), applied)
    }

    @Test fun `cancel drops a pending apply`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val applied = mutableListOf<Pair<Int, Int>>()
        val debouncer = ResizeDebouncer(this, dispatcher, delayMs = 120L) { c, r -> applied += c to r }

        debouncer.onResize(100, 40)
        debouncer.cancel()
        advanceTimeBy(200)
        runCurrent()

        assertEquals(emptyList<Pair<Int, Int>>(), applied)
    }
}
