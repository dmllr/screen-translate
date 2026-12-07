package com.eillance.screentranslate.controls

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Calls [onIdle] once [timeoutMs] (read at each [restart]) have passed since the last [restart].
 * Confined to the thread of [scope]'s dispatcher.
 *
 * Time is measured on [clock], by default [SystemClock.elapsedRealtime], which keeps counting
 * while the device sleeps. Coroutine delays on the main thread do not (they run on uptime), so
 * after a sleep the timer is late until [recheck] is called, for example when the screen turns on.
 */
class IdleTimer(
  private val scope: CoroutineScope,
  private val timeoutMs: () -> Long,
  private val clock: () -> Long = SystemClock::elapsedRealtime,
  private val onIdle: () -> Unit,
) {
  constructor(scope: CoroutineScope, timeoutMs: Long, clock: () -> Long = SystemClock::elapsedRealtime, onIdle: () -> Unit) :
    this(scope, { timeoutMs }, clock, onIdle)

  private var job: Job? = null
  /** On [clock]; null while not counting. */
  private var deadline: Long? = null

  fun restart() {
    deadline = clock() + timeoutMs()
    schedule()
  }

  /** Fires now if the deadline passed while the delay was not counting (device asleep). */
  fun recheck() {
    if (deadline != null) schedule()
  }

  /** Stops counting until the next [restart]. */
  fun cancel() {
    job?.cancel()
    job = null
    deadline = null
  }

  private fun schedule() {
    val at = deadline ?: return
    job?.cancel()
    job = scope.launch {
      delay((at - clock()).coerceAtLeast(0))
      job = null
      deadline = null
      onIdle()
    }
  }
}
