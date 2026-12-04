package com.eillance.screentranslate.controls

/** What one floating button does. */
enum class FloatingAction { STOP_RECORDING, TRANSLATE, DISMISS, SCREENSHOT }

data class ControlsState(
  val recording: Boolean,
  val overlayShowing: Boolean,
  val continuous: Boolean,
)

/**
 * Which floating buttons are shown, top to bottom. Without recording there is a single translate
 * button, which starts recording.
 */
object FloatingButtons {
  fun actionsFor(state: ControlsState): List<FloatingAction> = buildList {
    if (state.recording) add(FloatingAction.STOP_RECORDING)
    add(if (state.overlayShowing && !state.continuous) FloatingAction.DISMISS else FloatingAction.TRANSLATE)
    if (state.recording) add(FloatingAction.SCREENSHOT)
  }
}
