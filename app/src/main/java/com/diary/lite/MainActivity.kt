package com.diary.lite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

// ── 原版取色 ──────────────────────────────────────────
val C_PRIMARY = Color(0xFF3BB4C1)      // color30 主色
val C_PRIMARY_DARK = Color(0xFF069EAF) // color31 深色
val C_PRIMARY_SOFT = Color(0xFFE4F5F7) // 主色淡化
val C_BG = Color(0xFFF8F8F8)           // colorBg
val C_TEXT = Color(0xFF363847)         // colorText
val C_TEXT_DARK = Color(0xFF2B2D38)    // colorTextDark
val C_SUB = Color(0xFFB2B2B2)          // colorSubTitle
val C_DIVIDER = Color(0xFFEEEEEE)      // colorDivider
val C_CARD = Color(0xFFFFFFFF)         // contentBg

// 统一圆角 / 间距
val CARD_RADIUS = 14.dp
val GUTTER = 14.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = DiaryStore(this)
        val dav = WebDavSync(this)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = C_PRIMARY, background = C_BG, surface = C_CARD
                ),
                typography = Typography(
                    bodyLarge = TextStyle(fontFamily = Fonts.cn, fontSize = 15.sp, color = C_TEXT),
                    bodyMedium = TextStyle(fontFamily = Fonts.cn, fontSize = 14.sp, color = C_TEXT),
                    titleLarge = TextStyle(fontFamily = Fonts.cn, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C_TEXT),
                )
            ) { DiaryApp(store, dav) }
        }
    }
}

enum class Screen { LIST, CALENDAR }

fun monthLabel(time: Long): String =
    SimpleDateFormat("yyyy 年 M 月", Locale.CHINA).format(Date(time))

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DiaryApp(store: DiaryStore, dav: WebDavSync) {
    var diaries by remember { mutableStateOf(store.load().sortedByDescending { it.createTime }) }
    var screen by remember { mutableStateOf(Screen.LIST) }
    var showEditor by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Diary?>(null) }
    var detail by remember { mutableStateOf<Diary?>(null) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var calMonth by remember { mutableStateOf(Calendar.getInstance()) }
    val scope = rememberCoroutineScope()

    fun refresh() { diaries = store.load().sortedByDescending { it.createTime } }

    val shown = remember(diaries, query) {
        val base = if (query.isBlank()) diaries
        else diaries.filter { it.content.contains(query, true) || it.address.contains(query, true) }
        base.groupBy { monthLabel(it.createTime) }.toList()
    }
    val months = remember(diaries) { diaries.map { monthLabel(it.createTime) }.distinct().size }

    Scaffold(
        containerColor = C_BG,
        topBar = {
            Column {
                Box(Modifier.background(Brush.horizontalGradient(listOf(C_PRIMARY, C_PRIMARY_DARK)))) {
                    TopAppBar(
                        title = {
                            if (searching) {
                                BasicTextField(
                                    value = query, onValueChange = { query = it }, singleLine = true,
                                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontFamily = Fonts.cn),
                                    cursorBrush = SolidColor(Color.White),
                                    modifier = Modifier.fillMaxWidth(),
                                    decorationBox = { inner ->
                                        if (query.isEmpty()) Text("搜索日记内容、地点…", color = Color.White.copy(0.65f), fontSize = 14.sp, fontFamily = Fonts.cn)
                                        inner()
                                    }
                                )
                            } else {
                                Column {
                                    Text(
                                        if (screen == Screen.LIST) "日记" else "日历",
                                        fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Fonts.cn,
                                        letterSpacing = 1.sp
                                    )
                                    Text("共 ${diaries.size} 篇 · $months 个月", fontSize = 10.sp, fontFamily = Fonts.cn,
                                        color = Color.White.copy(0.72f), modifier = Modifier.padding(top = 2.dp))
                                }
                            }
                        },
                        navigationIcon = {
                            if (searching) IconButton(onClick = { searching = false; query = "" }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                            }
                        },
                        actions = {
                            if (searching) {
                                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Close, "清除")
                                }
                            } else {
                                IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, "搜索") }
                                IconButton(onClick = {
                                    screen = if (screen == Screen.LIST) Screen.CALENDAR else Screen.LIST
                                }) {
                                    Icon(
                                        if (screen == Screen.LIST) Icons.Default.CalendarMonth else Icons.AutoMirrored.Filled.List,
                                        "切换视图"
                                    )
                                }
                                IconButton(onClick = {
                                    if (dav.account.isEmpty()) { msg = "请先配置坚果云"; showSettings = true; return@IconButton }
                                    scope.launch {
                                        syncing = true
                                        msg = withContext(Dispatchers.IO) {
                                            runCatching {
                                                val remote = dav.pull()
                                                if (remote == null) {
                                                    dav.push(diaries); "已上传 ${diaries.size} 篇"
                                                } else {
                                                    val merged = (remote + diaries).groupBy { it.uuid }
                                                        .map { it.value.maxByOrNull { d -> d.updateTime }!! }
                                                    store.save(merged); dav.push(merged)
                                                    "同步完成，共 ${merged.size} 篇"
                                                }
                                            }.getOrElse { "同步失败：${it.message}" }
                                        }
                                        refresh(); syncing = false
                                    }
                                }) {
                                    if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                    else Icon(Icons.Default.Sync, "同步")
                                }
                                Box {
                                    IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.MoreVert, "更多") }
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        DropdownMenuItem(
                                            text = { Text("坚果云设置", fontFamily = Fonts.cn, fontSize = 14.sp) },
                                            leadingIcon = { Icon(Icons.Default.Settings, null, tint = C_PRIMARY) },
                                            onClick = { menuExpanded = false; showSettings = true }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("写新日记", fontFamily = Fonts.cn, fontSize = 14.sp) },
                                            leadingIcon = { Icon(Icons.Default.Add, null, tint = C_PRIMARY) },
                                            onClick = { menuExpanded = false; editing = null; showEditor = true }
                                        )
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent,
                            titleContentColor = Color.White,
                            actionIconContentColor = Color.White,
                            navigationIconContentColor = Color.White
                        )
                    )
                }
                msg?.let {
                    Surface(color = C_PRIMARY_SOFT, shadowElevation = 1.dp) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CloudDone, null, tint = C_PRIMARY_DARK, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(it, Modifier.weight(1f), fontSize = 12.sp, fontFamily = Fonts.cn, color = C_TEXT)
                            Icon(Icons.Default.Close, "关闭", tint = C_SUB,
                                modifier = Modifier.size(16.dp).clickable { msg = null })
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = null; showEditor = true },
                containerColor = C_PRIMARY,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp)
            ) { Icon(Icons.Default.Add, "写日记") }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (screen) {
                Screen.LIST ->
                    if (shown.isEmpty()) {
                        EmptyState(query) { editing = null; showEditor = true }
                    } else {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 96.dp)
                        ) {
                            shown.forEach { (label, list) ->
                                stickyHeader(key = "head_$label") { MonthHeader(label, list.size) }
                                items(list, key = { it.uuid }) { d ->
                                    DiaryRow(d) { detail = d }
                                }
                            }
                        }
                    }
                Screen.CALENDAR -> CalendarScreen(diaries, calMonth) { calMonth = it }
            }
        }
    }

    if (showEditor) EditorScreen(editing, onDismiss = { showEditor = false }) { d ->
        val list = store.load().toMutableList()
        val i = list.indexOfFirst { it.uuid == d.uuid }
        if (i >= 0) list[i] = d else list.add(d)
        store.save(list); refresh(); showEditor = false
    }
    detail?.let { d ->
        DetailScreen(d, dav, onDismiss = { detail = null }, onEdit = { editing = it; detail = null; showEditor = true })
    }
    if (showSettings) SettingsDialog(dav, onDismiss = { showSettings = false })
}

/** 月份分组头 */
@Composable
fun MonthHeader(label: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().background(C_BG).padding(start = GUTTER, end = GUTTER, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(C_PRIMARY))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.sp, fontFamily = Fonts.cn, color = C_TEXT_DARK, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(1.dp).background(C_DIVIDER))
        Spacer(Modifier.width(8.dp))
        Text("$count 篇", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB)
    }
}

/** 空状态 */
@Composable
fun EmptyState(query: String, onWrite: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.size(84.dp).clip(RoundedCornerShape(42.dp)).background(C_PRIMARY_SOFT),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Edit, null, tint = C_PRIMARY, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(if (query.isBlank()) "写下第一篇日记吧" else "没有找到相关日记",
            fontSize = 15.sp, fontFamily = Fonts.cn, color = C_TEXT, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(if (query.isBlank()) "记录此刻，之后每一篇都会留在这里" else "换个关键词试试",
            fontSize = 12.sp, fontFamily = Fonts.cn, color = C_SUB)
        if (query.isBlank()) {
            Spacer(Modifier.height(22.dp))
            Button(onClick = onWrite, colors = ButtonDefaults.buttonColors(containerColor = C_PRIMARY),
                shape = RoundedCornerShape(20.dp)) {
                Text("开始写", fontFamily = Fonts.cn, fontSize = 13.sp)
            }
        }
    }
}

/** 原版 vh_diary.xml 复刻：左侧 70dp 日期列 + 右侧圆角卡片，加时间轴细线 */
@Composable
fun DiaryRow(d: Diary, onClick: () -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = d.createTime }
    val day = SimpleDateFormat("dd", Locale.CHINA).format(cal.time)
    val week = weekName(cal.get(Calendar.DAY_OF_WEEK))
    val mon = SimpleDateFormat("M月", Locale.CHINA).format(cal.time)
    val hm = SimpleDateFormat("HH:mm", Locale.CHINA).format(cal.time)
    val imgCount = d.images.split("|").filter { it.isNotBlank() }.size

    Row(
        Modifier.fillMaxWidth()
            .drawBehind {
                val x = 70.dp.toPx() - 10.dp.toPx()
                drawLine(C_DIVIDER, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawCircle(C_PRIMARY, 3.dp.toPx(), Offset(x, 26.dp.toPx()))
            }
            .clickable { onClick() }
            .padding(bottom = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        // 左：日期列
        Column(
            Modifier.width(70.dp).padding(top = 12.dp, end = 20.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(day, fontSize = 24.sp, fontFamily = Fonts.day, color = C_TEXT_DARK, lineHeight = 26.sp)
            Text("$mon/$week", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB,
                modifier = Modifier.padding(top = 2.dp))
        }
        // 右：卡片
        Surface(
            modifier = Modifier.weight(1f).padding(end = GUTTER),
            shape = RoundedCornerShape(CARD_RADIUS),
            color = C_CARD,
            shadowElevation = 2.dp,
            tonalElevation = 0.dp
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .border(1.dp, C_DIVIDER, RoundedCornerShape(CARD_RADIUS))
                    .padding(horizontal = 15.dp, vertical = 14.dp)
            ) {
                if (d.tag.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)) {
                        Box(Modifier.width(3.dp).height(12.dp).clip(RoundedCornerShape(2.dp)).background(C_PRIMARY))
                        Spacer(Modifier.width(6.dp))
                        Text(d.tag, fontSize = 12.sp, fontFamily = Fonts.cn,
                            color = C_PRIMARY_DARK, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    d.content.ifBlank { "（无内容）" },
                    fontSize = 15.sp, fontFamily = Fonts.cn, color = C_TEXT,
                    lineHeight = 24.sp, maxLines = 6, overflow = TextOverflow.Ellipsis
                )
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, null, tint = C_SUB, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(hm, fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB)
                    if (imgCount > 0) {
                        Spacer(Modifier.width(12.dp))
                        Icon(Icons.Default.Image, null, tint = C_SUB, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("$imgCount 张", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB)
                    }
                    Spacer(Modifier.weight(1f))
                    if (d.address.isNotBlank()) {
                        Icon(Icons.Default.LocationOn, null, tint = C_SUB, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(d.address.take(10), fontSize = 10.sp,
                            fontFamily = Fonts.cn, color = C_SUB, maxLines = 1)
                    }
                }
            }
        }
    }
}

fun weekName(dow: Int) = when (dow) {
    Calendar.MONDAY -> "周一"; Calendar.TUESDAY -> "周二"; Calendar.WEDNESDAY -> "周三"
    Calendar.THURSDAY -> "周四"; Calendar.FRIDAY -> "周五"; Calendar.SATURDAY -> "周六"
    else -> "周日"
}

@Composable
fun CalendarScreen(diaries: List<Diary>, month: Calendar, onChange: (Calendar) -> Unit) {
    val marked = remember(diaries) {
        val m = mutableMapOf<String, Int>()
        diaries.forEach {
            val c = Calendar.getInstance().apply { timeInMillis = it.createTime }
            val k = "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"
            m[k] = (m[k] ?: 0) + 1
        }
        m
    }
    val y = month.get(Calendar.YEAR)
    val mo = month.get(Calendar.MONTH)
    val first = Calendar.getInstance().apply { set(y, mo, 1) }
    val maxDay = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    val startDow = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val today = Calendar.getInstance()
    val isThisMonth = today.get(Calendar.YEAR) == y && today.get(Calendar.MONTH) == mo
    var selected by remember(y, mo) { mutableStateOf<Int?>(if (isThisMonth) today.get(Calendar.DAY_OF_MONTH) else null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Surface(shape = RoundedCornerShape(CARD_RADIUS), color = C_CARD, shadowElevation = 2.dp) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onChange((month.clone() as Calendar).apply { add(Calendar.MONTH, -1) }) }) {
                        Icon(Icons.Default.ChevronLeft, "上月", tint = C_PRIMARY)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$y 年 ${mo + 1} 月", fontSize = 17.sp,
                            fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = C_TEXT)
                        val monthCount = (1..maxDay).sumOf { marked["$y-$mo-$it"] ?: 0 }
                        Text("本月 $monthCount 篇", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB)
                    }
                    IconButton(onClick = { onChange((month.clone() as Calendar).apply { add(Calendar.MONTH, 1) }) }) {
                        Icon(Icons.Default.ChevronRight, "下月", tint = C_PRIMARY)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                        Text(it, Modifier.weight(1f), fontSize = 11.sp, fontFamily = Fonts.cn,
                            color = if (it == "六" || it == "日") C_PRIMARY else C_SUB,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
                var day = 1
                var dow = 0
                while (day <= maxDay) {
                    Row(Modifier.fillMaxWidth().height(48.dp)) {
                        for (i in 0..6) {
                            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                if (dow >= startDow && day <= maxDay) {
                                    val cur = day
                                    val cnt = marked["$y-$mo-$cur"] ?: 0
                                    val isToday = isThisMonth && cur == today.get(Calendar.DAY_OF_MONTH)
                                    val isSel = selected == cur
                                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .clickable { selected = cur }
                                            .size(36.dp),
                                        verticalArrangement = Arrangement.Center) {
                                        Box(
                                            Modifier.size(32.dp).clip(RoundedCornerShape(16.dp))
                                                .background(
                                                    when {
                                                        isSel -> C_PRIMARY
                                                        isToday -> C_PRIMARY_SOFT
                                                        else -> Color.Transparent
                                                    }
                                                )
                                                .then(if (isToday && !isSel) Modifier.border(1.dp, C_PRIMARY, RoundedCornerShape(16.dp)) else Modifier),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("$cur", fontSize = 13.sp, fontFamily = Fonts.num,
                                                color = when {
                                                    isSel -> Color.White
                                                    isToday -> C_PRIMARY_DARK
                                                    else -> C_TEXT
                                                })
                                        }
                                        if (cnt > 0 && !isSel) {
                                            Spacer(Modifier.height(2.dp))
                                            Box(Modifier.size(3.dp).clip(RoundedCornerShape(2.dp)).background(C_PRIMARY))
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
        val selCnt = selected?.let { marked["$y-$mo-$it"] ?: 0 } ?: 0
        if (selected != null) {
            Spacer(Modifier.height(14.dp))
            Surface(shape = RoundedCornerShape(CARD_RADIUS), color = C_CARD, shadowElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp))
                        .background(if (selCnt > 0) C_PRIMARY else C_DIVIDER))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${mo + 1} 月 $selected 日", fontSize = 14.sp,
                            fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = C_TEXT)
                        Text(if (selCnt > 0) "这一天写了 $selCnt 篇日记" else "这一天没有记录",
                            fontSize = 11.sp, fontFamily = Fonts.cn, color = C_SUB,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
        Text("共 ${diaries.size} 篇日记 · 圆点为有记录的日子",
            fontSize = 11.sp, fontFamily = Fonts.cn, color = C_SUB,
            modifier = Modifier.padding(top = 16.dp))
    }
}

@Composable
fun EditorScreen(initial: Diary?, onDismiss: () -> Unit, onSave: (Diary) -> Unit) {
    var text by remember { mutableStateOf(initial?.content ?: "") }
    var tag by remember { mutableStateOf(initial?.tag ?: "") }
    val nowLabel = remember(initial) {
        SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
            .format(Date(initial?.createTime ?: System.currentTimeMillis()))
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = C_BG) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.background(Brush.horizontalGradient(listOf(C_PRIMARY, C_PRIMARY_DARK)))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onDismiss) {
                            Text("取消", color = Color.White, fontFamily = Fonts.cn, fontSize = 14.sp)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (initial == null) "写日记" else "编辑", fontSize = 15.sp,
                                color = Color.White, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold)
                            Text(nowLabel, fontSize = 10.sp, color = Color.White.copy(0.72f), fontFamily = Fonts.cn)
                        }
                        TextButton(onClick = {
                            if (text.isBlank()) return@TextButton
                            val now = System.currentTimeMillis()
                            onSave(initial?.copy(content = text, tag = tag.trim(), updateTime = now)
                                ?: Diary(content = text, tag = tag.trim(), createTime = now, updateTime = now))
                        }) {
                            Text("保存", color = Color.White, fontFamily = Fonts.cn,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                BasicTextField(
                    value = tag, onValueChange = { tag = it }, singleLine = true,
                    textStyle = TextStyle(fontSize = 12.sp, color = C_PRIMARY_DARK, fontFamily = Fonts.cn),
                    cursorBrush = SolidColor(C_PRIMARY),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    decorationBox = { inner ->
                        if (tag.isEmpty()) Text("＋ 加个标签（可选）", color = C_SUB, fontSize = 12.sp, fontFamily = Fonts.cn)
                        inner()
                    }
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(C_DIVIDER))
                BasicTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    cursorBrush = SolidColor(C_PRIMARY),
                    textStyle = TextStyle(fontSize = 16.sp, lineHeight = 30.sp, color = C_TEXT, fontFamily = Fonts.cn),
                    decorationBox = { inner ->
                        if (text.isEmpty()) Text("今天发生了什么…", color = C_SUB, fontSize = 16.sp, fontFamily = Fonts.cn)
                        inner()
                    }
                )
            }
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomEnd) {
                Surface(shape = RoundedCornerShape(14.dp), color = C_CARD, shadowElevation = 2.dp) {
                    Text("${text.length} 字", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
    }
}

@Composable
fun DetailScreen(d: Diary, dav: WebDavSync, onDismiss: () -> Unit, onEdit: (Diary) -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = d.createTime }
    val full = SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(cal.time)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = C_BG) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.background(Brush.horizontalGradient(listOf(C_PRIMARY, C_PRIMARY_DARK)))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White)
                        }
                        Text(full, Modifier.weight(1f), fontSize = 13.sp, color = Color.White, fontFamily = Fonts.cn)
                        IconButton(onClick = { onEdit(d) }) {
                            Icon(Icons.Default.Edit, "编辑", tint = Color.White)
                        }
                    }
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Surface(shape = RoundedCornerShape(CARD_RADIUS), color = C_CARD, shadowElevation = 2.dp) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp)) {
                            if (d.tag.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(bottom = 12.dp)) {
                                    Box(Modifier.width(3.dp).height(13.dp).clip(RoundedCornerShape(2.dp)).background(C_PRIMARY))
                                    Spacer(Modifier.width(7.dp))
                                    Text(d.tag, fontSize = 12.sp, fontFamily = Fonts.cn,
                                        color = C_PRIMARY_DARK, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(d.content, fontSize = 16.sp, lineHeight = 30.sp,
                                fontFamily = Fonts.cn, color = C_TEXT)
                            if (d.images.isNotBlank()) {
                                Spacer(Modifier.height(16.dp))
                                ImagesSection(d, dav)
                            }
                            Spacer(Modifier.height(16.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(C_DIVIDER))
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("${d.content.length} 字", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB)
                                if (d.address.isNotBlank()) {
                                    Icon(Icons.Default.LocationOn, null, tint = C_SUB, modifier = Modifier.size(12.dp))
                                    Text(d.address, fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB)
                                }
                                if (d.weather.isNotBlank()) {
                                    Text("${d.weather} ${d.temperature}".trim(), fontSize = 10.sp,
                                        fontFamily = Fonts.cn, color = C_SUB)
                                }
                            }
                        }
                    }
                    if (d.device.isNotBlank()) {
                        Text("来自 ${d.device}", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB,
                            modifier = Modifier.padding(top = 12.dp, start = 4.dp))
                    }
                    Spacer(Modifier.height(40.dp))
                }
            }
        }
    }
}

@Composable
fun ImagesSection(d: Diary, dav: WebDavSync) {
    val names = remember(d.images) {
        d.images.split("|").filter { it.isNotBlank() }
            .map { it.substringAfterLast('/') }
            .filter { it.endsWith(".jpeg") || it.endsWith(".jpg") || it.endsWith(".png") }
    }
    var bitmaps by remember { mutableStateOf<List<android.graphics.Bitmap>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(names) {
        val out = withContext(Dispatchers.IO) {
            val list = mutableListOf<android.graphics.Bitmap>()
            names.forEach { n ->
                val f = dav.downloadImage(n)
                if (f == null) { err = "下载失败：$n"; return@forEach }
                val bmp = runCatching { android.graphics.BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
                if (bmp == null) { err = "解码失败：$n" } else list.add(bmp)
            }
            list
        }
        bitmaps = out
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        bitmaps.forEach { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)),
                contentScale = ContentScale.FillWidth
            )
        }
        if (bitmaps.isEmpty() && names.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = C_PRIMARY)
                Spacer(Modifier.width(8.dp))
                Text(err ?: "图片加载中…", fontSize = 11.sp, fontFamily = Fonts.cn, color = C_SUB)
            }
        }
    }
}
