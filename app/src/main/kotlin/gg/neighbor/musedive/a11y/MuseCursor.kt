// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.a11y

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as Params
import gg.neighbor.musedive.CursorImage
import gg.neighbor.musedive.museDive

internal class CursorMotion(
    val start: Long, private val x0: Float, private val y0: Float,
    val targetX: Float, val targetY: Float, private val travel: Long, val hold: Long,
    val swipe: Boolean = true, val secondTap: Long = 0,
) {
    private fun progress(now: Long): Float {
        val t = ((now - start).toFloat() / travel.coerceAtLeast(1)).coerceIn(0f, 1f)
        return if (swipe) t else 1 - (1 - t) * (1 - t) * (1 - t)
    }
    fun x(now: Long) = x0 + (targetX - x0) * progress(now)
    fun y(now: Long) = y0 + (targetY - y0) * progress(now)
    fun opacity(now: Long) = 1f - ((now - start - hold - 480) / 240f).coerceIn(0f, 1f)
}

/** Only the service owns the overlay. Gesture dispatch never waits for the UI thread or an animation. */
class MuseCursor(private val service: PilotAccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val windows by lazy { service.getSystemService(WindowManager::class.java) }
    private var view: Pointer? = null
    private var motion: CursorMotion? = null

    fun tap(x: Float, y: Float, hold: Long, secondTap: Long = 0) {
        val start = SystemClock.uptimeMillis()
        main.post {
            val old = motion
            show(CursorMotion(start, old?.x(start) ?: x, old?.y(start) ?: y, x, y, 125, hold, false, secondTap))
        }
    }

    fun swipe(x: Float, y: Float, endX: Float, endY: Float, duration: Long) {
        val start = SystemClock.uptimeMillis()
        main.post { show(CursorMotion(start, x, y, endX, endY, duration, duration)) }
    }

    private fun show(next: CursorMotion) {
        if (PilotAccessibilityService.current !== service) return
        motion = next
        if (view == null) {
            val pointer = Pointer()
            val flags = Params.FLAG_NOT_TOUCHABLE or Params.FLAG_NOT_FOCUSABLE or
                Params.FLAG_LAYOUT_IN_SCREEN or Params.FLAG_LAYOUT_NO_LIMITS
            val params = Params(Params.MATCH_PARENT, Params.MATCH_PARENT,
                Params.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.START
                if (Build.VERSION.SDK_INT >= 30) {
                    setFitInsetsTypes(0)
                    layoutInDisplayCutoutMode = Params.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
            // Losing the service token during a transition must not fail the phone command.
            try {
                windows.addView(pointer, params)
                view = pointer
            } catch (_: WindowManager.BadTokenException) {
                motion = null
            } catch (_: SecurityException) {
                motion = null
            } catch (_: WindowManager.InvalidDisplayException) {
                motion = null
            }
        }
        view?.invalidate()
    }

    fun clear() {
        main.removeCallbacksAndMessages(null)
        motion = null
        view?.let { runCatching { windows.removeViewImmediate(it) } }
        view = null
    }

    private inner class Pointer : View(service) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeJoin = Paint.Join.ROUND
            isFilterBitmap = true
        }
        private val origin = IntArray(2)
        private val density = resources.displayMetrics.density
        private val arrow = Path().apply {
            moveTo(0f, 0f)
            lineTo(4f, 25f)
            lineTo(10f, 19f)
            lineTo(15f, 29f)
            lineTo(20f, 26f)
            lineTo(15f, 16f)
            lineTo(24f, 15f)
            close()
        }
        private val dest = RectF()
        // The custom image is decoded once per path change; a failed decode is
        // remembered too, so a broken file falls back to the arrow without
        // retrying on every frame.
        private var imagePath: String? = null
        private var image: Bitmap? = null
        private var imageLoaded = false

        private fun customImage(): Bitmap? {
            val path = service.museDive.prefs.cursorImage.value
            if (!imageLoaded || path != imagePath) {
                imagePath = path
                image = CursorImage.load(path)
                imageLoaded = true
            }
            return image
        }

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            isFocusable = false
        }

        override fun onDraw(canvas: Canvas) {
            val m = motion ?: return
            val now = SystemClock.uptimeMillis()
            val alpha = m.opacity(now)
            if (alpha <= 0f) {
                main.post { if (motion === m) clear() }
                return
            }
            getLocationOnScreen(origin)
            canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
            canvas.scale(density, density)
            if (!m.swipe) {
                ripple(canvas, m, now - m.start)
                if (m.secondTap > 0) ripple(canvas, m, now - m.start - m.secondTap)
            }
            val x = m.x(now) / density
            val y = m.y(now) / density
            canvas.translate(x, y)
            val custom = customImage()
            if (custom != null) {
                // Centred on the tap point, fitted into a 28dp box; no edge
                // flip, the centre is the hotspot wherever it lands.
                val scale = 28f / maxOf(custom.width, custom.height)
                val w = custom.width * scale
                val h = custom.height * scale
                dest.set(-w / 2, -h / 2, w / 2, h / 2)
                paint.style = Paint.Style.FILL
                paint.alpha = (255 * alpha).toInt()
                canvas.drawBitmap(custom, null, dest, paint)
            } else {
                canvas.scale(if (x + 26 > width / density) -1f else 1f, if (y + 31 > height / density) -1f else 1f)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f
                paint.color = 0xFF321A14.toInt()
                paint.alpha = (125 * alpha).toInt()
                canvas.drawPath(arrow, paint)
                paint.strokeWidth = 2.5f
                paint.color = android.graphics.Color.WHITE
                paint.alpha = (255 * alpha).toInt()
                canvas.drawPath(arrow, paint)
                paint.style = Paint.Style.FILL
                paint.color = ORANGE
                paint.alpha = (255 * alpha).toInt()
                canvas.drawPath(arrow, paint)
            }
            // No frames are needed while a stationary pointer waits for the fade.
            val age = now - m.start
            val still = if (m.swipe) age >= m.hold else age >= m.secondTap + 380
            if (still && age < m.hold + 480) {
                postInvalidateDelayed(m.hold + 480 - age)
            } else postInvalidateOnAnimation()
        }

        private fun ripple(canvas: Canvas, m: CursorMotion, age: Long) {
            if (age !in 0..380L) return
            val t = age / 380f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f - 1.5f * t
            paint.color = ORANGE
            paint.alpha = (225 * (1 - t)).toInt()
            canvas.drawCircle(m.targetX / density, m.targetY / density, 5 + 29 * t * (2 - t), paint)
        }
    }

    private companion object { const val ORANGE = 0xFFE5532D.toInt() }
}
