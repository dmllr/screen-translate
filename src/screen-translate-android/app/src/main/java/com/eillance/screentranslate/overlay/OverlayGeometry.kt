package com.eillance.screentranslate.overlay

import com.eillance.screentranslate.ocr.Box

/** Pure geometry for the overlay: block hit testing and popup placement. */
object OverlayGeometry {
  /**
   * Index of the block under view point ([x], [y]), or -1. Blocks are in frame coordinates and
   * scaled into the view by ([scaleX], [scaleY]); [slop] (view pixels) widens each block so
   * small lines are easy to hit. Later blocks are drawn on top, so they win.
   */
  fun blockAt(boxes: List<Box>, x: Float, y: Float, scaleX: Float, scaleY: Float, slop: Float): Int {
    for (i in boxes.indices.reversed()) {
      val b = boxes[i]
      if (x >= b.left * scaleX - slop && x < b.right * scaleX + slop &&
        y >= b.top * scaleY - slop && y < b.bottom * scaleY + slop
      ) return i
    }
    return -1
  }

  /**
   * Top-left corner for a popup of [popupW] x [popupH] next to [anchor] (screen coordinates):
   * centred below it when it fits, otherwise above, otherwise clamped onto the screen.
   */
  fun placePopup(anchor: Box, popupW: Int, popupH: Int, screenW: Int, screenH: Int, gap: Int): Pair<Int, Int> {
    val x = (anchor.centerX - popupW / 2f).toInt().coerceIn(0, maxOf(0, screenW - popupW))
    val below = anchor.bottom + gap
    val above = anchor.top - gap - popupH
    val y = when {
      below + popupH <= screenH -> below
      above >= 0 -> above
      else -> below.coerceIn(0, maxOf(0, screenH - popupH))
    }
    return x to y
  }
}
