package com.eillance.screentranslate.capture

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Invisible activity that shows the system's screen recording consent dialog on behalf of the
 * floating buttons (a service cannot) and hands the answer to [ScreenTranslateService].
 */
class ProjectionRequestActivity : ComponentActivity() {

  private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    ScreenTranslateService.onProjectionResult(this, result.resultCode, result.data)
    finish()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (savedInstanceState == null) launcher.launch(captureIntent(this))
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
