package dev.hellpick

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.view.WindowManager

/**
 * Смотрит на экран в уменьшенном в 4 раза виде и проверяет всего по 3 пикселя на дорожку.
 * Белая нота появилась -> через delayMs зажать, пропала -> через delayMs отпустить.
 */
class ProjectionService : Service() {

    companion object {
        const val ACT_STOP = "dev.hellpick.STOP"
        private const val DIV = 4
        private const val MIN_DOWN = 45L   // минимум держим нажатым (мс)
        private const val MIN_UP = 25L     // минимум держим отпущенным (мс)
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var running = false

    private val prev = BooleanArray(2)
    private val lastAt = LongArray(2)
    private var fx = 1f
    private var fy = 1f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACT_STOP) { stopSelf(); return START_NOT_STICKY }
        if (running) return START_NOT_STICKY

        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        startForegroundNote()
        startCapture(code, data)
        return START_NOT_STICKY
    }

    private fun startForegroundNote() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("hp", "Hellpick", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ProjectionService::class.java).setAction(ACT_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        @Suppress("DEPRECATION")
        val n = Notification.Builder(this, "hp")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Hellpick")
            .setContentText("Кнопка ON/OFF сверху экрана включает игру")
            .addAction(android.R.drawable.ic_delete, "Стоп", stop)
            .build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
    }

    private fun startCapture(code: Int, data: Intent) {
        running = true
        val t = HandlerThread("hellpick").also { it.start() }
        thread = t
        val h = Handler(t.looper)
        handler = h

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(code, data)
        projection = proj
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, h)

        val b = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val w = maxOf(b.width(), b.height())
        val hh = minOf(b.width(), b.height())
        val cw = w / DIV
        val ch = hh / DIV
        fx = cw.toFloat() / Cfg.REF_W
        fy = ch.toFloat() / Cfg.REF_H

        val r = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
        reader = r
        r.setOnImageAvailableListener({ onFrame(it) }, h)
        display = proj.createVirtualDisplay(
            "hellpick", cw, ch, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, h
        )
    }

    private fun onFrame(r: ImageReader) {
        val img = r.acquireLatestImage() ?: return
        try {
            val now = SystemClock.uptimeMillis()
            if (!Cfg.armed) {
                for (i in 0..1) if (prev[i]) { prev[i] = false; TapService.set(i, false) }
                return
            }
            val plane = img.planes[0]
            val buf = plane.buffer
            val rs = plane.rowStride
            val ps = plane.pixelStride
            val y = (Cfg.sampleY * fy).toInt()
            val th = Cfg.threshold
            for (i in 0..1) {
                val cx = (Cfg.laneX[i] * fx).toInt()
                var hits = 0
                for (dx in -4..4 step 4) {
                    val off = y * rs + (cx + dx) * ps
                    val rr = buf.get(off).toInt() and 255
                    val gg = buf.get(off + 1).toInt() and 255
                    val bb = buf.get(off + 2).toInt() and 255
                    val mx = maxOf(rr, gg, bb)
                    val mn = minOf(rr, gg, bb)
                    if (mn >= th && mx - mn < 45) hits++
                }
                val bright = hits >= 2
                if (bright != prev[i]) {
                    prev[i] = bright
                    schedule(i, bright, now)
                }
            }
        } finally {
            img.close()
        }
    }

    private fun schedule(lane: Int, down: Boolean, t: Long) {
        val gap = if (down) MIN_UP else MIN_DOWN
        val at = maxOf(t + Cfg.delayMs, lastAt[lane] + gap)
        lastAt[lane] = at
        handler?.postAtTime({ if (Cfg.armed || !down) TapService.set(lane, down) }, at)
    }

    override fun onDestroy() {
        running = false
        Cfg.armed = false
        TapService.releaseAll()
        TapService.inst?.hideOverlay()
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        thread?.quitSafely()
        super.onDestroy()
    }
}
