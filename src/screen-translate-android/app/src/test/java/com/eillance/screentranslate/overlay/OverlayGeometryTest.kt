package com.eillance.screentranslate.overlay

import com.eillance.screentranslate.ocr.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayGeometryTest {
  private val boxes = listOf(Box(10, 10, 110, 40), Box(10, 100, 200, 160))

  @Test fun `finds the block under a point in frame coordinates scaled to the view`() {
    // Frame is half the view size: view (100, 60) is frame (50, 30), inside the first block.
    assertEquals(0, OverlayGeometry.blockAt(boxes, 100f, 60f, scaleX = 2f, scaleY = 2f, slop = 0f))
    assertEquals(1, OverlayGeometry.blockAt(boxes, 50f, 260f, scaleX = 2f, scaleY = 2f, slop = 0f))
  }

  @Test fun `a point between blocks hits nothing`() {
    assertEquals(-1, OverlayGeometry.blockAt(boxes, 50f, 70f, scaleX = 1f, scaleY = 1f, slop = 0f))
  }

  @Test fun `slop extends a block's touch area`() {
    assertEquals(-1, OverlayGeometry.blockAt(boxes, 50f, 45f, scaleX = 1f, scaleY = 1f, slop = 0f))
    assertEquals(0, OverlayGeometry.blockAt(boxes, 50f, 45f, scaleX = 1f, scaleY = 1f, slop = 8f))
  }

  @Test fun `the block drawn last wins where blocks overlap`() {
    val overlapping = listOf(Box(0, 0, 100, 100), Box(50, 50, 150, 150))
    assertEquals(1, OverlayGeometry.blockAt(overlapping, 75f, 75f, scaleX = 1f, scaleY = 1f, slop = 0f))
  }

  @Test fun `popup goes below the anchor, centred, when it fits`() {
    val (x, y) = OverlayGeometry.placePopup(Box(100, 100, 300, 140), popupW = 100, popupH = 50, screenW = 1000, screenH = 2000, gap = 8)
    assertEquals(150, x)
    assertEquals(148, y)
  }

  @Test fun `popup goes above the anchor when there is no room below`() {
    val (_, y) = OverlayGeometry.placePopup(Box(100, 1900, 300, 1980), popupW = 100, popupH = 50, screenW = 1000, screenH = 2000, gap = 8)
    assertEquals(1842, y)
  }

  @Test fun `popup stays on screen horizontally`() {
    val (left, _) = OverlayGeometry.placePopup(Box(0, 100, 20, 140), popupW = 100, popupH = 50, screenW = 1000, screenH = 2000, gap = 8)
    assertEquals(0, left)
    val (right, _) = OverlayGeometry.placePopup(Box(980, 100, 1000, 140), popupW = 100, popupH = 50, screenW = 1000, screenH = 2000, gap = 8)
    assertEquals(900, right)
  }

  @Test fun `popup taller than both sides is clamped onto the screen`() {
    val (_, y) = OverlayGeometry.placePopup(Box(0, 10, 100, 1990), popupW = 100, popupH = 50, screenW = 1000, screenH = 2000, gap = 8)
    assertEquals(1950, y)
  }

  @Test fun `the bump sits on the edge the buttons are nearer to`() {
    assertEquals(0, OverlayGeometry.bumpX(controlsX = 20, controlsW = 130, screenW = 1080, bumpW = 40))
    assertEquals(1040, OverlayGeometry.bumpX(controlsX = 930, controlsW = 130, screenW = 1080, bumpW = 40))
  }

  @Test fun `the bump is centred on the buttons vertically and stays on screen`() {
    assertEquals(560, OverlayGeometry.bumpY(controlsY = 500, controlsH = 300, screenH = 2000, bumpH = 180))
    assertEquals(0, OverlayGeometry.bumpY(controlsY = -100, controlsH = 100, screenH = 2000, bumpH = 180))
    assertEquals(1820, OverlayGeometry.bumpY(controlsY = 1950, controlsH = 300, screenH = 2000, bumpH = 180))
  }
}
