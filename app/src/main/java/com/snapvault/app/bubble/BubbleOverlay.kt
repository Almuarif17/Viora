package com.snapvault.app.bubble

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The floating SnapVault bubble, drawn as a TYPE_ACCESSIBILITY_OVERLAY window
 * by the accessibility service — no "display over other apps" permission
 * needed, and it stays above every app (even the lock screen).
 *
 *  - tap: open SnapVault (auto-extracts a clipboard link when present)
 *  - long-press: quick panel (paste & download, browser, hide bubble)
 *  - drag: move; snaps to the nearest edge and can never leave the screen
 *
 * The ring glows when a video is detected on the current screen.
 */
class BubbleOverlay(
    private val context: Context,
    private val onTap: () -> Unit,
    private val onLongPress: (anchorY: Int) -> Unit
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val prefs: SharedPreferences =
        context.getSharedPreferences("snapvault_bubble", Context.MODE_PRIVATE)
    private var view: BubbleView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var sizePx = 0
    private var glowing = false

    val isShowing get() = view != null

    private fun screen(): Rect =
        if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds
        else context.resources.displayMetrics.let { Rect(0, 0, it.widthPixels, it.heightPixels) }

    @SuppressLint("ClickableViewAccessibility")
    fun show(sizeDp: Int = 56) {
        if (view != null) return
        sizePx = (sizeDp * context.resources.displayMetrics.density).roundToInt()
        val params = WindowManager.LayoutParams(
            sizePx, sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        place(params)
        val v = BubbleView(context).also { it.glow = glowing }
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        var dragging = false; var longFired = false
        val longPress = Runnable {
            if (!dragging) {
                longFired = true
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLongPress(params.y + sizePx / 2)
            }
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y
                    dragging = false; longFired = false
                    v.held = true; v.invalidate()
                    v.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!dragging && !longFired && hypot(dx, dy) > slop) {
                        dragging = true; v.removeCallbacks(longPress)
                    }
                    if (dragging) {
                        val b = screen()
                        params.x = (startX + dx.toInt()).coerceIn(b.left, b.right - sizePx)
                        params.y = (startY + dy.toInt()).coerceIn(b.top, b.bottom - sizePx)
                        runCatching { wm.updateViewLayout(v, params) }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(longPress)
                    v.held = false; v.invalidate()
                    when {
                        dragging -> snap(v, params)
                        !longFired && e.actionMasked == MotionEvent.ACTION_UP -> {
                            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            onTap()
                        }
                    }
                }
            }
            true
        }
        runCatching { wm.addView(v, params) }.onSuccess { view = v; lp = params }
    }

    fun setGlow(value: Boolean) {
        glowing = value
        view?.let { it.glow = value; it.invalidate() }
    }

    fun reposition() {
        val v = view ?: return
        val params = lp ?: return
        place(params)
        runCatching { wm.updateViewLayout(v, params) }
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null; lp = null
    }

    private fun place(params: WindowManager.LayoutParams) {
        val b = screen()
        val right = prefs.getBoolean("right", true)
        val yFrac = prefs.getFloat("yFrac", 0.35f)
        params.x = if (right) b.right - sizePx else b.left
        params.y = (b.top + yFrac * (b.height() - sizePx)).roundToInt()
            .coerceIn(b.top, b.bottom - sizePx)
    }

    private fun snap(v: View, params: WindowManager.LayoutParams) {
        val b = screen()
        val right = params.x + sizePx / 2 > b.centerX()
        val target = if (right) b.right - sizePx else b.left
        val yFrac = ((params.y - b.top).toFloat() / (b.height() - sizePx).coerceAtLeast(1)).coerceIn(0f, 1f)
        prefs.edit().putBoolean("right", right).putFloat("yFrac", yFrac).apply()
        ValueAnimator.ofInt(params.x, target).apply {
            duration = 200
            addUpdateListener { params.x = it.animatedValue as Int; runCatching { wm.updateViewLayout(v, params) } }
            start()
        }
    }

    /** Glossy orb with a gradient ring and a download arrow. Glows when media is on screen. */
    private class BubbleView(context: Context) : View(context) {
        var held = false
        var glow = false
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f; val cy = height / 2f
            val r = width / 2f * if (held) 0.86f else 0.94f
            // Halo
            paint.shader = RadialGradient(
                cx, cy, r * 1.15f,
                intArrayOf(if (glow) 0x6638E1FF else 0x2222E4FF, 0x00000000), null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r * 1.15f, paint)
            // Body
            paint.shader = RadialGradient(
                cx - r * 0.3f, cy - r * 0.35f, r * 1.1f,
                intArrayOf(0xFF22304F.toInt(), 0xFF101A30.toInt(), 0xFF070B14.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r * 0.78f, paint)
            // Ring
            paint.shader = SweepGradient(
                cx, cy,
                intArrayOf(0xFF38E1FF.toInt(), 0xFF8B5CFF.toInt(), 0xFFFF4FD8.toInt(), 0xFF38E1FF.toInt()),
                null
            )
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * (if (glow) 0.16f else 0.11f)
            canvas.drawCircle(cx, cy, r * 0.8f, paint)
            paint.style = Paint.Style.FILL
            // Gloss
            paint.shader = RadialGradient(
                cx - r * 0.25f, cy - r * 0.35f, r * 0.45f,
                intArrayOf(0x66FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx - r * 0.25f, cy - r * 0.35f, r * 0.45f, paint)
            paint.shader = null
            // Download arrow
            paint.color = Color.WHITE
            paint.strokeWidth = r * 0.14f
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.style = Paint.Style.STROKE
            val ax = cx; val ay = cy - r * 0.34f; val by = cy + r * 0.22f
            canvas.drawLine(ax, ay, ax, by, paint)
            canvas.drawLine(ax - r * 0.3f, by - r * 0.3f, ax, by, paint)
            canvas.drawLine(ax + r * 0.3f, by - r * 0.3f, ax, by, paint)
            canvas.drawLine(cx - r * 0.42f, cy + r * 0.5f, cx + r * 0.42f, cy + r * 0.5f, paint)
        }
    }
}
