package com.diary.lite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

// ═══════════════════════════════════════════════════════════
// 日历
// ═══════════════════════════════════════════════════════════

/**
 * 日历页：左侧月历，右侧当天的日记。
 *
 * 旧版点某一天会跳回列表并挂一条「只看 x 月 x 日」的横幅，
 * 想看别的日子得再点一次顶栏图标重进日历。
 * 现在选中的日子直接在本页右侧出列表，月份切换和选天互不打断。
 */
@Composable
fun CalendarPane(
    diaries: List<Diary>,
    modifier: Modifier = Modifier,
    onOpen: (Diary) -> Unit,
) {
    val p = palette()
    var month by remember { mutableStateOf(Calendar.getInstance()) }
    var selected by remember { mutableStateOf(Dates.dayStart(System.currentTimeMillis())) }

    val marked = remember(diaries) {
        val m = HashMap<String, Int>()
        diaries.forEach { m[Dates.dayKey(it.createTime)] = (m[Dates.dayKey(it.createTime)] ?: 0) + 1 }
        m
    }
    val y = month.get(Calendar.YEAR)
    val mo = month.get(Calendar.MONTH)
    val first = remember(y, mo) { Calendar.getInstance().apply { set(y, mo, 1) } }
    val maxDay = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    val startDow = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val today = Calendar.getInstance()
    val isThisMonth = today.get(Calendar.YEAR) == y && today.get(Calendar.MONTH) == mo
    val monthCount = remember(marked, y, mo) {
        (1..maxDay).sumOf { marked["$y-$mo-$it"] ?: 0 }
    }
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    if (wide) {
        Row(modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(horizontal = Dim.page, vertical = 12.dp),
            ) {
                MonthGridCard(
                    y = y, mo = mo, maxDay = maxDay, startDow = startDow,
                    marked = marked, isThisMonth = isThisMonth,
                    todayDay = today.get(Calendar.DAY_OF_MONTH),
                    selected = selected,
                    onSelect = { selected = it },
                    onPrev = { month = (month.clone() as Calendar).apply { add(Calendar.MONTH, -1) } },
                    onNext = { month = (month.clone() as Calendar).apply { add(Calendar.MONTH, 1) } },
                    monthCount = monthCount,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "圆点是有记录的日子，点任意一天看当天日记",
                    fontSize = 11.sp,
                    fontFamily = Fonts.cn,
                    color = p.sub,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(p.card)
                    .padding(horizontal = Dim.page),
            ) {
                DayList(diaries = diaries, selected = selected, onOpen = onOpen, hint = "左边挑个有圆点的日子看看")
            }
        }
    } else {
        // 手机竖屏：不滚动。月历按完整高度先占位，下面的当天记录区
        // 只拿剩下的空间（weight），并缩小空状态，绝不盖住日历最后一行。
        Column(modifier.fillMaxSize()) {
            Column(
                Modifier.padding(horizontal = Dim.page, vertical = 8.dp),
            ) {
                MonthGridCard(
                    y = y, mo = mo, maxDay = maxDay, startDow = startDow,
                    marked = marked, isThisMonth = isThisMonth,
                    todayDay = today.get(Calendar.DAY_OF_MONTH),
                    selected = selected,
                    onSelect = { selected = it },
                    onPrev = { month = (month.clone() as Calendar).apply { add(Calendar.MONTH, -1) } },
                    onNext = { month = (month.clone() as Calendar).apply { add(Calendar.MONTH, 1) } },
                    monthCount = monthCount,
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(p.card)
                    .padding(horizontal = Dim.page),
            ) {
                DayList(
                    diaries = diaries, selected = selected, onOpen = onOpen,
                    hint = "上面挑个有圆点的日子看看", compact = true,
                )
            }
        }
    }
}

@Composable
private fun DayList(
    diaries: List<Diary>, selected: Long, onOpen: (Diary) -> Unit, hint: String,
    compact: Boolean = false,
) {
    val p = palette()
    val dayDiaries = remember(diaries, selected) {
        diaries.filter { Dates.sameDay(it.createTime, selected) }.sortedByDescending { it.createTime }
    }
    Column(Modifier.fillMaxSize()) {
    Text(
        Dates.date(selected),
        fontSize = 17.sp,
        fontFamily = Fonts.cn,
        fontWeight = FontWeight.Bold,
        color = p.textDark,
        modifier = Modifier.padding(top = if (compact) 10.dp else 16.dp),
    )
    Text(
        if (dayDiaries.isEmpty()) "这一天没有记录" else "这一天写了 ${dayDiaries.size} 篇",
        fontSize = 12.sp,
        fontFamily = Fonts.cn,
        color = p.sub,
        modifier = Modifier.padding(top = 2.dp, bottom = if (compact) 4.dp else 10.dp),
    )
    if (dayDiaries.isEmpty()) {
        // 只占日历下面剩下的高度，空状态在 compact 时同步缩小
        Box(
            Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            EmptyState(
                icon = Icons.Default.CalendarMonth,
                title = "奶龙这一天没记",
                subtitle = hint,
                compact = compact,
            )
        }
    } else {
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = Dim.listBottom),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(dayDiaries, key = { it.uuid }) { d ->
                AppCard(onClick = { onOpen(d) }, padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                    if (d.displayTag.isNotBlank()) {
                        Text(d.displayTag, fontSize = 12.sp, fontFamily = Fonts.cn,
                            fontWeight = FontWeight.SemiBold, color = p.primaryDark)
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(
                        d.content.ifBlank { "（无内容）" },
                        fontSize = 14.sp,
                        fontFamily = Fonts.cn,
                        color = p.text,
                        lineHeight = 22.sp,
                        maxLines = 5,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(Dates.time(d.createTime), fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
                }
            }
        }
    }
    }
}

@Composable
private fun MonthGridCard(
    y: Int, mo: Int, maxDay: Int, startDow: Int,
    marked: Map<String, Int>, isThisMonth: Boolean, todayDay: Int,
    selected: Long, onSelect: (Long) -> Unit,
    onPrev: () -> Unit, onNext: () -> Unit, monthCount: Int,
) {
    val p = palette()
    AppCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrev) { Icon(Icons.Default.ChevronLeft, "上月", tint = p.textDark) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$y 年 ${mo + 1} 月", fontSize = 17.sp, fontFamily = Fonts.cn,
                    fontWeight = FontWeight.Bold, color = p.textDark)
                Text("本月 $monthCount 篇", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
            }
            IconButton(onClick = onNext) { Icon(Icons.Default.ChevronRight, "下月", tint = p.textDark) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { i, label ->
                Text(
                    label, Modifier.weight(1f), fontSize = 11.sp, fontFamily = Fonts.cn,
                    color = if (i >= 5) p.primary else p.sub,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        var day = 1
        var dow = 0
        while (day <= maxDay) {
            Row(Modifier.fillMaxWidth().height(42.dp)) {
                for (i in 0..6) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        if (dow >= startDow && day <= maxDay) {
                            val cur = day
                            val cnt = marked["$y-$mo-$cur"] ?: 0
                            val ms = Dates.dayStart(y, mo, cur)
                            val isToday = isThisMonth && cur == todayDay
                            val isSel = Dates.sameDay(ms, selected)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isSel -> p.primary
                                            isToday -> p.primarySoft
                                            else -> Color.Transparent
                                        }
                                    )
                                    .then(
                                        if (isToday && !isSel) Modifier.border(1.dp, p.primary, CircleShape)
                                        else Modifier
                                    )
                                    .clickable { onSelect(ms) },
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    "$cur", fontSize = 13.sp, fontFamily = Fonts.num,
                                    color = when {
                                        isSel -> p.onPrimary
                                        isToday -> p.primaryDark
                                        else -> p.text
                                    },
                                )
                                if (cnt > 0) {
                                    Spacer(Modifier.height(2.dp))
                                    Box(
                                        Modifier.size(4.dp).clip(CircleShape)
                                            .background(if (isSel) p.onPrimary else p.primary)
                                    )
                                }
                            }
                            day++
                        }
                        dow++
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════
// 统计
// ═══════════════════════════════════════════════════════════

enum class StatRange(val label: String) { ALL("全部"), YEAR("近一年"), HALF("近半年"), QUARTER("近三月") }

/**
 * 统计页。
 *
 * 旧版字号 10–11sp，数字 22sp，图表标签 9sp，凑在一屏里很挤。
 * 这里放大数字、拉开间距，柱状图改成可横向滑动的整块。
 */
@Composable
fun StatsPane(diaries: List<Diary>, modifier: Modifier = Modifier) {
    val p = palette()
    var range by remember { mutableStateOf(StatRange.ALL) }

    val filtered = remember(diaries, range) {
        if (range == StatRange.ALL) diaries else {
            val now = Calendar.getInstance()
            val from = (now.clone() as Calendar).apply {
                add(Calendar.MONTH, when (range) {
                    StatRange.YEAR -> -11
                    StatRange.HALF -> -5
                    else -> -2
                })
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            diaries.filter { it.createTime >= from }
        }
    }

    if (diaries.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(Icons.Default.Insights, "奶龙的足迹还没开始", "写几篇日记之后，这里会留下奶龙的记录足迹")
        }
        return
    }

    val total = filtered.size
    val totalChars = filtered.sumOf { it.content.length }
    val totalImgs = filtered.sumOf { it.allImageNames.size }
    val daySet = remember(filtered) { filtered.map { Dates.dayStart(it.createTime) }.toSet() }
    val days = daySet.size
    val streak = remember(daySet) {
        var n = 0
        val cur = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (!daySet.contains(cur.timeInMillis)) cur.add(Calendar.DAY_OF_MONTH, -1)
        while (daySet.contains(cur.timeInMillis)) { n++; cur.add(Calendar.DAY_OF_MONTH, -1) }
        n
    }

    val months = remember(filtered, range) {
        val now = Calendar.getInstance()
        when (range) {
            StatRange.ALL -> {
                val earliest = filtered.minOfOrNull { it.createTime } ?: now.timeInMillis
                val e = Calendar.getInstance().apply { timeInMillis = earliest }
                val c = Calendar.getInstance().apply { clear(); set(e.get(Calendar.YEAR), e.get(Calendar.MONTH), 1) }
                val list = mutableListOf<Calendar>()
                while (c.timeInMillis <= now.timeInMillis && list.size < 36) {
                    list.add(c.clone() as Calendar); c.add(Calendar.MONTH, 1)
                }
                if (list.isEmpty()) list.add(now.clone() as Calendar)
                list
            }
            StatRange.YEAR -> (0 until 12).map { (now.clone() as Calendar).apply { add(Calendar.MONTH, -it) } }.reversed()
            StatRange.HALF -> (0 until 6).map { (now.clone() as Calendar).apply { add(Calendar.MONTH, -it) } }.reversed()
            StatRange.QUARTER -> (0 until 3).map { (now.clone() as Calendar).apply { add(Calendar.MONTH, -it) } }.reversed()
        }
    }
    val counts = remember(filtered, months) {
        months.map { m ->
            val y = m.get(Calendar.YEAR); val mo = m.get(Calendar.MONTH)
            filtered.count {
                val c = Dates.cal(it.createTime)
                c.get(Calendar.YEAR) == y && c.get(Calendar.MONTH) == mo
            }
        }
    }
    val maxCount = (counts.maxOrNull() ?: 1).coerceAtLeast(1)
    val bestIdx = counts.indices.maxByOrNull { counts[it] }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = Dim.page, vertical = 12.dp),
    ) {
        Segmented(
            options = StatRange.entries.map { it to it.label },
            selected = range,
            onSelect = { range = it },
        )
        Spacer(Modifier.height(14.dp))

        // 奶龙档案：身份 + 现成统计拼的足迹文案
        NailongProfileCard(footprint = "已记 $total 篇 · 陪伴 $days 天")
        Spacer(Modifier.height(12.dp))

        // 主数字：连续天数最显眼
        Surface(
            shape = RoundedCornerShape(Dim.radius),
            color = p.primarySoft,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocalFireDepartment, null, tint = p.primaryDark, modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("连续记录", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
                    Text("$streak 天", fontSize = 26.sp, fontFamily = Fonts.num, fontWeight = FontWeight.Bold, color = p.primaryDark)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("记录天数", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
                    Text("$days 天", fontSize = 20.sp, fontFamily = Fonts.num, fontWeight = FontWeight.Bold, color = p.textDark)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        AppCard(padding = androidx.compose.foundation.layout.PaddingValues(vertical = 18.dp, horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                BigNumber("$total", "篇日记", Modifier.weight(1f))
                BigNumber(fmtNum(totalChars), "总字数", Modifier.weight(1f))
                BigNumber(fmtNum(if (total > 0) totalChars / total else 0), "篇均字数", Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            Hairline(Modifier.padding(horizontal = 8.dp))
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                BigNumber("$totalImgs", "张图片", Modifier.weight(1f))
                BigNumber("${days}", "有记录的天", Modifier.weight(1f))
                BigNumber(if (days > 0) String.format("%.1f", total.toFloat() / days) else "0", "日均篇数", Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))

        // 每月柱状
        AppCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("每月篇数", fontSize = 14.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.textDark)
                Spacer(Modifier.weight(1f))
                Text("共 ${months.size} 个月", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
            }
            Spacer(Modifier.height(16.dp))
            if (filtered.isEmpty()) {
                Text("这个时间范围内没有日记", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
            } else {
                val barWidth = if (months.size > 12) 22.dp else 34.dp
                Row(
                    Modifier.fillMaxWidth().horizontalScrollCompat(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(if (months.size > 12) 6.dp else 10.dp),
                ) {
                    months.forEachIndexed { i, m ->
                        val h = counts[i].toFloat() / maxCount
                        Column(
                            Modifier.width(barWidth),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Text(
                                if (counts[i] > 0) "${counts[i]}" else "",
                                fontSize = 11.sp,
                                fontFamily = Fonts.num,
                                color = p.primaryDark,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                            Box(
                                Modifier
                                    .width(barWidth)
                                    .height((120 * h.coerceAtLeast(0.03f)).dp)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                    .background(
                                        if (counts[i] > 0) Brush.verticalGradient(listOf(p.primary, p.primaryDark))
                                        else SolidColor(p.divider)
                                    )
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "${m.get(Calendar.MONTH) + 1}月",
                                fontSize = 11.sp,
                                fontFamily = Fonts.cn,
                                color = p.sub,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (bestIdx != null && counts[bestIdx] > 0) {
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(Dim.radius),
                color = p.card,
                border = androidx.compose.foundation.BorderStroke(1.dp, p.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.EmojiEvents, null, tint = p.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            "最勤的是 ${months[bestIdx].get(Calendar.YEAR)} 年 ${months[bestIdx].get(Calendar.MONTH) + 1} 月",
                            fontSize = 14.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.textDark,
                        )
                        Text("写了 ${counts[bestIdx]} 篇", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Modifier.horizontalScrollCompat(): Modifier =
    this.horizontalScroll(rememberScrollState())
