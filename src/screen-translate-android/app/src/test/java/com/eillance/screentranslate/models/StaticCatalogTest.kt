package com.eillance.screentranslate.models

import org.junit.Assert.assertEquals
import org.junit.Test

class StaticCatalogTest {
  private fun ids(vararg codes: String) = StaticCatalog.readersFor(codes.toList()).map { it.id }

  @Test fun `recommends a reader for each script the core reader cannot read`() {
    assertEquals(listOf("ocr-rec-cyrillic"), ids("ru"))
    assertEquals(listOf("ocr-rec-cyrillic", "ocr-rec-korean"), ids("uk", "en", "ko", "ru"))
  }

  @Test fun `core scripts and unknown languages need nothing`() {
    assertEquals(emptyList<String>(), ids("en", "ja", "zh", "el", "de"))
    assertEquals(emptyList<String>(), ids("xx", "iw"))
  }
}
