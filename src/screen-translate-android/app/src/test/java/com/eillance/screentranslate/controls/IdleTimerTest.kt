package com.eillance.screentranslate.controls

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IdleTimerTest {
  @Test fun `fires once the timeout has passed since the last restart`() = runTest {
    var fired = 0
    val timer = IdleTimer(backgroundScope, timeoutMs = 1_000) { fired++ }
    timer.restart()
    advanceTimeBy(999); runCurrent()
    assertEquals(0, fired)
    advanceTimeBy(1); runCurrent()
    assertEquals(1, fired)
    advanceTimeBy(5_000); runCurrent()
    assertEquals(1, fired)
  }

  @Test fun `a restart postpones it`() = runTest {
    var fired = 0
    val timer = IdleTimer(backgroundScope, timeoutMs = 1_000) { fired++ }
    timer.restart()
    advanceTimeBy(800); runCurrent()
    timer.restart()
    advanceTimeBy(800); runCurrent()
    assertEquals(0, fired)
    advanceTimeBy(200); runCurrent()
    assertEquals(1, fired)
  }

  @Test fun `cancel stops it until the next restart`() = runTest {
    var fired = 0
    val timer = IdleTimer(backgroundScope, timeoutMs = 1_000) { fired++ }
    timer.restart()
    timer.cancel()
    advanceTimeBy(5_000); runCurrent()
    assertEquals(0, fired)
    timer.restart()
    advanceTimeBy(1_000); runCurrent()
    assertEquals(1, fired)
  }

  @Test fun `it can restart itself when it fires`() = runTest {
    var fired = 0
    lateinit var timer: IdleTimer
    timer = IdleTimer(backgroundScope, timeoutMs = 1_000) { fired++; timer.restart() }
    timer.restart()
    advanceTimeBy(3_000); runCurrent()
    assertEquals(3, fired)
  }
}
