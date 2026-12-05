package com.eillance.screentranslate.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.input.InputManager
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.eillance.screentranslate.controls.FloatingAction
import com.eillance.screentranslate.ocr.Box

/**
 * Owns the overlay windows: the full-screen translation layer, the floating buttons and the
 * choice popup. The buttons can [collapse] into a bump on the screen edge.
 *
 * The translation layer has two personalities:
 *  - **Tap mode, showing:** opaque and touchable. Tapping a block offers to copy it; tapping
 *    elsewhere dismisses the translation.
 *  - **Pass-through** (tap mode idle, continuous mode): FLAG_NOT_TOUCHABLE. Android 12+ only lets
 *    touches through an overlay whose window alpha is <= the system's obscuring limit (0.8), so the
 *    layer is slightly translucent then.
 *
 * The layer is a normal (non-secure) window: continuous mode compares frames against a reference
 * captured *with* the overlay showing, so it never needs to be invisible to capture.
 */
@SuppressLint("ClickableViewAccessibility")
class OverlayController(
  private val context: Context,
  onAction: (FloatingAction) -> Unit,
  onLongPress: (FloatingAction) -> Unit,
  private val onBlockTap: (item: OverlayItem, screenBox: Box) -> Unit,
  private val onEmptyTap: () -> Unit,
  /** Any touch on the buttons (or the bump), so the caller can tell they are in use. */
  private val onInteraction: () -> Unit,
) {
  enum class LayerMode { INTERACTIVE, PASS_THROUGH }

  private val wm = context.getSystemService(WindowManager::class.java)
  private val density = context.resources.displayMetrics.density

  val popup = ChoicePopup(context)

  val translations = TranslationOverlayView(context).apply {
    var ignoreGesture = false
    setOnTouchListener { _, e ->
      when (e.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          ignoreGesture = popup.consumesTouch()
          popup.dismiss()
        }
        MotionEvent.ACTION_UP -> if (!ignoreGesture) {
          val item = itemAt(e.x, e.y)
          if (item != null) onBlockTap(item, viewBoxOf(item)) else onEmptyTap()
        }
      }
      true
    }
  }
  private var layerMode = LayerMode.PASS_THROUGH
  private var translationParams = fullScreenParams(layerMode)
  private var translationsAttached = false

  val controls: FloatingControlsView = FloatingControlsView(
    context,
    onAction = { popup.dismiss(); onInteraction(); onAction(it) },
    onLongPress = { popup.dismiss(); onInteraction(); onLongPress(it) },
    onDrag = { dx, dy ->
      popup.dismiss()
      onInteraction()
      controlsParams.x += dx
      controlsParams.y += dy
      updateControls()
    },
    onDragEnd = { if (controls.collapsed) { keepControlsOnScreen(); updateControls() } else snapControlsToEdge() },
    onExpand = { expand(); onInteraction() },
  )

  /** Where the expanded buttons were when they collapsed (the bump may move up or down since). */
  private var expandedX = 0

  private val controlsParams = WindowManager.LayoutParams(
    controls.buttonSize, controls.heightFor(1), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
    PixelFormat.TRANSLUCENT,
  ).apply {
    gravity = Gravity.TOP or Gravity.START
    x = context.resources.displayMetrics.widthPixels - controls.buttonSize - (8 * density).toInt()
    y = (context.resources.displayMetrics.heightPixels * 0.35f).toInt()
  }

  val isAttached: Boolean get() = controls.parent != null

  fun attach() {
    if (!translationsAttached) {
      wm.addView(translations, translationParams)
      translationsAttached = true
    }
    // Added after the translation layer so the buttons stay on top.
    if (controls.parent == null) wm.addView(controls, controlsParams)
  }

  fun detach() {
    popup.dismiss()
    if (translationsAttached) runCatching { wm.removeViewImmediate(translations) }
    translationsAttached = false
    if (controls.parent != null) runCatching { wm.removeViewImmediate(controls) }
  }

  fun setActions(actions: List<FloatingAction>) {
    if (actions == controls.actions && (controls.collapsed || controlsParams.height == controls.heightFor(actions.size))) return
    controls.actions = actions
    if (controls.collapsed) return  // the new size applies when they expand
    controlsParams.height = controls.heightFor(actions.size)
    keepControlsOnScreen()
    updateControls()
  }

  /** Shrinks the buttons into a small bump on the nearer screen edge. */
  fun collapse() {
    if (controls.collapsed || controls.parent == null) return
    popup.dismiss()
    expandedX = controlsParams.x
    val metrics = context.resources.displayMetrics
    val x = OverlayGeometry.bumpX(controlsParams.x, controlsParams.width, metrics.widthPixels, controls.bumpWidth)
    controlsParams.y = OverlayGeometry.bumpY(controlsParams.y, controlsParams.height, metrics.heightPixels, controls.bumpHeight)
    controlsParams.x = x
    controlsParams.width = controls.bumpWidth
    controlsParams.height = controls.bumpHeight
    controls.bumpOnLeft = x == 0
    controls.collapsed = true
    updateControls()
  }

  fun expand() {
    if (!controls.collapsed) return
    controls.collapsed = false
    val height = controls.heightFor(controls.actions.size)
    controlsParams.x = expandedX
    controlsParams.y = controlsParams.y + controls.bumpHeight / 2 - height / 2
    controlsParams.width = controls.buttonSize
    controlsParams.height = height
    keepControlsOnScreen()
    updateControls()
  }

  fun setLayerMode(mode: LayerMode) {
    if (mode == layerMode) return
    layerMode = mode
    translationParams = fullScreenParams(mode)
    if (translationsAttached) wm.updateViewLayout(translations, translationParams)
  }

  /**
   * Hides our windows so the next captured frame shows only the underlying app, or the app with
   * the translations when [keepTranslations].
   */
  fun hideForCapture(keepTranslations: Boolean = false) {
    popup.dismiss()
    if (!keepTranslations) translations.visibility = View.INVISIBLE
    controls.visibility = View.INVISIBLE
  }

  fun showAfterCapture() {
    translations.visibility = View.VISIBLE
    controls.visibility = View.VISIBLE
  }

  /** The buttons' bounds in screen coordinates. */
  fun controlsBox(): Box {
    val loc = IntArray(2)
    controls.getLocationOnScreen(loc)
    return Box(loc[0], loc[1], loc[0] + controlsParams.width, loc[1] + controlsParams.height)
  }

  /**
   * Screen areas change detection must ignore: the buttons (they move and animate) and the status
   * bar (clock, notification icons). In screen coordinates, which match the captured frame.
   */
  fun volatileAreas(): List<Box> {
    val pad = (4 * density).toInt()
    val c = controlsBox()
    val controlsArea = Box(c.left - pad, c.top - pad, c.right + pad, c.bottom + pad)
    val statusBar = Box(0, 0, Int.MAX_VALUE / 2, statusBarHeight())
    return listOf(controlsArea, statusBar)
  }

  /** After a rotation: put the buttons back on an edge of the new screen. */
  fun onScreenChanged() {
    popup.dismiss()
    expand()
    snapControlsToEdge()
  }

  private fun statusBarHeight(): Int {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val insets = wm.currentWindowMetrics.windowInsets
        .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.displayCutout())
      return insets.top
    }
    @SuppressLint("InternalInsetResource", "DiscouragedApi")
    val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
    return if (id > 0) context.resources.getDimensionPixelSize(id) else (24 * density).toInt()
  }

  private fun updateControls() {
    if (controls.parent != null) runCatching { wm.updateViewLayout(controls, controlsParams) }
  }

  private fun keepControlsOnScreen() {
    val screenH = context.resources.displayMetrics.heightPixels
    controlsParams.y = controlsParams.y.coerceIn(0, maxOf(0, screenH - controlsParams.height))
  }

  private fun snapControlsToEdge() {
    val screenW = context.resources.displayMetrics.widthPixels
    val margin = (8 * density).toInt()
    val w = controlsParams.width
    controlsParams.x = if (controlsParams.x + w / 2 < screenW / 2) margin else screenW - w - margin
    keepControlsOnScreen()
    updateControls()
  }

  private fun fullScreenParams(mode: LayerMode): WindowManager.LayoutParams {
    var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
      WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
      WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    if (mode != LayerMode.INTERACTIVE) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    return WindowManager.LayoutParams(
      WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
      alpha = if (mode == LayerMode.INTERACTIVE) 1f else maxPassThroughAlpha()
    }
  }

  private fun maxPassThroughAlpha(): Float =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
    } else {
      1f
    }
}
