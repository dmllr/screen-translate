package com.eillance.screentranslate.assist

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The app's side of being the system's digital assistant. The system keeps this service bound
 * while the app is the selected assistant; the assist gesture or button opens an
 * [AssistantSession]. Being the assistant also lets the app ask for a screenshot of the current
 * screen at any time ([requestScreenshot]), without screen recording.
 */
class AssistantService : VoiceInteractionService() {

  override fun onReady() {
    super.onReady()
    current = this
    _active.value = true
  }

  override fun onShutdown() {
    if (current === this) {
      current = null
      _active.value = false
    }
    super.onShutdown()
  }

  companion object {
    /** Set in [AssistantSession]'s show arguments when the session exists only to deliver a screenshot. */
    const val EXTRA_SCREENSHOT_REQUEST = "com.eillance.screentranslate.SCREENSHOT_REQUEST"

    @Volatile private var current: AssistantService? = null
    private val _active = MutableStateFlow(false)

    /** True while the app is the active assistant and its service is running in this process. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    /** Whether the user selected this app as the digital assistant in the system settings. */
    fun isSelected(context: Context): Boolean =
      isActiveService(context, ComponentName(context, AssistantService::class.java))

    /**
     * Opens an invisible session that receives a screenshot in
     * [AssistantSession.onHandleScreenshot]. Main thread only.
     * @return false when the app is not the active assistant.
     */
    fun requestScreenshot(): Boolean {
      val service = current ?: return false
      // The system only takes the screenshot when assist data is requested too; the structure
      // that comes with it is ignored.
      service.showSession(
        Bundle().apply { putBoolean(EXTRA_SCREENSHOT_REQUEST, true) },
        VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT,
      )
      return true
    }
  }
}
