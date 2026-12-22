package com.ghiam.callrecorder.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

/**
 * Nút ghi âm nổi trên màn hình cuộc gọi. Dùng TYPE_ACCESSIBILITY_OVERLAY nên
 * không cần quyền "Hiển thị trên ứng dụng khác". Có thể kéo để đổi vị trí.
 */
class RecordOverlay(
    private val service: AccessibilityService,
    private val onClick: () -> Unit,
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private var view: TextView? = null

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.END
        x = lastX ?: dp(12)
        y = lastY ?: dp(140)
    }

    val isShown get() = view != null

    fun show(recording: Boolean) {
        if (view == null) {
            val v = createView()
            runCatching { wm.addView(v, params) }.onSuccess { view = v }
        }
        update(recording, null)
    }

    /** [elapsedMs] != null: hiện thời gian đang ghi. */
    fun update(recording: Boolean, elapsedMs: Long?) {
        val v = view ?: return
        v.text = when {
            !recording -> "●  Ghi âm"
            elapsedMs != null -> "■  %02d:%02d".format(elapsedMs / 60_000, elapsedMs / 1000 % 60)
            else -> "■  Dừng"
        }
        (v.background as GradientDrawable).apply {
            if (recording) {
                colors = intArrayOf(Color.parseColor("#E5484D"), Color.parseColor("#C2185B"))
            } else {
                colors = intArrayOf(Color.parseColor("#2F5BEA"), Color.parseColor("#6A3DE8"))
            }
        }
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createView(): TextView = TextView(service).apply {
        setTextColor(Color.WHITE)
        textSize = 15f
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        fontFeatureSettings = "tnum"
        setPadding(dp(18), dp(12), dp(18), dp(12))
        background = GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TL_BR
            cornerRadius = dp(28).toFloat()
            setStroke(dp(1), Color.argb(90, 255, 255, 255))
        }
        elevation = dp(8).toFloat()

        val slop = ViewConfiguration.get(service).scaledTouchSlop
        var downX = 0f; var downY = 0f
        var startX = 0; var startY = 0
        var moved = false
        setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = params.x; startY = params.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) moved = true
                    if (moved) {
                        params.x = startX - dx.toInt() // gravity END: x tính từ mép phải
                        params.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(this, params) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        lastX = params.x; lastY = params.y
                    } else {
                        onClick()
                    }
                }
            }
            true
        }
    }

    private fun dp(v: Int) = (v * density).toInt()

    companion object {
        // Nhớ vị trí nút giữa các cuộc gọi
        private var lastX: Int? = null
        private var lastY: Int? = null
    }
}
