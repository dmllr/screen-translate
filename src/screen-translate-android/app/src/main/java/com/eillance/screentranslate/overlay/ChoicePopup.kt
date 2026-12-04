package com.eillance.screentranslate.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import com.eillance.screentranslate.ocr.Box

/** One entry of a [ChoicePopup]. */
data class Choice(val label: String, val onChoose: () -> Unit)

/**
 * A small menu in its own overlay window, placed next to an anchor (a text block, the buttons).
 * A touch anywhere else closes it.
 */
class ChoicePopup(private val context: Context) {
  private val wm = context.getSystemService(WindowManager::class.java)
  private val density = context.resources.displayMetrics.density
  private var view: View? = null

  /** When the popup last closed: the touch that closed it must not also act on what lies below. */
  private var closedAt = 0L

  val isShowing: Boolean get() = view != null

  /** True while showing or just closed by an outside touch, which other windows should then ignore. */
  fun consumesTouch(): Boolean = isShowing || SystemClock.uptimeMillis() - closedAt < OUTSIDE_TOUCH_GRACE_MS

  @SuppressLint("ClickableViewAccessibility")
  fun show(anchor: Box, choices: List<Choice>) {
    dismiss()
    val menu = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      background = GradientDrawable().apply { setColor(0xF2202124.toInt()); cornerRadius = 14 * density }
      elevation = 8 * density
      val pad = (4 * density).toInt()
      setPadding(0, pad, 0, pad)
      choices.forEach { addView(item(it)) }
      setOnTouchListener { _, e ->
        if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) dismiss()
        false
      }
    }
    menu.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
    val metrics = context.resources.displayMetrics
    val (x, y) = OverlayGeometry.placePopup(
      anchor, menu.measuredWidth, menu.measuredHeight, metrics.widthPixels, metrics.heightPixels, (6 * density).toInt(),
    )
    val params = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      this.x = x
      this.y = y
    }
    wm.addView(menu, params)
    view = menu
  }

  fun dismiss() {
    val v = view ?: return
    view = null
    closedAt = SystemClock.uptimeMillis()
    runCatching { wm.removeViewImmediate(v) }
  }

  private fun item(choice: Choice) = TextView(context).apply {
    text = choice.label
    setTextColor(Color.WHITE)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    val h = (18 * density).toInt()
    val v = (12 * density).toInt()
    setPadding(h, v, h, v)
    minWidth = (160 * density).toInt()
    background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, Color.WHITE.toDrawable())
    setOnClickListener {
      dismiss()
      choice.onChoose()
    }
  }

  private companion object {
    const val OUTSIDE_TOUCH_GRACE_MS = 400L
  }
}
