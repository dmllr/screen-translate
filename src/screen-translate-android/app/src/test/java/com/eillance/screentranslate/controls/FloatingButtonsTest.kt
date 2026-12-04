package com.eillance.screentranslate.controls

import com.eillance.screentranslate.controls.FloatingAction.DISMISS
import com.eillance.screentranslate.controls.FloatingAction.SCREENSHOT
import com.eillance.screentranslate.controls.FloatingAction.STOP_RECORDING
import com.eillance.screentranslate.controls.FloatingAction.TRANSLATE
import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingButtonsTest {
  private fun actions(
    recording: Boolean = false,
    assistant: Boolean = false,
    overlayShowing: Boolean = false,
    continuous: Boolean = false,
  ) = FloatingButtons.actionsFor(ControlsState(recording, assistant, overlayShowing, continuous))

  @Test fun `without recording there is one button that translates`() {
    assertEquals(listOf(TRANSLATE), actions())
  }

  @Test fun `while recording there are stop, translate and screenshot`() {
    assertEquals(listOf(STOP_RECORDING, TRANSLATE, SCREENSHOT), actions(recording = true))
  }

  @Test fun `a showing translation turns the middle button into dismiss`() {
    assertEquals(listOf(STOP_RECORDING, DISMISS, SCREENSHOT), actions(recording = true, overlayShowing = true))
  }

  @Test fun `as assistant, screenshots need no recording`() {
    assertEquals(listOf(TRANSLATE, SCREENSHOT), actions(assistant = true))
    assertEquals(listOf(DISMISS, SCREENSHOT), actions(assistant = true, overlayShowing = true))
  }

  @Test fun `as assistant while recording in continuous mode the stop button is there too`() {
    assertEquals(listOf(STOP_RECORDING, TRANSLATE, SCREENSHOT), actions(recording = true, assistant = true, continuous = true))
  }

  @Test fun `continuous mode keeps translate, which refreshes, even with a translation showing`() {
    assertEquals(listOf(STOP_RECORDING, TRANSLATE, SCREENSHOT), actions(recording = true, overlayShowing = true, continuous = true))
  }

  @Test fun `capture route prefers a running recording, then the assistant`() {
    assertEquals(CaptureRoute.RECORDING, FloatingButtons.routeFor(recording = true, assistant = true, continuous = false))
    assertEquals(CaptureRoute.ASSIST, FloatingButtons.routeFor(recording = false, assistant = true, continuous = false))
    assertEquals(CaptureRoute.START_RECORDING, FloatingButtons.routeFor(recording = false, assistant = false, continuous = false))
  }

  @Test fun `continuous mode always needs a recording`() {
    assertEquals(CaptureRoute.START_RECORDING, FloatingButtons.routeFor(recording = false, assistant = true, continuous = true))
    assertEquals(CaptureRoute.RECORDING, FloatingButtons.routeFor(recording = true, assistant = true, continuous = true))
  }
}
