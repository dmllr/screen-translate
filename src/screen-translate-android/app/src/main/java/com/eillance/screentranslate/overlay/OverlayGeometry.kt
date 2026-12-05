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

  /** Left edge of the collapsed buttons' bump: on the screen edge nearer to the buttons. */
  fun bumpX(controlsX: Int, controlsW: Int, screenW: Int, bumpW: Int): Int =
    if (controlsX + controlsW / 2 < screenW / 2) 0 else screenW - bumpW

  /** Top of the bump: centred on the buttons, kept on screen. */
  fun bumpY(controlsY: Int, controlsH: Int, screenH: Int, bumpH: Int): Int =
    (controlsY + controlsH / 2 - bumpH / 2).coerceIn(0, maxOf(0, screenH - bumpH))
}
