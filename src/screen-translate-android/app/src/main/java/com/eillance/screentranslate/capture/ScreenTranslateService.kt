package com.eillance.screentranslate.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.graphics.createBitmap
import com.eillance.screentranslate.R
import com.eillance.screentranslate.app
import com.eillance.screentranslate.assist.AssistScreenshots
import com.eillance.screentranslate.assist.AssistShot
import com.eillance.screentranslate.assist.AssistantService
import com.eillance.screentranslate.controls.CaptureRoute
import com.eillance.screentranslate.controls.ControlsState
import com.eillance.screentranslate.controls.FloatingAction
import com.eillance.screentranslate.controls.FloatingButtons
import com.eillance.screentranslate.controls.IdleTimer
import com.eillance.screentranslate.lang.Languages
import com.eillance.screentranslate.ocr.Box
import com.eillance.screentranslate.ocr.Frame
import com.eillance.screentranslate.overlay.Choice
import com.eillance.screentranslate.overlay.OverlayController
import com.eillance.screentranslate.overlay.OverlayController.LayerMode
import com.eillance.screentranslate.overlay.OverlayItem
import com.eillance.screentranslate.overlay.TranslationOverlayView
import com.eillance.screentranslate.pipeline.NotReadyException
import com.eillance.screentranslate.pipeline.PipelineResult
import com.eillance.screentranslate.pipeline.TranslatedBlock
import com.eillance.screentranslate.settings.TranslateMode
import com.eillance.screentranslate.share.ScreenshotSharer
import com.eillance.screentranslate.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Service holding the floating buttons, the overlay windows and, while it runs, the screen
 * recording (MediaProjection). It is a foreground service only while recording, which Android
 * requires; otherwise the visible overlay keeps the process alive, and if the system stops it
 * anyway, the buttons are gone until they are shown again.
 *
 * The buttons stay up until the user hides them, collapsing into a bump on the screen edge after
 * a while without use (a setting, 15 s by default). As the system assistant they are shown only
 * on demand instead ([onDemand]). Screen images come from the recording, which the user starts
 * from the buttons, or, when the app is the system assistant, from assist screenshots, which need
 * no recording ([FloatingButtons.routeFor]).
 *
 * Tap mode:        translate → hide our windows → grab a clean frame → OCR + translate → show.
 *                  Tapping the button again while it works cancels the translation; tapping
 *                  share cancels it too and shares the screen as it was, without waiting.
 *                  Text left untranslated (already in the target language) is marked, to copy.
 * Copy mode:       translation is off; the same, but the found text blocks are only marked, to
 *                  copy them. No language detection or translation model is loaded.
 * Continuous mode: poll recorded frames and compare them with a reference captured with the
 *                  current translations showing; when the content changes and then settles,
 *                  re-translate. See [ChangeDetector].
 */
class ScreenTranslateService : Service() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pipeline").apply { priority = Thread.NORM_PRIORITY + 1 } }
    .asCoroutineDispatcher()

  private class Recording(val projection: MediaProjection, val capturer: ScreenCapturer)

  /** The clean frame and what is drawn over it, for copying and sharing; [translated] or only marked. */
  private class Shown(val frame: Frame, val translated: Boolean)

  private sealed interface Capture {
    class Taken(val frame: Frame) : Capture
    class Failed(val message: String) : Capture
  }

  private lateinit var overlay: OverlayController
  private lateinit var sharer: ScreenshotSharer
  private var recording: Recording? = null
  /** Set while the consent dialog is up: translate once recording has started. */
  private var awaitingConsent = false
  /** The run waiting for the recording consent only finds the text. */
  private var findOnlyAfterConsent = false
  private var continuousJob: Job? = null
  /** A tap-mode translation in progress; tapping the busy button cancels it. */
  private var translateJob: Job? = null
  private var busy = false
    set(value) {
      field = value
      overlay.controls.busy = value
      if (!value) collapseTimer.restart()
    }
  private val collapseTimer = IdleTimer(scope, { app.settings.current.foldAfterSec * 1000L }) {
    when {
      // Never fold the buttons away while they show progress or wait for the consent dialog.
      busy || awaitingConsent -> restartCollapseTimer()
      // On demand, the translation layer goes too: keep it while a translation is being read.
      onDemand && overlay.translations.isShowingSomething -> restartCollapseTimer()
      onDemand -> removeControls()
      else -> overlay.collapse()
    }
  }
  private var shown: Shown? = null
  /** The clean frame the pipeline is reading, in either mode; sharing stops the reading and shares it. */
  private var reading: Frame? = null
  private val changeDetector = ChangeDetector()
  /** The models take hundreds of MB; free them when nobody has translated for a while. */
  private val unloadTimer = IdleTimer(scope, UNLOAD_MODELS_AFTER_MS) {
    worker.executor.execute {
      app.pipeline.close()
      Log.i(TAG, "models unloaded after ${UNLOAD_MODELS_AFTER_MS / 60_000} idle minutes")
    }
  }

  /**
   * The idle timers count time asleep too, but their delays do not run while the device sleeps:
   * catch up when the screen turns on, so a timeout that passed with the screen off acts at once.
   */
  private val screenOn = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      collapseTimer.recheck()
      unloadTimer.recheck()
    }
  }

  /** Off in copy mode, where the button only finds text to copy. */
  private val translating get() = app.settings.current.translationOn
  /** Continuous mode keeps translations current; copy mode has none, so it is always tap mode. */
  private val continuous get() = app.settings.current.let { it.mode == TranslateMode.CONTINUOUS && it.translationOn }
  /**
   * As the assistant (and not recording) the buttons come with the assist gesture and leave
   * entirely when idle, instead of folding into the bump. No overlay window then stays up, so
   * Android shows no "displaying over other apps" notice between uses.
   */
  private val onDemand get() =
    recording == null && (AssistantService.active.value || AssistantService.isSelected(this))
  private val route get() = FloatingButtons.routeFor(recording != null, AssistantService.active.value, continuous)

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    overlay = OverlayController(
      this,
      onAction = ::onAction,
      onLongPress = { toggleMode() },
      onBlockTap = ::offerCopy,
      onEmptyTap = ::clearOverlay,
      onInteraction = ::restartCollapseTimer,
    )
    sharer = ScreenshotSharer(this)
    scope.launch {
      app.settings.state.distinctUntilChangedBy { it.mode to it.translationOn }.collect { applyMode() }
    }
    scope.launch {
      AssistantService.active.collect {
        refreshControls()
        // Becoming the assistant: a bump that is already up goes away once idle.
        if (overlay.isAttached) collapseTimer.restart()
      }
    }
    ContextCompat.registerReceiver(this, screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_SHOW -> showControls()
      // Restarted by the system after the process was killed.
      null -> if (app.settings.current.floatingEnabled && !onDemand) showControls() else stopSelf()
      ACTION_HIDE -> {
        app.settings.update { it.copy(floatingEnabled = false) }
        stopSelf()
      }
      ACTION_ASSIST_GESTURE -> onAssistGesture()
      ACTION_STOP_RECORDING -> stopRecording()
      ACTION_PROJECTION_RESULT -> onProjectionResult(intent)
    }
    return START_STICKY
  }

  /**
   * @param remember bring the buttons back after a reboot, which an on-demand showing does not ask for.
   * @return false if the app may not draw over other apps.
   */
  private fun showControls(remember: Boolean = true): Boolean {
    if (!Settings.canDrawOverlays(this)) {
      toast("Allow Copy & Translate to draw over other apps")
      startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      stopSelf()
      return false
    }
    if (remember) app.settings.update { it.copy(floatingEnabled = true) }
    if (overlay.isAttached) return true
    overlay.expand()
    overlay.attach()
    running = true
    refreshControls()
    collapseTimer.restart()
    return true
  }

  /**
   * The on-demand buttons are idle: remove every overlay window. The service stays to keep the
   * models loaded for the next call, until they unload or Android stops it.
   */
  private fun removeControls() {
    clearOverlay()
    overlay.detach()
    running = false
  }

  private fun restartCollapseTimer() {
    collapseTimer.restart()
  }

  private fun refreshControls() {
    val state = ControlsState(
      recording = recording != null,
      assistant = AssistantService.active.value,
      overlayShowing = overlay.translations.isShowingSomething,
      continuous = continuous,
    )
    overlay.controls.continuous = state.continuous
    overlay.controls.copyMode = !translating
    overlay.setActions(FloatingButtons.actionsFor(state))
  }

  // --- user actions -------------------------------------------------------------------------

  private fun onAction(action: FloatingAction) {
    when (action) {
      FloatingAction.TRANSLATE -> if (translateJob?.isActive == true) cancelTranslation() else translate()
      FloatingAction.DISMISS -> clearOverlay()
      FloatingAction.STOP_RECORDING -> stopRecording()
      FloatingAction.SCREENSHOT -> offerScreenshot()
    }
  }

  /** @param findOnly only find the text to copy, even with translation on. */
  private fun translate(findOnly: Boolean = false) {
    when (route) {
      CaptureRoute.START_RECORDING -> {
        findOnlyAfterConsent = findOnly
        requestRecording()
      }
      CaptureRoute.RECORDING, CaptureRoute.ASSIST ->
        if (continuous) reference = null  // force a refresh on the next tick
        else launchTranslation(findOnly = findOnly)
    }
  }

  private fun launchTranslation(startDelayMs: Long = 0, findOnly: Boolean = false) {
    if (translateJob?.isActive == true) return
    translateJob = scope.launch {
      delay(startDelayMs)
      translateOnce(findOnly)
    }
  }

  /** Stops at once: the windows come back and nothing is shown; the worker drops the rest. */
  private fun cancelTranslation() {
    translateJob?.cancel()
    translateJob = null
  }

  /**
   * The assist gesture brings the buttons, and translates too. Without "translate right away"
   * it only finds the text to copy, and the translate button translates; in copy mode it then
   * only brings the buttons (to share a screenshot, say).
   */
  private fun onAssistGesture() {
    val s = app.settings.current
    val findOnly = !s.assistTranslates
    val act = s.assistTranslates || s.translationOn
    when {
      overlay.isAttached -> if (act) translateAgain(findOnly) else {
        overlay.expand()
        collapseTimer.restart()
      }
      // The hidden on-demand buttons stand in for the bump: come back (and translate).
      onDemand -> if (showControls(remember = false) && act) translateAgain(findOnly)
      else -> showControls()
    }
  }

  /** A fresh translation (or text search), even if one is showing. */
  private fun translateAgain(findOnly: Boolean = false) {
    overlay.expand()
    collapseTimer.restart()
    if (!continuous && overlay.translations.isShowingSomething) clearOverlay()
    translate(findOnly)
  }

  private fun toggleMode() {
    if (!translating) {
      toast("Continuous translation needs translation on")
      return
    }
    val next = if (continuous) TranslateMode.TAP else TranslateMode.CONTINUOUS
    app.settings.update { it.copy(mode = next) }
    toast(if (next == TranslateMode.CONTINUOUS) "Continuous translation on" else "Tap-to-translate mode")
    if (next == TranslateMode.CONTINUOUS && recording == null) requestRecording()
  }

  private fun clearOverlay() {
    overlay.popup.dismiss()
    overlay.translations.clear()
    shown = null
    if (!continuous) overlay.setLayerMode(LayerMode.PASS_THROUGH)
    refreshControls()
  }

  private fun applyMode() {
    continuousJob?.cancel()
    clearOverlay()
    reference = null
    overlay.translations.interactive = !continuous
    overlay.setLayerMode(LayerMode.PASS_THROUGH)
    if (continuous && recording != null) continuousJob = scope.launch { continuousLoop() }
    // Copy mode keeps no translation models in memory.
    if (!translating) worker.executor.execute { app.pipeline.releaseTranslation() }
    refreshControls()
  }

  private fun offerCopy(item: OverlayItem, screenBox: Box) {
    val choices = if (!item.mark) {
      listOf(
        Choice("Copy original") { copy("Original text", item.original) },
        Choice("Copy translation") { copy("Translation", item.text) },
      )
    } else {
      listOf(
        Choice("Copy text") { copy("Text", item.original) },
        Choice("Copy all text") {
          copy("Text", overlay.translations.shownItems.joinToString("\n\n") { it.original })
        },
      )
    }
    overlay.popup.show(screenBox, choices)
  }

  private fun copy(label: String, text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13+ confirms copies itself.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toast("Copied")
  }

  private fun offerScreenshot() {
    if (translateJob?.isActive == true || reading != null) {
      stopAndShareOriginal()
      return
    }
    val current = shown
    if (current == null || !overlay.translations.isShowingSomething) {
      scope.launch { shareFreshScreenshot() }
      return
    }
    // Only marks: the screen as it is, without them.
    if (!current.translated) {
      scope.launch { share(current.frame.toBitmap()) }
      return
    }
    overlay.popup.show(
      overlay.controlsBox(),
      listOf(
        Choice("Share original") { scope.launch { share(current.frame.toBitmap()) } },
        Choice("Share translated") {
          scope.launch { share(current.frame.toBitmap().also(overlay.translations::renderOnto)) }
        },
      ),
    )
  }

  /**
   * Text is being found or translated: stop at once and share the screen as it was, without
   * anything drawn over it. Continuous mode starts its loop over once the share sheet is up.
   */
  private fun stopAndShareOriginal() {
    val frame = reading
    val tap = translateJob?.takeIf { it.isActive }
    val loop = continuousJob.takeIf { tap == null && frame != null }
    translateJob = null
    reading = null
    scope.launch {
      tap?.cancelAndJoin()
      loop?.cancelAndJoin()
      if (frame == null) {
        // Not captured yet (the consent dialog was settling, say): take the screen now.
        shareFreshScreenshot()
      } else {
        busy = true
        try {
          // Not on the worker: it may still be in native code that only stops at its next check.
          share(withContext(Dispatchers.Default) { frame.toBitmap() })
        } finally {
          busy = false
        }
      }
      if (loop != null && continuousJob === loop && continuous && recording != null) {
        continuousJob = scope.launch { continuousLoop() }
      }
    }
  }

  private suspend fun shareFreshScreenshot() {
    if (busy) return
    busy = true
    try {
      when (val capture = captureClean()) {
        is Capture.Taken -> share(withContext(Dispatchers.Default) { capture.frame.toBitmap() })
        is Capture.Failed -> toast(capture.message)
      }
    } finally {
      busy = false
    }
  }

  private suspend fun share(bitmap: Bitmap) {
    try {
      sharer.share(bitmap)
    } catch (e: IOException) {
      Log.e(TAG, "screenshot not saved", e)
      toast("Could not save the screenshot: ${e.message}")
    }
  }

  // --- screen recording ---------------------------------------------------------------------

  private fun requestRecording() {
    if (awaitingConsent) return
    awaitingConsent = true
    busy = true
    startActivity(ProjectionRequestActivity.intent(this))
  }

  private fun onProjectionResult(intent: Intent) {
    awaitingConsent = false
    busy = false
    val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
    val data = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
    if (resultCode != Activity.RESULT_OK || data == null || recording != null) return
    if (startRecording(resultCode, data)) {
      if (continuous) {
        continuousJob?.cancel()
        continuousJob = scope.launch { continuousLoop() }
      } else {
        // Let the consent dialog and its activity animate away before the first capture.
        launchTranslation(startDelayMs = CONSENT_DIALOG_SETTLE_MS, findOnly = findOnlyAfterConsent)
      }
    }
  }

  private fun startRecording(resultCode: Int, data: Intent): Boolean {
    // Must be in the foreground with type mediaProjection *before* obtaining the projection.
    enterForeground()
    val proj = getSystemService(MediaProjectionManager::class.java).getMediaProjection(resultCode, data)
    if (proj == null) {
      leaveForeground()
      toast("Screen recording could not start")
      return false
    }
    proj.registerCallback(object : MediaProjection.Callback() {
      // Also called when the user stops sharing from the status bar.
      override fun onStop() { onRecordingStopped() }
    }, Handler(Looper.getMainLooper()))
    val (w, h) = screenSize()
    recording = Recording(proj, ScreenCapturer(proj, w, h, resources.displayMetrics.densityDpi))
    refreshControls()
    return true
  }

  private fun stopRecording() {
    recording?.projection?.stop()
    onRecordingStopped()
  }

  private fun onRecordingStopped() {
    val rec = recording ?: return
    recording = null
    continuousJob?.cancel()
    rec.capturer.release()
    clearOverlay()
    leaveForeground()
    refreshControls()
    // Back to on demand, for the assistant: idle buttons (or a bump) go away.
    if (overlay.isAttached) collapseTimer.restart()
  }

  // --- tap mode -----------------------------------------------------------------------------

  private suspend fun translateOnce(findOnly: Boolean = false) {
    if (busy) return
    busy = true
    val translate = translating && !findOnly
    try {
      val frame = when (val capture = captureClean()) {
        is Capture.Taken -> capture.frame
        is Capture.Failed -> { toast(capture.message); return }
      }
      reading = frame
      val result = process(frame, translate)
      if (render(result, frame, translate)) {
        overlay.setLayerMode(LayerMode.INTERACTIVE)
      } else {
        toast("No text found")
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: NotReadyException) {
      toast(e.message ?: "Models missing")
    } catch (e: Exception) {
      Log.e(TAG, "translation failed", e)
      toast((if (translate) "Translation failed: " else "Finding text failed: ") + e.message)
    } finally {
      reading = null
      busy = false
      refreshControls()
    }
  }

  /** Hides our windows, waits for the compositor to produce a frame without them, and grabs it. */
  private suspend fun captureClean(): Capture {
    overlay.hideForCapture()
    try {
      return when (route) {
        CaptureRoute.RECORDING -> {
          val cap = recording?.capturer ?: return Capture.Failed("Screen recording is off")
          // Frames composed before our windows have really gone still show them, and while the
          // screen animates they keep coming: only count frames from after the hide was drawn.
          awaitDisplayFrames(HIDE_FRAMES)
          val gen = cap.generation
          // A still screen sends no new frame; the latest one is then already without our windows.
          cap.captureAfter(gen, timeoutMs = STILL_SCREEN_WAIT_MS)?.let(Capture::Taken)
            ?: Capture.Failed("Screen capture not ready yet")
        }
        CaptureRoute.ASSIST -> {
          // Assist screenshots give no frame signal: allow a couple of frames for our windows to go.
          delay(ASSIST_HIDE_MS)
          when (val shot = AssistScreenshots.take()) {
            is AssistShot.Taken -> Capture.Taken(withContext(worker) { shot.bitmap.toFrame() })
            is AssistShot.Unavailable -> Capture.Failed(shot.message)
          }
        }
        CaptureRoute.START_RECORDING -> Capture.Failed("Screen recording is off")
      }
    } finally {
      overlay.showAfterCapture()
    }
  }

  /** Waits for [count] display frames to start (on the main thread). */
  private suspend fun awaitDisplayFrames(count: Int) {
    val choreographer = Choreographer.getInstance()
    repeat(count) {
      suspendCancellableCoroutine { cont ->
        val callback = Choreographer.FrameCallback { cont.resumeWith(Result.success(Unit)) }
        choreographer.postFrameCallback(callback)
        cont.invokeOnCancellation { choreographer.removeFrameCallback(callback) }
      }
    }
  }

  // --- continuous mode ----------------------------------------------------------------------

  /**
   * Signature of the screen *as the user sees it*, i.e. captured with our current translations
   * showing. An unchanged screen reproduces it exactly, overlay included, so only real content
   * changes (outside the buttons and status bar) differ from it.
   */
  private var reference: ChangeDetector.Signature? = null

  private suspend fun continuousLoop() {
    var last: ChangeDetector.Signature? = null
    while (scope.isActive) {
      delay(app.settings.current.continuousIntervalMs)
      if (busy) continue
      val cap = recording?.capturer ?: return
      val frame = cap.captureLatest() ?: continue
      val sig = withContext(worker) { changeDetector.signature(frame, overlay.volatileAreas()) }
      val ref = reference
      // Re-translate only once the content differs from the reference AND has stopped changing
      // (two consecutive matching samples), so scrolling or animations don't cause a refresh storm.
      val settled = last != null && !changeDetector.changed(sig, last)
      last = sig
      if (ref != null && (!changeDetector.changed(sig, ref) || !settled)) continue
      refreshContinuous()
      last = null
    }
  }

  private suspend fun refreshContinuous() {
    busy = true
    try {
      // The current translations stay up while the new ones are computed; they are hidden only
      // for the single clean frame, so there is no visible blank period.
      val frame = (captureClean() as? Capture.Taken)?.frame ?: return
      reading = frame
      val result = process(frame)
      val cap = recording?.capturer ?: return
      if (!continuous) return
      val gen = cap.generation
      render(result, frame)
      // Reference = the first frame composited with the new overlay. If the overlay did not change
      // (same translations) no new frame comes and the timeout returns the current one, which is right.
      delay(32)
      val shownFrame = cap.captureAfter(gen, timeoutMs = 300) ?: return
      reference = withContext(worker) { changeDetector.signature(shownFrame, overlay.volatileAreas()) }
    } catch (e: NotReadyException) {
      toast(e.message ?: "Models missing")
      app.settings.update { it.copy(mode = TranslateMode.TAP) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "continuous refresh failed", e)
    } finally {
      reading = null
      busy = false
    }
  }

  /** Runs the pipeline on the worker; the models load on first use and unload when idle. */
  private suspend fun process(frame: Frame, translate: Boolean = translating): PipelineResult =
    try {
      onWorker { cancelled -> app.pipeline.process(frame, cancelled, translate) }
    } finally {
      unloadTimer.restart()
    }

  /**
   * Runs [block] on the worker. Unlike withContext, cancelling the caller returns at once instead
   * of waiting for native code that cannot be interrupted; [block] is told through its argument
   * and stops at its next check.
   */
  private suspend fun <T> onWorker(block: (cancelled: () -> Boolean) -> T): T =
    suspendCancellableCoroutine { cont ->
      val cancelled = AtomicBoolean(false)
      cont.invokeOnCancellation { cancelled.set(true) }
      worker.executor.execute {
        if (cancelled.get()) return@execute
        // Ignored if the caller was cancelled meanwhile.
        cont.resumeWith(runCatching { block(cancelled::get) })
      }
    }

  // --- rendering ----------------------------------------------------------------------------

  /** @return true if anything is displayed. */
  /** @param translated whether [result] was translated, or only found the text (copy mode). */
  private fun render(result: PipelineResult, frame: Frame, translated: Boolean = translating): Boolean {
    if (!translated) return renderMarks(result, frame)
    val items = result.blocks.mapNotNull { tb ->
      val text = tb.translation?.takeIf { it.isNotBlank() }
      when {
        text != null -> {
          val (bg, fg) = TranslationOverlayView.colorsFor(frame, tb.block.box)
          OverlayItem(tb.block.box, text, tb.block.text, bg, fg)
        }
        // Not translated (already in the target language, say): still marked, to copy. Continuous
        // mode lets taps through, so a mark there would only be in the way.
        !continuous && tb.block.text.isNotBlank() -> markOf(tb)
        else -> null
      }
    }
    val missingModels = result.missingModels.takeIf { it.isNotEmpty() }?.let { missing ->
      "Missing translation models: " + missing.joinToString { "${Languages.name(it.first)} → ${Languages.name(it.second)}" } +
        ". Install them in Copy & Translate."
    }
    val banner = listOfNotNull(missingModels, unreadableHint(result)).joinToString("\n").ifEmpty { null }
    overlay.translations.show(items, result.frameWidth, result.frameHeight, banner, app.settings.current.overlayOpacity)
    val showing = items.isNotEmpty() || banner != null
    shown = if (showing) Shown(frame, translated = true) else null
    refreshControls()
    return showing
  }

  /** Copy mode: mark every block found, to tap and copy. */
  private fun renderMarks(result: PipelineResult, frame: Frame): Boolean {
    val items = result.blocks.filter { it.block.text.isNotBlank() }.map(::markOf)
    val banner = unreadableHint(result)
    overlay.translations.show(items, result.frameWidth, result.frameHeight, banner, 1f)
    val showing = items.isNotEmpty() || banner != null
    shown = if (showing) Shown(frame, translated = false) else null
    refreshControls()
    return showing
  }

  /**
   * Names the readers to get when text was found that no installed reader could read, if the
   * phone's languages need readers that are missing. Otherwise null: the text may be an icon.
   */
  private fun unreadableHint(result: PipelineResult): String? {
    if (result.unreadableLines == 0) return null
    val missing = app.models.recommendedReaders().filterNot { app.models.isInstalled(it.id) }
    if (missing.isEmpty()) return null
    return "Some text could not be read. Get " + missing.joinToString { "“${it.title}”" } +
      " under Models in Copy & Translate."
  }

  private fun markOf(tb: TranslatedBlock) = OverlayItem(tb.block.box, tb.block.text, tb.block.text, 0, 0, mark = true)

  // --- lifecycle ----------------------------------------------------------------------------

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    val (w, h) = screenSize()
    recording?.capturer?.resize(w, h)
    clearOverlay()
    // Rotation unfolds the bump onto the new screen's edge; fold it again once idle.
    overlay.onScreenChanged()
    collapseTimer.restart()
    reference = null
  }

  override fun onDestroy() {
    running = false
    unregisterReceiver(screenOn)
    scope.cancel()
    overlay.detach()
    recording?.let { rec ->
      recording = null
      rec.capturer.release()
      rec.projection.stop()
    }
    // Free native models (hundreds of MB) once the queue drains; they reload lazily next time.
    worker.executor.execute { app.pipeline.close() }
    worker.close()
    super.onDestroy()
  }

  private fun enterForeground() {
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
    ServiceCompat.startForeground(this, NOTIFICATION_ID, buildRecordingNotification(), type)
  }

  private fun leaveForeground() = ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)

  private fun screenSize(): Pair<Int, Int> {
    val wm = getSystemService(WindowManager::class.java)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val b = wm.maximumWindowMetrics.bounds
      b.width() to b.height()
    } else {
      @Suppress("DEPRECATION")
      val m = android.util.DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }
      m.widthPixels to m.heightPixels
    }
  }

  private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

  private fun buildRecordingNotification(): Notification {
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(
      NotificationChannel(CHANNEL_ID, "Screen translation", NotificationManager.IMPORTANCE_LOW),
    )
    val open = PendingIntent.getActivity(
      this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_notification)
      .setContentTitle("Screen recording is on")
      .setContentText("Only used for translation; nothing is stored or sent.")
      .setContentIntent(open)
      .setOngoing(true)
      .addAction(0, "Stop recording", servicePendingIntent(2, ACTION_STOP_RECORDING))
      .build()
  }

  private fun servicePendingIntent(requestCode: Int, action: String) = PendingIntent.getService(
    this, requestCode, Intent(this, ScreenTranslateService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
  )

  companion object {
    private const val TAG = "ScreenTranslateService"
    private const val CHANNEL_ID = "screen_translate"
    private const val NOTIFICATION_ID = 1
    private const val CONSENT_DIALOG_SETTLE_MS = 400L
    private const val UNLOAD_MODELS_AFTER_MS = 10 * 60_000L
    private const val ASSIST_HIDE_MS = 50L
    /** Display frames for hidden windows to leave the screen: drawn, then composed. */
    private const val HIDE_FRAMES = 3
    private const val STILL_SCREEN_WAIT_MS = 100L
    private const val ACTION_SHOW = "com.eillance.screentranslate.SHOW"
    private const val ACTION_HIDE = "com.eillance.screentranslate.HIDE"
    private const val ACTION_ASSIST_GESTURE = "com.eillance.screentranslate.ASSIST_GESTURE"
    private const val ACTION_STOP_RECORDING = "com.eillance.screentranslate.STOP_RECORDING"
    private const val ACTION_PROJECTION_RESULT = "com.eillance.screentranslate.PROJECTION_RESULT"
    private const val EXTRA_RESULT_CODE = "result_code"
    private const val EXTRA_RESULT_DATA = "result_data"

    /** True while the floating buttons are up. */
    @Volatile var running: Boolean = false
      private set

    /** @throws IllegalStateException when Android does not let the app start a service now. */
    fun show(context: Context) = start(context, ACTION_SHOW)

    fun hide(context: Context) {
      if (running) context.startService(Intent(context, ScreenTranslateService::class.java).setAction(ACTION_HIDE))
      else context.app.settings.update { it.copy(floatingEnabled = false) }
    }

    /** The user invoked the assistant: show the buttons, or translate if they are up. */
    fun onAssistGesture(context: Context) = start(context, ACTION_ASSIST_GESTURE)

    fun onProjectionResult(context: Context, resultCode: Int, data: Intent?) {
      // Called from the consent activity, which is visible, so the service may start and then
      // enter the foreground for the recording.
      context.startService(
        Intent(context, ScreenTranslateService::class.java)
          .setAction(ACTION_PROJECTION_RESULT)
          .putExtra(EXTRA_RESULT_CODE, resultCode)
          .putExtra(EXTRA_RESULT_DATA, data),
      )
    }

    private fun start(context: Context, action: String) {
      context.startService(Intent(context, ScreenTranslateService::class.java).setAction(action))
    }
  }
}

private fun Frame.toBitmap(): Bitmap =
  createBitmap(width, height).apply { setPixels(argb, 0, width, 0, 0, width, height) }

/** Assist screenshots may be hardware bitmaps, whose pixels cannot be read directly. */
private fun Bitmap.toFrame(): Frame {
  val readable = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
  val pixels = IntArray(readable.width * readable.height)
  readable.getPixels(pixels, 0, readable.width, 0, 0, readable.width, readable.height)
  if (readable !== this) readable.recycle()
  return Frame(pixels, readable.width, readable.height)
}
