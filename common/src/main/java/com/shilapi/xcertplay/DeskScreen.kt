package com.shilapi.xcertplay

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.shilapi.xcertplay.airplay.AirPlayContact

/**
 * 小零桌面的地图位：把 CarPlay 主画面（110）直接画进小零给的 Surface，能触摸。
 * 桌面先报地图位有多大（平时和放大两档），下次连接时按这些比例多声明几块显示区域，
 * 桌面在前时让 iPhone 换到那块区域排版，回到 DiPlay 再换回整屏，都不用重连。只在主线程用。
 */
internal object DeskScreen {
    /** 这类镜像固定看 110，不跟仪表的内容来源走。 */
    const val PREFIX = "xiaoling-desk:"
    private const val PREFS = "diplay_desk"
    private const val KEY_SLOTS = "slots"

    /** 画布多大、现在画在画布的哪一块（像素）；[fitted] 表示 iPhone 是按地图位排的版。 */
    data class Picture(
        val canvasWidth: Int, val canvasHeight: Int,
        val x: Int, val y: Int, val width: Int, val height: Int,
        val fitted: Boolean,
    )

    /** 由 CarPlay 页面实现；页面没了就是 null，桌面显示「没连上」。 */
    interface Host {
        val streaming: Boolean
        fun picture(): Picture?
        fun touch(contacts: List<AirPlayContact>): Boolean
        fun place()
    }

    var host: Host? = null
    /** 桌面现在的地图位；没有桌面在看时是 null。 */
    var slot: Pair<Int, Int>? = null
    /** 画面或区域变了，立刻告诉桌面，不等每秒一次的心跳。 */
    var changed: (() -> Unit)? = null

    fun isDesk(key: String) = key.startsWith(PREFIX)

    fun parse(text: String?): List<Pair<Int, Int>> = text.orEmpty().split(',').mapNotNull { one ->
        val parts = one.split('x').mapNotNull { it.trim().toIntOrNull() }
        if (parts.size == 2 && parts.all { it in 100..8000 }) parts[0] to parts[1] else null
    }.distinct().take(2)

    /** 桌面还没报过大小时先用这两档（1024×600 屏），第一次连接就能按地图位排版；只在主页是小零桌面的车上用。 */
    private val USUAL = listOf(700 to 526, 924 to 526)
    private const val DESK_ACTIVITY = "local.t03.xiaoling.DeskActivity"

    fun slots(context: Context): List<Pair<Int, Int>> =
        parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SLOTS, null))
            .ifEmpty { if (deskIsHome(context)) USUAL else emptyList() }

    private fun deskIsHome(context: Context): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.name == DESK_ACTIVITY
    }

    fun saveSlots(context: Context, text: String?) {
        val slots = parse(text)
        if (slots.isEmpty() || slots == slots(context)) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SLOTS, slots.joinToString(",") { "${it.first}x${it.second}" }).apply()
    }
}
