package com.diary.lite

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 日期工具与列表分组。
 *
 * 旧版在 MainActivity 里散着好几个 SimpleDateFormat，每个 Composable 现 new 一个。
 * 这里统一收口，顺便把「按天 / 按月」这些列表和日历都要用的键也放在一起。
 */
object Dates {

    private fun fmt(pattern: String) = SimpleDateFormat(pattern, Locale.CHINA)

    fun full(ms: Long): String = fmt("yyyy年M月d日 HH:mm").format(Date(ms))
    fun date(ms: Long): String = fmt("yyyy年M月d日").format(Date(ms))
    fun monthDay(ms: Long): String = fmt("M月d日").format(Date(ms))
    fun day(ms: Long): String = fmt("dd").format(Date(ms))
    fun month(ms: Long): String = fmt("M月").format(Date(ms))
    fun time(ms: Long): String = fmt("HH:mm").format(Date(ms))
    fun week(ms: Long): String = weekName(cal(ms).get(Calendar.DAY_OF_WEEK))
    fun monthLabel(ms: Long): String = fmt("yyyy 年 M 月").format(Date(ms))
    fun iso(ms: Long): String = fmt("yyyy-MM-dd").format(Date(ms))
    fun isoMinute(ms: Long): String = fmt("yyyy-MM-dd HH:mm").format(Date(ms))

    fun cal(ms: Long): Calendar = Calendar.getInstance().apply { timeInMillis = ms }

    fun weekName(dow: Int): String = when (dow) {
        Calendar.MONDAY -> "周一"; Calendar.TUESDAY -> "周二"; Calendar.WEDNESDAY -> "周三"
        Calendar.THURSDAY -> "周四"; Calendar.FRIDAY -> "周五"; Calendar.SATURDAY -> "周六"
        else -> "周日"
    }

    /** 相对今天的说法：今天 / 昨天 / 前天 / M月d日 */
    fun relative(ms: Long): String {
        val now = Calendar.getInstance()
        val then = cal(ms)
        fun dayOf(c: Calendar) = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
        val diff = dayOf(now) - dayOf(then)
        return when {
            diff == 0 -> "今天"
            diff == 1 -> "昨天"
            diff == 2 -> "前天"
            now.get(Calendar.YEAR) == then.get(Calendar.YEAR) -> monthDay(ms)
            else -> date(ms)
        }
    }

    fun dayStart(ms: Long): Long = cal(ms).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun dayStart(y: Int, m: Int, d: Int): Long = Calendar.getInstance().apply {
        clear(); set(y, m, d)
    }.timeInMillis

    /** 本地时区的日期键 yyyy-M-d */
    fun dayKey(ms: Long): String {
        val c = cal(ms)
        return "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"
    }

    fun sameDay(a: Long, b: Long): Boolean = dayKey(a) == dayKey(b)

    fun parseIso(text: String): Long? =
        runCatching { fmt("yyyy-MM-dd").parse(text.trim())?.time }.getOrNull()
}

// 旧版散在 MainActivity 里的顶层函数，留同名转发，Java 侧与旧引用不受影响
fun monthLabel(time: Long): String = Dates.monthLabel(time)
fun dayKey(time: Long): String = Dates.dayKey(time)
fun dayStartMs(y: Int, m: Int, d: Int): Long = Dates.dayStart(y, m, d)
fun weekName(dow: Int): String = Dates.weekName(dow)

/** 列表分组：置顶单独一组，其余按月倒序 */
data class DiaryGroup(val label: String, val items: List<Diary>, val pinned: Boolean = false)

fun List<Diary>.groupForTimeline(): List<DiaryGroup> =
    sortedWith(compareByDescending<Diary> { it.isPinned }.thenByDescending { it.createTime })
        .groupBy { if (it.isPinned) "置顶" else Dates.monthLabel(it.createTime) }
        .map { (label, list) -> DiaryGroup(label, list, pinned = label == "置顶") }

/** 一句话摘要：正文去掉换行和多余空白 */
fun Diary.excerpt(max: Int = 140): String {
    val flat = content.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
    return if (flat.length <= max) flat else flat.take(max) + "…"
}

/** 搜索命中位置（用于高亮），空表示不匹配 */
fun Diary.matchRange(query: String): IntRange? {
    if (query.isBlank()) return null
    val i = content.indexOf(query, ignoreCase = true)
    return if (i >= 0) i until (i + query.length) else null
}

fun Diary.matches(query: String): Boolean {
    if (query.isBlank()) return true
    return content.contains(query, true) || address.contains(query, true) ||
        tag.contains(query, true) || city.contains(query, true)
}

/** 标签显示值：置顶用的内部 tag 不外露 */
val Diary.displayTag: String get() = tag.takeIf { it.isNotBlank() && it != Diary.PIN_TAG } ?: ""

fun fmtNum(n: Int): String = when {
    n >= 10000 -> String.format("%.1f万", n / 10000f)
    n >= 1000 -> String.format("%,d", n)
    else -> "$n"
}
