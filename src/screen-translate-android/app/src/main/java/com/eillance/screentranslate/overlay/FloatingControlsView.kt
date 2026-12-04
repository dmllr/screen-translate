package com.eillance.screentranslate.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.eillance.screentranslate.controls.FloatingAction
import kotlin.math.abs

/**
 * The floating buttons, stacked vertically in one window so they move together.
 * Tap = the button's action, long-press on translate = switch mode, drag anywhere = move.
 * Glyphs are drawn in code so no image assets are needed.
 */
@SuppressLint("ViewConstructor")
class FloatingControlsView(
  context: Context,
  private val onAction: (FloatingAction) -> Unit,
  private val onLongPress: (FloatingAction) -> Unit,
  private val onDrag: (dx: Int, dy: Int) -> Unit,
  private val onDragEnd: () -> Unit,
) : View(context) {

  var actions: List<FloatingAction> = listOf(FloatingAction.TRANSLATE)
    set(value) { field = value; contentDescription = value.joinToString { it.label }; invalidate() }

  var busy = false
    set(value) { field = value; invalidate() }

  var continuous = false
    set(value) { field = value; invalidate() }

  private val density = resources.displayMetrics.density
  val buttonSize = (52 * density).toInt()
  private val gap = (8 * density).toInt()

  fun heightFor(count: Int): Int = count * buttonSize + (count - 1).coerceAtLeast(0) * gap

  private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
  private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE; strokeWidth = 2.5f * density; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE
  }
  private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = 15 * density; isFakeBoldText = true
  }
  private val spinner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE; strokeWidth = 3 * density; color = Color.WHITE
  }
  private val rect = RectF()
  private var sweepStart = 0f

  private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
  private val longPressMs = ViewConfiguration.getLongPressTimeout().toLong()
  private var downX = 0f
  private var downY = 0f
  private var lastX = 0f
  private var lastY = 0f
  private var dragging = false
  private var longPressed = false
  private var pressed: FloatingAction? = null
  private val longPressRunnable = Runnable {
    val action = pressed ?: return@Runnable
    longPressed = true
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    onLongPress(action)
  }

  override fun onDraw(canvas: Canvas) {
    val r = buttonSize / 2f
    actions.forEachIndexed { i, action ->
      val cx = width / 2f
      val cy = i * (buttonSize + gap) + r
      fill.color = colorOf(action)
      canvas.drawCircle(cx, cy, r - density, fill)
      drawGlyph(canvas, action, cx, cy, r)
    }
  }

  private fun colorOf(action: FloatingAction): Int = when (action) {
    FloatingAction.TRANSLATE -> when {
      busy -> 0xCC5C6BC0.toInt()
      continuous -> 0xCCD81B60.toInt()
      else -> 0xCC3F51B5.toInt()
    }
    FloatingAction.DISMISS -> 0xCC00897B.toInt()
    FloatingAction.STOP_RECORDING, FloatingAction.SCREENSHOT -> 0xCC37474F.toInt()
  }

  private fun drawGlyph(canvas: Canvas, action: FloatingAction, cx: Float, cy: Float, r: Float) {
    val s = r * 0.36f
    when (action) {
      FloatingAction.TRANSLATE -> {
        canvas.drawText(if (continuous) "A∞" else "文A", cx, cy + label.textSize / 3, label)
        if (busy) {
          val inset = 3 * density
          rect.set(cx - r + inset, cy - r + inset, cx + r - inset, cy + r - inset)
          canvas.drawArc(rect, sweepStart, 90f, false, spinner)
          sweepStart = (sweepStart + 12f) % 360f
          postInvalidateOnAnimation()
        }
      }
      FloatingAction.DISMISS -> {
        canvas.drawLine(cx - s, cy - s, cx + s, cy + s, glyph)
        canvas.drawLine(cx - s, cy + s, cx + s, cy - s, glyph)
      }
      FloatingAction.STOP_RECORDING -> {
        fill.color = 0xFFEF5350.toInt()
        val h = s * 0.85f
        canvas.drawRoundRect(cx - h, cy - h, cx + h, cy + h, h * 0.3f, h * 0.3f, fill)
      }
      FloatingAction.SCREENSHOT -> {
        // Four corner brackets: the usual "capture the screen" sign.
        val e = s * 0.55f
        for (sx in floatArrayOf(-1f, 1f)) for (sy in floatArrayOf(-1f, 1f)) {
          val x = cx + sx * s
          val y = cy + sy * s
          canvas.drawLine(x, y, x - sx * e, y, glyph)
          canvas.drawLine(x, y, x, y - sy * e, glyph)
        }
      }
    }
  }

  private fun actionAt(y: Float): FloatingAction? {
    val step = buttonSize + gap
    val index = (y / step).toInt()
    if (index !in actions.indices || y - index * step > buttonSize) return null
    return actions[index]
  }

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        downX = event.rawX; downY = event.rawY; lastX = downX; lastY = downY
        dragging = false; longPressed = false
        pressed = actionAt(event.y)
        if (pressed == FloatingAction.TRANSLATE || pressed == FloatingAction.DISMISS) {
          postDelayed(longPressRunnable, longPressMs)
        }
      }
      MotionEvent.ACTION_MOVE -> {
        if (!dragging && (abs(event.rawX - downX) > touchSlop || abs(event.rawY - downY) > touchSlop)) {
          dragging = true
          removeCallbacks(longPressRunnable)
        }
        if (dragging) {
          onDrag((event.rawX - lastX).toInt(), (event.rawY - lastY).toInt())
          lastX = event.rawX; lastY = event.rawY
        }
      }
      MotionEvent.ACTION_UP -> {
        removeCallbacks(longPressRunnable)
        val action = pressed
        when {
          dragging -> onDragEnd()
          !longPressed && action != null -> { performClick(); onAction(action) }
        }
      }
      MotionEvent.ACTION_CANCEL -> removeCallbacks(longPressRunnable)
    }
    return true
  }

  override fun performClick(): Boolean = super.performClick()

  private val FloatingAction.label: String
    get() = when (this) {
      FloatingAction.STOP_RECORDING -> "Stop screen recording"
      FloatingAction.TRANSLATE -> "Translate the screen"
      FloatingAction.DISMISS -> "Dismiss the translation"
      FloatingAction.SCREENSHOT -> "Share a screenshot"
    }
}
