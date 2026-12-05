package com.eillance.screentranslate.controls

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Calls [onIdle] once [timeoutMs] have passed since the last [restart]. Confined to the thread
 * of [scope]'s dispatcher.
 */
class IdleTimer(
  private val scope: CoroutineScope,
  private val timeoutMs: Long,
  private val onIdle: () -> Unit,
) {
  private var job: Job? = null

  fun restart() {
    job?.cancel()
    job = scope.launch {
      delay(timeoutMs)
      job = null
      onIdle()
    }
  }

  /** Stops counting until the next [restart]. */
  fun cancel() {
    job?.cancel()
    job = null
  }
}
