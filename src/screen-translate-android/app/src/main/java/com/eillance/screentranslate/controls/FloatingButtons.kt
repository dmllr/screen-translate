package com.eillance.screentranslate.controls

/** What one floating button does. */
enum class FloatingAction { STOP_RECORDING, TRANSLATE, DISMISS, SCREENSHOT }

/** Where the next screen image comes from. */
enum class CaptureRoute {
  /** Screen recording (MediaProjection) is running: read its latest frame. */
  RECORDING,
  /** The app is the system assistant: ask the system for an assist screenshot. */
  ASSIST,
  /** Ask the user to start screen recording first. */
  START_RECORDING,
}

data class ControlsState(
  val recording: Boolean,
  /** The app is the active assistant, so assist screenshots are available without recording. */
  val assistant: Boolean,
  val overlayShowing: Boolean,
  val continuous: Boolean,
)

/**
 * Which floating buttons are shown, top to bottom, and how a screen image is obtained.
 *
 * Without recording there is a single translate button (it starts recording) unless the app is
 * the assistant, which can take screenshots on its own. Continuous mode compares frames
 * every few hundred milliseconds, which only a recording can supply.
 */
object FloatingButtons {
  fun actionsFor(state: ControlsState): List<FloatingAction> = buildList {
    if (state.recording) add(FloatingAction.STOP_RECORDING)
    add(if (state.overlayShowing && !state.continuous) FloatingAction.DISMISS else FloatingAction.TRANSLATE)
    if (state.recording || state.assistant) add(FloatingAction.SCREENSHOT)
  }

  fun routeFor(recording: Boolean, assistant: Boolean, continuous: Boolean): CaptureRoute = when {
    recording -> CaptureRoute.RECORDING
    assistant && !continuous -> CaptureRoute.ASSIST
    else -> CaptureRoute.START_RECORDING
  }
}
