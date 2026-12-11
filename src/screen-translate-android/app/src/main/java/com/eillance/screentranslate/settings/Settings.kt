package com.eillance.screentranslate.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TranslateMode {
  /** Translate once each time the bubble is tapped. */
  TAP,
  /** Keep translating while the screen content changes (experimental). */
  CONTINUOUS,
}

data class AppSettings(
  /**
   * Off: copy mode. The button only finds the text on screen, to copy it; no language detection
   * or translation model is loaded.
   */
  val translationOn: Boolean = true,
  val targetLanguage: String = "en",
  /** Used when auto-detection fails or is disabled. */
  val fallbackSourceLanguage: String = "ja",
  val autoDetect: Boolean = true,
  val mode: TranslateMode = TranslateMode.TAP,
  /** Continuous mode: how often to check the screen for changes. */
  val continuousIntervalMs: Long = 700,
  val detectorPackId: String = "ocr-det-v6-small",
  val detectorMaxSide: Int = 1280,
  val translationThreads: Int = 2,
  val overlayOpacity: Float = 0.92f,
  /** Seconds without use before the floating buttons fold into the edge bump. */
  val foldAfterSec: Int = 15,
  /** As the assistant: the assist gesture also translates, rather than only showing the buttons. */
  val assistTranslates: Boolean = true,
  /** The floating buttons are on; they come back after a reboot or an app update. */
  val floatingEnabled: Boolean = false,
)

/** SharedPreferences-backed settings, exposed as a StateFlow so the service reacts to changes. */
class SettingsStore(context: Context) {
  private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
  private val _state = MutableStateFlow(read())
  val state: StateFlow<AppSettings> = _state.asStateFlow()

  val current: AppSettings get() = _state.value

  fun update(transform: (AppSettings) -> AppSettings) {
    val next = transform(_state.value)
    prefs.edit()
      .putBoolean(K_TRANSLATION_ON, next.translationOn)
      .putString(K_TARGET, next.targetLanguage)
      .putString(K_FALLBACK, next.fallbackSourceLanguage)
      .putBoolean(K_AUTO, next.autoDetect)
      .putString(K_MODE, next.mode.name)
      .putLong(K_INTERVAL, next.continuousIntervalMs)
      .putString(K_DETECTOR, next.detectorPackId)
      .putInt(K_DET_SIDE, next.detectorMaxSide)
      .putInt(K_THREADS, next.translationThreads)
      .putFloat(K_OPACITY, next.overlayOpacity)
      .putInt(K_FOLD_AFTER, next.foldAfterSec)
      .putBoolean(K_ASSIST_TRANSLATES, next.assistTranslates)
      .putBoolean(K_FLOATING, next.floatingEnabled)
      .apply()
    _state.value = next
  }

  private fun read(): AppSettings {
    val d = AppSettings()
    return AppSettings(
      translationOn = prefs.getBoolean(K_TRANSLATION_ON, d.translationOn),
      targetLanguage = prefs.getString(K_TARGET, d.targetLanguage) ?: d.targetLanguage,
      fallbackSourceLanguage = prefs.getString(K_FALLBACK, d.fallbackSourceLanguage) ?: d.fallbackSourceLanguage,
      autoDetect = prefs.getBoolean(K_AUTO, d.autoDetect),
      mode = runCatching { TranslateMode.valueOf(prefs.getString(K_MODE, d.mode.name)!!) }.getOrDefault(d.mode),
      continuousIntervalMs = prefs.getLong(K_INTERVAL, d.continuousIntervalMs),
      detectorPackId = prefs.getString(K_DETECTOR, d.detectorPackId) ?: d.detectorPackId,
      detectorMaxSide = prefs.getInt(K_DET_SIDE, d.detectorMaxSide),
      translationThreads = prefs.getInt(K_THREADS, d.translationThreads),
      overlayOpacity = prefs.getFloat(K_OPACITY, d.overlayOpacity),
      foldAfterSec = prefs.getInt(K_FOLD_AFTER, d.foldAfterSec),
      assistTranslates = prefs.getBoolean(K_ASSIST_TRANSLATES, d.assistTranslates),
      floatingEnabled = prefs.getBoolean(K_FLOATING, d.floatingEnabled),
    )
  }

  private companion object {
    const val K_TRANSLATION_ON = "translation_on"
    const val K_TARGET = "target_language"
    const val K_FALLBACK = "fallback_source_language"
    const val K_AUTO = "auto_detect"
    const val K_MODE = "mode"
    const val K_INTERVAL = "continuous_interval_ms"
    const val K_DETECTOR = "detector_pack"
    const val K_DET_SIDE = "detector_max_side"
    const val K_THREADS = "translation_threads"
    const val K_OPACITY = "overlay_opacity"
    const val K_FOLD_AFTER = "fold_after_sec"
    const val K_ASSIST_TRANSLATES = "assist_translates"
    const val K_FLOATING = "floating_enabled"
  }
}
