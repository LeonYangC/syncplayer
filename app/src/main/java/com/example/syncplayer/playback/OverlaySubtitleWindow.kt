package com.example.syncplayer.playback

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.roundToInt

class OverlaySubtitleWindow(private val context: Context) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val prefs = context.getSharedPreferences("overlay_subtitle_position", Context.MODE_PRIVATE)
    private var textView: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var settings = OverlaySubtitleSettings()
    private var lastText: String? = null

    fun applySettings(value: OverlaySubtitleSettings) {
        settings = value
        if (!value.enabled || !Settings.canDrawOverlays(context)) {
            hide()
            return
        }
        ensureView()
        textView?.textSize = value.fontSizeSp.toFloat()
        textView?.background = background(value.backgroundAlpha)
        params?.let {
            it.flags = flags(value.touchThrough)
            runCatching { windowManager.updateViewLayout(textView, it) }
        }
        render(lastText)
    }

    fun render(text: String?) {
        lastText = text
        val view = textView ?: return
        if (text.isNullOrBlank()) {
            view.visibility = View.GONE
        } else {
            view.text = text
            view.visibility = View.VISIBLE
        }
    }

    fun hide() {
        textView?.let { runCatching { windowManager.removeView(it) } }
        textView = null
        params = null
    }

    private fun ensureView() {
        if (textView != null) return
        val density = context.resources.displayMetrics.density
        val view = TextView(context).apply {
            setTextColor(Color.WHITE)
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
            gravity = Gravity.CENTER
            maxWidth = context.resources.displayMetrics.widthPixels - (32 * density).roundToInt()
            setPadding(
                (14 * density).roundToInt(),
                (8 * density).roundToInt(),
                (14 * density).roundToInt(),
                (8 * density).roundToInt()
            )
            background = background(settings.backgroundAlpha)
            setOnTouchListener(DragTouchListener())
        }
        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags(settings.touchThrough),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", (16 * density).roundToInt())
            y = prefs.getInt("y", (context.resources.displayMetrics.heightPixels * 0.72f).roundToInt())
        }
        runCatching { windowManager.addView(view, layoutParams) }
            .onSuccess {
                textView = view
                params = layoutParams
                render(lastText)
            }
    }

    private fun flags(touchThrough: Boolean): Int {
        var result = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (touchThrough) result = result or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return result
    }

    private fun background(alphaPercent: Int) = GradientDrawable().apply {
        cornerRadius = 12 * context.resources.displayMetrics.density
        setColor(Color.argb((alphaPercent.coerceIn(0, 100) * 2.55f).roundToInt(), 0, 0, 0))
    }

    private inner class DragTouchListener : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val layoutParams = params ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = layoutParams.x
                    startY = layoutParams.y
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    layoutParams.x = startX + (event.rawX - downRawX).roundToInt()
                    layoutParams.y = startY + (event.rawY - downRawY).roundToInt()
                    windowManager.updateViewLayout(view, layoutParams)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.edit().putInt("x", layoutParams.x).putInt("y", layoutParams.y).apply()
                    return true
                }
            }
            return false
        }
    }
}
