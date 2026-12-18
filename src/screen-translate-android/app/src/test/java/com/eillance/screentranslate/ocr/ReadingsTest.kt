package com.eillance.screentranslate.ocr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingsTest {
  // The date line of a Russian home screen, as the CJK + Latin reader reads it.
  private val dateLine = Box(353, 435, 720, 484)

  @Test fun `too few characters for a long line look incomplete`() {
    assertTrue(Readings.looksIncomplete(", 18", dateLine, vertical = false))
    assertFalse(Readings.looksIncomplete("пятница, 18 декабря", dateLine, vertical = false))
  }

  @Test fun `short boxes and dense CJK are not judged`() {
    assertFalse(Readings.looksIncomplete("8", Box(256, 21, 297, 59), vertical = false))
    assertFalse(Readings.looksIncomplete("20:43", Box(285, 259, 790, 446), vertical = false))
    assertFalse(Readings.looksIncomplete("スマートコントロール", Box(863, 2049, 1056, 2094), vertical = false))
    assertFalse(Readings.looksIncomplete("縦書き", Box(0, 0, 40, 130), vertical = true))
  }

  @Test fun `a complete reading beats a confident incomplete one`() {
    val core = CtcDecoder.Result(", 18", 0.90f)
    assertTrue(Readings.isBetter(CtcDecoder.Result("пятница, 18 декабря", 0.85f), core, dateLine, false, 0.5f))
    assertFalse(Readings.isBetter(CtcDecoder.Result("пятница, 18 декабря", 0.40f), core, dateLine, false, 0.5f))
  }

  @Test fun `otherwise the more confident reading wins`() {
    val box = Box(0, 0, 100, 40)
    assertTrue(Readings.isBetter(CtcDecoder.Result("Карты", 0.9f), CtcDecoder.Result("", 0f), box, false, 0.5f))
    assertTrue(Readings.isBetter(CtcDecoder.Result("abc", 0.9f), CtcDecoder.Result("abd", 0.6f), box, false, 0.5f))
    assertFalse(Readings.isBetter(CtcDecoder.Result("abc", 0.6f), CtcDecoder.Result("abd", 0.9f), box, false, 0.5f))
    assertFalse(Readings.isBetter(CtcDecoder.Result("", 0f), CtcDecoder.Result("abd", 0.3f), box, false, 0.5f))
    // The status bar's battery level: icons make the box long, and the right reading short.
    val status = Box(714, 17, 1012, 63)
    assertTrue(Readings.isBetter(CtcDecoder.Result("82%", 0.95f), CtcDecoder.Result("女782%", 0.78f), status, false, 0.5f))
  }
}
