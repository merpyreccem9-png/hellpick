package dev.hellpick

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView

/**
 * Нажимает на экран. Зажатие сделано цепочкой коротких "продолжающихся" штрихов:
 * пока дорожка должна быть зажата, каждый сегмент продолжает предыдущий.
 * Обе дорожки всегда идут в одном жесте, иначе новый жест отменит текущий.
 */
class TapService : AccessibilityService() {

    companion object {
        @Volatile var inst: TapService? = null
        private const val SEG = 25L

        fun set(lane: Int, down: Boolean) { inst?.setLane(lane, down) }
        fun releaseAll() { inst?.let { s -> s.main.post { s.desired[0] = false; s.desired[1] = false; s.pump() } } }
    }

    private val main = Handler(Looper.getMainLooper())
    private val desired = BooleanArray(2)
    private val strokes = arrayOfNulls<StrokeDescription>(2)
    private var inFlight = false
    private var sx = 1f
    private var sy = 1f
    private var overlay: TextView? = null

    override fun onServiceConnected() {
        inst = this
        val b = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val w = maxOf(b.width(), b.height())
        val h = minOf(b.width(), b.height())
        sx = w.toFloat() / Cfg.REF_W
        sy = h.toFloat() / Cfg.REF_H
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        hideOverlay()
        inst = null
        super.onDestroy()
    }

    private fun setLane(lane: Int, down: Boolean) {
        main.post { desired[lane] = down; pump() }
    }

    private fun pump() {
        if (inFlight) return
        val b = GestureDescription.Builder()
        val ending = BooleanArray(2)
        var any = false
        for (i in 0..1) {
            val p = Path().apply { moveTo(Cfg.laneX[i] * sx, Cfg.TARGET_Y * sy) }
            val cur = strokes[i]
            if (desired[i]) {
                val s = if (cur == null) StrokeDescription(p, 0, SEG, true)
                        else cur.continueStroke(p, 0, SEG, true)
                strokes[i] = s
                b.addStroke(s)
                any = true
            } else if (cur != null) {
                b.addStroke(cur.continueStroke(p, 0, 10, false))
                ending[i] = true
                any = true
            }
        }
        if (!any) return
        inFlight = true
        val ok = dispatchGesture(b.build(), object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) {
                for (i in 0..1) if (ending[i]) strokes[i] = null
                inFlight = false
                pump()
            }
            override fun onCancelled(g: GestureDescription?) {
                strokes[0] = null; strokes[1] = null
                inFlight = false
                pump()
            }
        }, null)
        if (!ok) { strokes[0] = null; strokes[1] = null; inFlight = false }
    }

    /** Маленькая кнопка ON/OFF поверх игры (не требует отдельного разрешения). */
    fun showOverlay() {
        main.post {
            if (overlay != null) return@post
            val tv = TextView(this).apply {
                text = "OFF"
                setTextColor(Color.WHITE)
                textSize = 15f
                gravity = Gravity.CENTER
                setBackgroundColor(0xCC444444.toInt())
                setPadding(40, 22, 40, 22)
                setOnClickListener {
                    Cfg.armed = !Cfg.armed
                    text = if (Cfg.armed) "ON" else "OFF"
                    setBackgroundColor(if (Cfg.armed) 0xCCC62828.toInt() else 0xCC444444.toInt())
                    if (!Cfg.armed) releaseAll()
                }
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.START
            lp.x = (1000 * sx).toInt()
            lp.y = 24
            getSystemService(WindowManager::class.java).addView(tv, lp)
            overlay = tv
        }
    }

    fun hideOverlay() {
        main.post {
            overlay?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
            overlay = null
        }
    }
}
