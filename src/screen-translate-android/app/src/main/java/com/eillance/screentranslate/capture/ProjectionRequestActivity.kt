package com.eillance.screentranslate.capture

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Invisible activity that shows the system's screen recording consent dialog on behalf of the
 * floating buttons (a service cannot) and hands the answer to [ScreenTranslateService].
 */
class ProjectionRequestActivity : ComponentActivity() {

  private var answered = false

  private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    answered = true
    ScreenTranslateService.onProjectionResult(this, result.resultCode, result.data)
    finish()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (savedInstanceState == null) launcher.launch(captureIntent(this))
  }

  override fun onDestroy() {
    // Finished without an answer (noHistory, or the system dropped the dialog): the service is
    // still waiting, with its buttons busy and unable to fold, so tell it there is no recording.
    if (isFinishing && !answered) {
      runCatching { ScreenTranslateService.onProjectionResult(this, RESULT_CANCELED, null) }
        .onFailure { Log.w("ProjectionRequest", "could not tell the service the consent was dropped", it) }
    }
    super.onDestroy()
  }

  companion object {
    fun intent(context: Context): Intent =
      Intent(context, ProjectionRequestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun captureIntent(context: Context): Intent {
      val mpm = context.getSystemService(MediaProjectionManager::class.java)
      // Overlay coordinates assume the whole display is captured, so ask for the full display
      // rather than offering "single app" sharing on Android 14+.
      return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
      } else {
        mpm.createScreenCaptureIntent()
      }
    }
  }
}
