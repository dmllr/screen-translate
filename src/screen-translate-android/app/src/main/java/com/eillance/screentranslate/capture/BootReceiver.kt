package com.eillance.screentranslate.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import com.eillance.screentranslate.app

/** Brings the floating buttons back after a reboot or an app update, if they were on. */
class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
    if (!context.app.settings.current.floatingEnabled || !Settings.canDrawOverlays(context)) return
    try {
      ScreenTranslateService.show(context)
    } catch (e: IllegalStateException) {
      // ForegroundServiceStartNotAllowedException is an IllegalStateException.
      Log.w(TAG, "could not restore the floating buttons", e)
    }
  }

  private companion object {
    const val TAG = "BootReceiver"
  }
}
