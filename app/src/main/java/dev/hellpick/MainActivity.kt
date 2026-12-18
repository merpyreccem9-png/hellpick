package dev.hellpick

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val reqCapture = 7
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Cfg.load(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0B0B12.toInt())
            setPadding(48, 80, 48, 48)
        }
        root.addView(text("HELLPICK", 30f, Color.WHITE))
        root.addView(text("автоигра для гитары в Gakuran", 14f, 0xFF9E9EB0.toInt()))
        status = text("", 15f, 0xFFFFB74D.toInt()).apply { setPadding(0, 32, 0, 16) }
        root.addView(status)

        root.addView(button("1. Включить доступ (Специальные возможности)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("2. СТАРТ") { askCapture() })
        root.addView(button("СТОП") {
            startService(Intent(this, ProjectionService::class.java).setAction(ProjectionService.ACT_STOP))
        })

        root.addView(text("Настройка", 18f, Color.WHITE).apply { setPadding(0, 40, 0, 8) })
        root.addView(stepper("Задержка нажатия, мс", 0, 400, 10, { Cfg.delayMs }) { Cfg.delayMs = it })
        root.addView(stepper("Порог яркости", 120, 240, 5, { Cfg.threshold }) { Cfg.threshold = it })
        root.addView(stepper("Высота пробы", 500, 820, 20, { Cfg.sampleY }) { Cfg.sampleY = it })
        root.addView(text(
            "В игре: открой песню и жми ON сверху экрана. Нажимает рано — увеличь задержку, поздно — уменьши.",
            13f, 0xFF9E9EB0.toInt()
        ).apply { setPadding(0, 24, 0, 0) })

        setContentView(android.widget.ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        val on = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains(packageName) == true
        status.text = if (on) "Доступ: включён" else "Доступ: выключен (шаг 1)"
    }

    private fun askCapture() {
        if (TapService.inst == null) {
            Toast.makeText(this, "Сначала включи доступ (шаг 1)", Toast.LENGTH_LONG).show()
            return
        }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(mpm.createScreenCaptureIntent(), reqCapture)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqCapture && resultCode == RESULT_OK && data != null) {
            startForegroundService(
                Intent(this, ProjectionService::class.java).putExtra("code", resultCode).putExtra("data", data)
            )
            TapService.inst?.showOverlay()
            Toast.makeText(this, "Готово. Открой Roblox, кнопка ON сверху", Toast.LENGTH_LONG).show()
        }
    }

    private fun text(s: String, size: Float, color: Int) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun stepper(label: String, min: Int, max: Int, step: Int, get: () -> Int, set: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 8, 0, 8) }
        val name = text(label, 14f, Color.WHITE).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val value = text(get().toString(), 16f, 0xFFFFB74D.toInt()).apply {
            gravity = Gravity.CENTER; minWidth = 120
        }
        fun change(d: Int) {
            set((get() + d).coerceIn(min, max)); Cfg.save(this); value.text = get().toString()
        }
        row.addView(name)
        row.addView(Button(this).apply { text = "−"; setOnClickListener { change(-step) } })
        row.addView(value)
        row.addView(Button(this).apply { text = "+"; setOnClickListener { change(step) } })
        return row
    }
}
