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
    overlayShowing: Boolean = false,
    continuous: Boolean = false,
  ) = FloatingButtons.actionsFor(ControlsState(recording, overlayShowing, continuous))

  @Test fun `without recording there is one button that translates`() {
    assertEquals(listOf(TRANSLATE), actions())
  }

  @Test fun `while recording there are stop, translate and screenshot`() {
    assertEquals(listOf(STOP_RECORDING, TRANSLATE, SCREENSHOT), actions(recording = true))
  }

  @Test fun `a showing translation turns the middle button into dismiss`() {
    assertEquals(listOf(STOP_RECORDING, DISMISS, SCREENSHOT), actions(recording = true, overlayShowing = true))
  }

  @Test fun `continuous mode keeps translate, which refreshes, even with a translation showing`() {
    assertEquals(listOf(STOP_RECORDING, TRANSLATE, SCREENSHOT), actions(recording = true, overlayShowing = true, continuous = true))
  }
}
