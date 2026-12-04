package com.eillance.screentranslate.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Saves a screenshot into the app's cache and opens the share sheet for it. Only the last few
 * screenshots are kept, so the cache does not grow; nothing is written to shared storage.
 */
class ScreenshotSharer(private val context: Context) {
  private val dir = File(context.cacheDir, DIRECTORY)

  /** @throws IOException when the image cannot be written. */
  suspend fun share(bitmap: Bitmap) {
    val file = withContext(Dispatchers.IO) { save(bitmap) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.screenshots", file)
    val send = Intent(Intent.ACTION_SEND)
      .setType("image/png")
      .putExtra(Intent.EXTRA_STREAM, uri)
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  private fun save(bitmap: Bitmap): File {
    if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create $dir")
    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP - 1)?.forEach { it.delete() }
    val file = File(dir, "screenshot-${System.currentTimeMillis()}.png")
    file.outputStream().use { out ->
      if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("PNG encoding failed")
    }
    return file
  }

  private companion object {
    /** Must match res/xml/screenshot_paths.xml. */
    const val DIRECTORY = "screenshots"
    const val KEEP = 3
  }
}
