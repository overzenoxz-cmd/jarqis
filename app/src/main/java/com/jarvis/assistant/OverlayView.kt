package com.jarvis.assistant

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/** Tampilan UI melayang yang muncul saat Jarvis dipanggil. Butuh izin "tampil di atas aplikasi lain". */
class OverlayView(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: LinearLayout? = null
    private var message: TextView? = null

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(context, id)

    fun show(text: String) {
        if (!Settings.canDrawOverlays(context)) return
        if (root == null) {
            val title = TextView(context).apply {
                this.text = "JARVIS"
                textSize = 11f
                letterSpacing = 0.15f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(color(R.color.jarvis_primary))
            }
            val msg = TextView(context).apply {
                textSize = 17f
                maxWidth = context.resources.displayMetrics.widthPixels - dp(64)
                setTextColor(color(R.color.jarvis_text))
                setPadding(0, dp(4), 0, 0)
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(14), dp(20), dp(16))
                background = GradientDrawable().apply {
                    setColor(color(R.color.jarvis_surface))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(2), color(R.color.jarvis_primary))
                }
                addView(title)
                addView(msg)
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(72)
            }
            wm.addView(box, lp)
            root = box
            message = msg
        }
        message?.text = text
    }

    fun hide() {
        root?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        root = null
        message = null
    }
}
