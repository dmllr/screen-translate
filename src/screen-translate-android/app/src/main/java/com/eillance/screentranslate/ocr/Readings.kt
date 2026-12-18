package com.eillance.screentranslate.ocr

import kotlin.math.max

/**
 * Judges the readers' results for one line against each other. A reader drops the letters it has
 * no classes for, so the CJK + Latin reader reads "пятница, 18 декабря" as a confident ", 18": too
 * few characters for the line's length is the sign that another reader should try.
 */
object Readings {
  /** Lines with room for fewer character heights than this are too short to judge. */
  private const val MIN_ASPECT = 3f
  /** Characters per character height below which letters were probably skipped. */
  private const val MIN_DENSITY = 0.6f

  /** True when [text] is too short for a line of [box]'s length. */
  fun looksIncomplete(text: String, box: Box, vertical: Boolean): Boolean {
    val long = if (vertical) box.height else box.width
    val short = max(1, if (vertical) box.width else box.height)
    val aspect = long.toFloat() / short
    if (aspect < MIN_ASPECT) return false
    return text.codePointCount(0, text.length) < MIN_DENSITY * aspect
  }

  /**
   * Whether an add-on reader's [alt] reads the line better than [current]: more confidently, or
   * completely where [current] is not. Length alone never demotes a reading, as a box can hold
   * icons (the status bar) that make a correct reading look short.
   */
  fun isBetter(alt: CtcDecoder.Result, current: CtcDecoder.Result, box: Box, vertical: Boolean, minConfidence: Float): Boolean {
    if (alt.text.isBlank()) return false
    if (current.text.isBlank() || alt.confidence > current.confidence) return true
    return alt.confidence >= minConfidence &&
      looksIncomplete(current.text, box, vertical) && !looksIncomplete(alt.text, box, vertical)
  }
}
