package dev.hellpick

import android.content.Context

/** Все настройки в одном месте. Координаты заданы для экрана 2340x1080 (Galaxy A34), дальше масштабируются. */
object Cfg {
    const val REF_W = 2340
    const val REF_H = 1080

    /** X центров двух дорожек гитары и Y центра нижних кружков-целей. */
    val laneX = intArrayOf(890, 1450)
    const val TARGET_Y = 920

    @Volatile var delayMs = 100     // через сколько мс после появления ноты жать
    @Volatile var threshold = 185   // с какой яркости пиксель считается "белой нотой"
    @Volatile var sampleY = 700     // на какой высоте экрана смотрим на ноты
    @Volatile var armed = false     // включено ли автонажатие

    fun load(c: Context) {
        val p = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)
        delayMs = p.getInt("d", 100)
        threshold = p.getInt("t", 185)
        sampleY = p.getInt("y", 700)
    }

    fun save(c: Context) {
        c.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit()
            .putInt("d", delayMs).putInt("t", threshold).putInt("y", sampleY).apply()
    }
}
