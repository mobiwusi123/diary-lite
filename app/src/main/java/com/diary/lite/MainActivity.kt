package com.diary.lite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.platform.LocalContext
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

enum class Screen { LIST, CALENDAR, STATS }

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
    var pinned by remember { mutableStateOf(loadPinned(store.ctxForImages())) }
    val scope = rememberCoroutineScope()

    fun refresh() { diaries = store.load().sortedByDescending { it.createTime } }

    val shown = remember(diaries, query, pinned) {
        val base = if (query.isBlank()) diaries
        else diaries.filter { it.content.contains(query, true) || it.address.contains(query, true) }
        val sorted = base.sortedWith(
            compareByDescending<Diary> { pinned.contains(it.uuid) }.thenByDescending { it.createTime }
        )
        sorted.groupBy { if (pinned.contains(it.uuid)) "置顶" else monthLabel(it.createTime) }.toList()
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
                                        when (screen) {
                                            Screen.LIST -> "日记"
                                            Screen.CALENDAR -> "日历"
                                            Screen.STATS -> "统计"
                                        },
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
                                    screen = when (screen) {
                                        Screen.LIST -> Screen.CALENDAR
                                        Screen.CALENDAR -> Screen.STATS
                                        Screen.STATS -> Screen.LIST
                                    }
                                }) {
                                    Icon(
                                        when (screen) {
                                            Screen.LIST -> Icons.Default.CalendarMonth
                                            Screen.CALENDAR -> Icons.Default.Insights
                                            Screen.STATS -> Icons.AutoMirrored.Filled.List
                                        },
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
                                                val merged = if (remote == null) diaries
                                                else (remote + diaries).groupBy { it.uuid }
                                                    .map { it.value.maxByOrNull { d -> d.updateTime }!! }
                                                // 先补传本地还没有上云的图片
                                                val up = withContext(Dispatchers.IO) { dav.uploadMissing(merged) }
                                                store.save(merged)
                                                dav.push(merged)
                                                if (remote == null) "已上传 ${merged.size} 篇" + if (up > 0) "，图片 $up 张" else ""
                                                else "同步完成，共 ${merged.size} 篇" + if (up > 0) "，图片 $up 张" else ""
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
                                    DiaryRow(d,
                                        onClick = { detail = d },
                                        pinnedFlag = pinned.contains(d.uuid),
                                        onPin = {
                                            val wasPinned = pinned.contains(d.uuid)
                                            pinned = if (wasPinned) pinned - d.uuid else pinned + d.uuid
                                            savePinned(store.ctxForImages(), pinned)
                                            msg = if (wasPinned) "已取消置顶" else "已置顶"
                                        },
                                        onEdit = { editing = d; showEditor = true },
                                        onDelete = {
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    store.save(store.load().filter { it.uuid != d.uuid })
                                                    d.imageNames.forEach { ImageStore.delete(store.ctxForImages(), it) }
                                                }
                                                refresh(); msg = "已删除"
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                Screen.CALENDAR -> CalendarScreen(diaries, calMonth) { calMonth = it }
                Screen.STATS -> StatsScreen(diaries)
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
        DetailScreen(d, dav,
            onDismiss = { detail = null },
            onEdit = { editing = it; detail = null; showEditor = true },
            onDelete = { target ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        store.save(store.load().filter { it.uuid != target.uuid })
                        target.imageNames.forEach { ImageStore.delete(store.ctxForImages(), it) }
                        true
                    }
                    if (ok) { refresh(); detail = null; msg = "已删除" }
                }
            })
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
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DiaryRow(d: Diary, onClick: () -> Unit, pinnedFlag: Boolean = false, onPin: () -> Unit = {}, onEdit: () -> Unit = {}, onDelete: () -> Unit = {}) {
    val cal = Calendar.getInstance().apply { timeInMillis = d.createTime }
    val day = SimpleDateFormat("dd", Locale.CHINA).format(cal.time)
    val week = weekName(cal.get(Calendar.DAY_OF_WEEK))
    val mon = SimpleDateFormat("M月", Locale.CHINA).format(cal.time)
    val hm = SimpleDateFormat("HH:mm", Locale.CHINA).format(cal.time)
    val imgCount = d.imageNames.size

    var menu by remember { mutableStateOf(false) }
    Box {
    Row(
        Modifier.fillMaxWidth()
            .drawBehind {
                val x = 70.dp.toPx() - 10.dp.toPx()
                drawLine(C_DIVIDER, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawCircle(C_PRIMARY, 3.dp.toPx(), Offset(x, 26.dp.toPx()))
            }
            .combinedClickable(onClick = { onClick() }, onLongClick = { menu = true })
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
                if (pinnedFlag) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)) {
                        Icon(Icons.Default.VerticalAlignTop, null, tint = C_PRIMARY,
                            modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("置顶", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_PRIMARY_DARK)
                    }
                }
                if (pinnedFlag) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)) {
                        Icon(Icons.Default.VerticalAlignTop, null, tint = C_PRIMARY,
                            modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("置顶", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_PRIMARY_DARK)
                    }
                }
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
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        DropdownMenuItem(
            text = { Text(if (pinnedFlag) "取消置顶" else "置顶", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.VerticalAlignTop, null, tint = C_PRIMARY, modifier = Modifier.size(18.dp)) },
            onClick = { menu = false; onPin() }
        )
        DropdownMenuItem(
            text = { Text("编辑", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Edit, null, tint = C_PRIMARY, modifier = Modifier.size(18.dp)) },
            onClick = { menu = false; onEdit() }
        )
        DropdownMenuItem(
            text = { Text("删除", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = Color(0xFFD9534F), modifier = Modifier.size(18.dp)) },
            onClick = { menu = false; onDelete() }
        )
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
    var images by remember {
        mutableStateOf(initial?.imageNames ?: emptyList())
    }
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
                            onSave(
                                (initial ?: Diary(createTime = now, updateTime = now)).copy(
                                    content = text,
                                    tag = tag.trim(),
                                    images = images.joinToString("|"),
                                    updateTime = now
                                )
                            )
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
                if (images.isNotEmpty() || true) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        EditorImageStrip(
                            names = images,
                            onAdd = { images = images + it },
                            onRemove = { n -> images = images - n }
                        )
                    }
                }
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
fun DetailScreen(d: Diary, dav: WebDavSync, onDismiss: () -> Unit, onEdit: (Diary) -> Unit, onDelete: (Diary) -> Unit = {}) {
    var confirmDel by remember { mutableStateOf(false) }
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
                        IconButton(onClick = { confirmDel = true }) {
                            Icon(Icons.Default.DeleteOutline, "删除", tint = Color.White)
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
    if (confirmDel) {
        Dialog(onDismissRequest = { confirmDel = false }) {
            Surface(shape = RoundedCornerShape(18.dp), color = C_CARD, shadowElevation = 6.dp) {
                Column(Modifier.padding(22.dp)) {
                    Text("删除这篇日记？", fontFamily = Fonts.cn, fontSize = 16.sp,
                        fontWeight = FontWeight.Bold, color = C_TEXT)
                    Spacer(Modifier.height(8.dp))
                    Text("删除后本地和云端都会移除，无法恢复。", fontFamily = Fonts.cn,
                        fontSize = 12.sp, color = C_SUB, lineHeight = 18.sp)
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { confirmDel = false },
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text("取消", fontFamily = Fonts.cn, fontSize = 13.sp, color = C_TEXT) }
                        Button(
                            onClick = { confirmDel = false; onDelete(d) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9534F)),
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text("删除", fontFamily = Fonts.cn, fontSize = 13.sp) }
                    }
                }
            }
        }
    }
}

@Composable
fun ImagesSection(d: Diary, dav: WebDavSync) {
    val ctx = LocalContext.current
    val names = remember(d.images) { ImageStore.names(d.images) }
    var bitmaps by remember { mutableStateOf<List<android.graphics.Bitmap>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(names) {
        val out = withContext(Dispatchers.IO) {
            val list = mutableListOf<android.graphics.Bitmap>()
            names.forEach { n ->
                // 本地有就直接读，没有才去云端下
                val local = ImageStore.localFile(ctx, n)
                val f = if (local.exists() && local.length() > 0) local else dav.downloadImage(n)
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


/** 统计页：总览数字 + 每月柱状 + 连续记录 + 热力图 */
@Composable
fun StatsScreen(diaries: List<Diary>) {
    if (diaries.isEmpty()) {
        EmptyState("") {}; return
    }
    val total = diaries.size
    val totalChars = diaries.sumOf { it.content.length }
    val totalImgs = diaries.sumOf { it.imageNames.size }
    val days = diaries.map {
        val c = Calendar.getInstance().apply { timeInMillis = it.createTime }
        "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"
    }.distinct().size
    // 连续记录天数（从今天往前数）
    val daySet = diaries.map {
        val c = Calendar.getInstance().apply { timeInMillis = it.createTime }
        val k = Calendar.getInstance().apply { set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        k.timeInMillis
    }.toSet()
    var streak = 0
    val cur = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    if (!daySet.contains(cur.timeInMillis)) cur.add(Calendar.DAY_OF_MONTH, -1)
    while (daySet.contains(cur.timeInMillis)) { streak++; cur.add(Calendar.DAY_OF_MONTH, -1) }

    // 近 6 个月篇数
    val now = Calendar.getInstance()
    val months = (0 until 6).map { back ->
        (now.clone() as Calendar).apply { add(Calendar.MONTH, -back) }
    }.reversed()
    val counts = months.map { m ->
        val y = m.get(Calendar.YEAR); val mo = m.get(Calendar.MONTH)
        diaries.count {
            val c = Calendar.getInstance().apply { timeInMillis = it.createTime }
            c.get(Calendar.YEAR) == y && c.get(Calendar.MONTH) == mo
        }
    }
    val maxCount = (counts.maxOrNull() ?: 1).coerceAtLeast(1)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        // 概览卡
        Surface(shape = RoundedCornerShape(CARD_RADIUS), color = C_CARD, shadowElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp)) {
                StatCell("$total", "篇日记", Modifier.weight(1f))
                VerticalDivider()
                StatCell("$days", "天记录", Modifier.weight(1f))
                VerticalDivider()
                StatCell("$streak", "连续天", Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(12.dp))
        // 字数 / 图片
        Surface(shape = RoundedCornerShape(CARD_RADIUS), color = C_CARD, shadowElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp)) {
                StatCell(fmtNum(totalChars), "总字数", Modifier.weight(1f))
                VerticalDivider()
                StatCell("$totalImgs", "张图片", Modifier.weight(1f))
                VerticalDivider()
                StatCell(fmtNum(if (total > 0) totalChars / total else 0), "篇均字数", Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))
        // 近 6 个月柱状
        Surface(shape = RoundedCornerShape(CARD_RADIUS), color = C_CARD, shadowElevation = 2.dp) {
            Column(Modifier.padding(18.dp)) {
                Text("近 6 个月", fontSize = 13.sp, fontFamily = Fonts.cn,
                    fontWeight = FontWeight.Bold, color = C_TEXT)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().height(120.dp), verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    months.forEachIndexed { i, m ->
                        val h = if (maxCount == 0) 0f else (counts[i].toFloat() / maxCount)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom) {
                            if (counts[i] > 0) Text("${counts[i]}", fontSize = 9.sp,
                                fontFamily = Fonts.num, color = C_PRIMARY_DARK,
                                modifier = Modifier.padding(bottom = 4.dp))
                            Box(
                                Modifier.fillMaxWidth().fillMaxHeight(if (h < 0.04f) 0.04f else h)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (counts[i] > 0) Brush.verticalGradient(listOf(C_PRIMARY, C_PRIMARY_DARK))
                                        else SolidColor(C_DIVIDER)
                                    )
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    months.forEach { m ->
                        Text("${m.get(Calendar.MONTH) + 1}月", Modifier.weight(1f), fontSize = 9.sp,
                            fontFamily = Fonts.cn, color = C_SUB, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        // 最多产月份
        val bestIdx = counts.indices.maxByOrNull { counts[it] }
        if (bestIdx != null && counts[bestIdx] > 0) {
            Surface(shape = RoundedCornerShape(CARD_RADIUS), color = C_PRIMARY_SOFT) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.EmojiEvents, null, tint = C_PRIMARY_DARK, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("最近半年最勤的是 ${months[bestIdx].get(Calendar.MONTH) + 1} 月",
                            fontSize = 13.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = C_TEXT)
                        Text("写了 ${counts[bestIdx]} 篇", fontSize = 11.sp, fontFamily = Fonts.cn,
                            color = C_SUB, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 22.sp, fontFamily = Fonts.num, color = C_PRIMARY_DARK,
            fontWeight = FontWeight.Bold)
        Text(label, fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB,
            modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun VerticalDivider() {
    Box(Modifier.width(1.dp).height(28.dp).background(C_DIVIDER))
}

fun fmtNum(n: Int): String = when {
    n >= 10000 -> String.format("%.1f万", n / 10000f)
    n >= 1000 -> String.format("%,d", n)
    else -> "$n"
}

// ── 置顶持久化 ────────────────────────────────────────
fun loadPinned(ctx: android.content.Context): Set<String> =
    ctx.getSharedPreferences("pinned", android.content.Context.MODE_PRIVATE)
        .getStringSet("uuids", emptySet())?.toSet() ?: emptySet()

fun savePinned(ctx: android.content.Context, set: Set<String>) {
    ctx.getSharedPreferences("pinned", android.content.Context.MODE_PRIVATE)
        .edit().putStringSet("uuids", set).apply()
}
