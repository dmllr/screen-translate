package com.eillance.screentranslate.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.eillance.screentranslate.R
import com.eillance.screentranslate.controls.FloatingAction
import kotlin.math.abs

/**
 * The floating buttons, stacked vertically in one window so they move together.
 * Tap = the button's action (on the busy translate button: cancel), long-press on translate =
 * switch mode, drag anywhere = move.
 * When [collapsed] the view is a small bump on the screen edge instead: tap = expand, drag = move
 * it up or down. Its touch area reaches further in than the drawn bump, past edge zones that
 * some phones keep for themselves (e.g. Sony's Side Sense).
 * The translate button shows the app's icon (it means translate), or a copy sign in copy mode; the
 * other glyphs are drawn in code.
 */
@SuppressLint("ViewConstructor")
class FloatingControlsView(
  context: Context,
  private val onAction: (FloatingAction) -> Unit,
  private val onLongPress: (FloatingAction) -> Unit,
  private val onDrag: (dx: Int, dy: Int) -> Unit,
  private val onDragEnd: () -> Unit,
  private val onExpand: () -> Unit,
) : View(context) {

  var actions: List<FloatingAction> = listOf(FloatingAction.TRANSLATE)
    set(value) { field = value; contentDescription = value.joinToString { it.label }; invalidate() }

  /** Working: the translate button spins, and a tap on it cancels. */
  var busy = false
    set(value) {
      field = value
      if (!collapsed) contentDescription = actions.joinToString { it.label }
      invalidate()
    }

  var continuous = false
    set(value) { field = value; invalidate() }

  /** Translation is off: the translate button finds text to copy, and shows a copy sign. */
  var copyMode = false
    set(value) {
      field = value
      if (!collapsed) contentDescription = actions.joinToString { it.label }
      invalidate()
    }

  var collapsed = false
    set(value) {
      field = value
      contentDescription = if (value) "Show the Copy & Translate buttons" else actions.joinToString { it.label }
      invalidate()
    }

  /** Which screen edge the collapsed bump leans against. */
  var bumpOnLeft = false
    set(value) { field = value; invalidate() }

  private val density = resources.displayMetrics.density
  val buttonSize = (52 * density).toInt()
  private val gap = (8 * density).toInt()

  fun heightFor(count: Int): Int = count * buttonSize + (count - 1).coerceAtLeast(0) * gap

  /** Window size of the collapsed bump; only [bumpVisibleWidth] of its width is drawn. */
  val bumpWidth = (32 * density).toInt()
  val bumpHeight = (64 * density).toInt()
  private val bumpVisibleWidth = 12 * density

  private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
  private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE; strokeWidth = 2.5f * density; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE
  }
  // The app icon's monochrome artwork: its "A" is cut out, so the button's colour shows through.
  private val appIcon = context.getDrawable(R.drawable.ic_notification)!!.mutate()
  private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = 11 * density; isFakeBoldText = true
  }
  private val spinner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE; strokeWidth = 3 * density; color = Color.WHITE
  }
  private val rect = RectF()
  private val copyPath = Path()
  private val bumpFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x993F51B5.toInt() }
  private val bumpGrip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = 0xB3FFFFFF.toInt(); strokeWidth = 2 * density; strokeCap = Paint.Cap.ROUND
  }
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
    if (collapsed) {
      drawBump(canvas)
      return
    }
    val r = buttonSize / 2f
    actions.forEachIndexed { i, action ->
      val cx = width / 2f
      val cy = i * (buttonSize + gap) + r
      fill.color = colorOf(action)
      canvas.drawCircle(cx, cy, r - density, fill)
      drawGlyph(canvas, action, cx, cy, r)
    }
  }

  /** A pill whose outer half is past the screen edge, so only the inner side shows rounded. */
  private fun drawBump(canvas: Canvas) {
    val w = width.toFloat()
    val h = height.toFloat()
    val v = bumpVisibleWidth
    val cx = if (bumpOnLeft) {
      canvas.drawRoundRect(-v, 0f, v, h, v, v, bumpFill)
      v / 2
    } else {
      canvas.drawRoundRect(w - v, 0f, w + v, h, v, v, bumpFill)
      w - v / 2
    }
    canvas.drawLine(cx, h * 0.35f, cx, h * 0.65f, bumpGrip)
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
        if (copyMode) drawCopySign(canvas, cx, cy, s) else drawAppIcon(canvas, cx, cy, r)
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

  private fun drawAppIcon(canvas: Canvas, cx: Float, cy: Float, r: Float) {
    val half = r * 0.62f
    val top = if (continuous) cy - half - r * 0.12f else cy - half
    appIcon.setBounds((cx - half).toInt(), top.toInt(), (cx + half).toInt(), (top + 2 * half).toInt())
    appIcon.draw(canvas)
    // Continuous mode keeps its sign under the icon (the colour alone would not tell it apart).
    if (continuous) canvas.drawText("∞", cx, cy + r * 0.78f, label)
  }

  /** Two overlapping sheets, the usual copy sign. */
  private fun drawCopySign(canvas: Canvas, cx: Float, cy: Float, s: Float) {
    val w = s * 0.75f
    val h = s * 0.95f
    val o = s * 0.3f
    val corner = s * 0.2f
    // The back sheet shows only its left and top edges, behind the front one.
    copyPath.reset()
    copyPath.moveTo(cx - o - w, cy - o + h)
    copyPath.lineTo(cx - o - w, cy - o - h + corner)
    copyPath.quadTo(cx - o - w, cy - o - h, cx - o - w + corner, cy - o - h)
    copyPath.lineTo(cx - o + w, cy - o - h)
    canvas.drawPath(copyPath, glyph)
    canvas.drawRoundRect(cx + o - w, cy + o - h, cx + o + w, cy + o + h, corner, corner, glyph)
  }

  private fun actionAt(y: Float): FloatingAction? {
    val step = buttonSize + gap
    val index = (y / step).toInt()
    if (index !in actions.indices || y - index * step > buttonSize) return null
    return actions[index]
  }

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    if (collapsed) {
      onBumpTouch(event)
      return true
    }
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

  private fun onBumpTouch(event: MotionEvent) {
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> { downY = event.rawY; lastY = downY; dragging = false }
      MotionEvent.ACTION_MOVE -> {
        if (!dragging && abs(event.rawY - downY) > touchSlop) dragging = true
        if (dragging) {
          onDrag(0, (event.rawY - lastY).toInt())
          lastY = event.rawY
        }
      }
      MotionEvent.ACTION_UP -> if (dragging) onDragEnd() else { performClick(); onExpand() }
    }
  }

  override fun performClick(): Boolean = super.performClick()

  private val FloatingAction.label: String
    get() = when (this) {
      FloatingAction.STOP_RECORDING -> "Stop screen recording"
      FloatingAction.TRANSLATE -> when {
        busy -> if (copyMode) "Stop finding text" else "Stop translating"
        copyMode -> "Find text to copy"
        else -> "Translate the screen"
      }
      FloatingAction.DISMISS -> if (copyMode) "Dismiss the text marks" else "Dismiss the translation"
      FloatingAction.SCREENSHOT -> "Share a screenshot"
    }
}
