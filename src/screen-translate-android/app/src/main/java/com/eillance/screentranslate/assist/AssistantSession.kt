package com.eillance.screentranslate.assist

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.util.Log
import com.eillance.screentranslate.capture.ScreenTranslateService

class AssistantSessionService : VoiceInteractionSessionService() {
  override fun onNewSession(args: Bundle?): VoiceInteractionSession = AssistantSession(this)
}

/**
 * A session without UI. Opened by the user (assist gesture or button) it hands over to
 * [ScreenTranslateService]: show the floating buttons, or translate if they are already there.
 * Opened by [AssistantService.requestScreenshot] it only passes the screenshot on.
 */
class AssistantSession(context: Context) : VoiceInteractionSession(context) {
  private val handler = Handler(Looper.getMainLooper())

  override fun onCreate() {
    super.onCreate()
    setUiEnabled(false)
  }

  override fun onShow(args: Bundle?, showFlags: Int) {
    super.onShow(args, showFlags)
    Log.d(TAG, "onShow flags=$showFlags request=${args?.getBoolean(AssistantService.EXTRA_SCREENSHOT_REQUEST)}")
    if (args?.getBoolean(AssistantService.EXTRA_SCREENSHOT_REQUEST) == true) {
      // The screenshot normally arrives within a few hundred ms; never leave the session open.
      handler.postDelayed(::hide, AssistScreenshots.TIMEOUT_MS)
      return
    }
    try {
      ScreenTranslateService.onAssistGesture(context)
    } catch (e: IllegalStateException) {
      Log.w(TAG, "Android did not let the app start its service", e)
    }
    hide()
  }

  override fun onHandleScreenshot(screenshot: Bitmap?) {
    Log.d(TAG, "screenshot ${screenshot?.let { "${it.width}x${it.height} ${it.config}" }}")
    if (AssistScreenshots.deliver(screenshot)) hide()
  }

  override fun onHide() {
    handler.removeCallbacksAndMessages(null)
    super.onHide()
  }

  private companion object {
    const val TAG = "AssistantSession"
  }
}
