package com.eillance.screentranslate.assist

import android.graphics.Bitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Outcome of asking the system for an assist screenshot. */
sealed interface AssistShot {
  data class Taken(val bitmap: Bitmap) : AssistShot

  enum class Unavailable(val message: String) : AssistShot {
    NOT_ASSISTANT("Screen Translate is not the assistant app"),
    /** The "Use screenshot" assistant setting is off, or the app on screen forbids capture. */
    REFUSED("No screenshot: turn on \"Use screenshot\" in the assistant settings, or this app blocks capture"),
    TIMEOUT("The screenshot did not arrive"),
  }
}

/**
 * Bridges a screenshot request ([take], from the translation service) and its delivery
 * ([deliver], from the [AssistantSession] the request opened). Main thread only.
 */
object AssistScreenshots {
  const val TIMEOUT_MS = 3000L

  private var pending: CompletableDeferred<Bitmap?>? = null

  suspend fun take(): AssistShot {
    pending?.complete(null)
    val request = CompletableDeferred<Bitmap?>()
    pending = request
    try {
      if (!AssistantService.requestScreenshot()) return AssistShot.Unavailable.NOT_ASSISTANT
      val bitmap = withTimeoutOrNull(TIMEOUT_MS) { request.await() }
        ?: return if (request.isCompleted) AssistShot.Unavailable.REFUSED else AssistShot.Unavailable.TIMEOUT
      return AssistShot.Taken(bitmap)
    } finally {
      if (pending === request) pending = null
    }
  }

  /** @return true if [bitmap] answers a request of ours (a user-opened session ignores it). */
  fun deliver(bitmap: Bitmap?): Boolean {
    val request = pending ?: return false
    pending = null
    request.complete(bitmap)
    return true
  }
}
