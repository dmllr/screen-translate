package com.eillance.screentranslate.assist

import android.content.Intent
import android.os.RemoteException
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * Android only lists an assistant that names a speech recognizer. The app does not recognize
 * speech, so every request is refused with an error.
 */
class AssistRecognitionService : RecognitionService() {
  override fun onStartListening(recognizerIntent: Intent?, listener: Callback) {
    try {
      listener.error(SpeechRecognizer.ERROR_CLIENT)
    } catch (e: RemoteException) {
      Log.w(TAG, "recognition client went away", e)
    }
  }

  override fun onCancel(listener: Callback) = Unit

  override fun onStopListening(listener: Callback) = Unit

  private companion object {
    const val TAG = "AssistRecognition"
  }
}
