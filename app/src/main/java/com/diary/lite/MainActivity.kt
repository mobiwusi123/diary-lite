package com.diary.lite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
val C_BG = Color(0xFFF8F8F8)           // colorBg
val C_TEXT = Color(0xFF363847)         // colorText
val C_TEXT_DARK = Color(0xFF2B2D38)    // colorTextDark
val C_SUB = Color(0xFFB2B2B2)          // colorSubTitle
val C_DIVIDER = Color(0xFFEEEEEE)      // colorDivider
val C_CARD = Color(0xFFFFFFFF)         // contentBg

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

@OptIn(ExperimentalMaterial3Api::class)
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
    var calMonth by remember { mutableStateOf(Calendar.getInstance()) }
    val scope = rememberCoroutineScope()

    fun refresh() { diaries = store.load().sortedByDescending { it.createTime } }

    val shown = remember(diaries, query) {
        if (query.isBlank()) diaries
        else diaries.filter { it.content.contains(query, true) || it.address.contains(query, true) }
    }

    Scaffold(
        containerColor = C_BG,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        if (searching) {
                            BasicTextField(
                                value = query, onValueChange = { query = it }, singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontFamily = Fonts.cn),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (query.isEmpty()) Text("搜索…", color = Color.White.copy(0.6f), fontSize = 15.sp, fontFamily = Fonts.cn)
                                    inner()
                                }
                            )
                        } else {
                            Column {
                                Text(
                                    if (screen == Screen.LIST) "日记" else "日历",
                                    fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = Fonts.cn
                                )
                                Text("共 ${diaries.size} 篇", fontSize = 10.sp, fontFamily = Fonts.cn,
                                    color = Color.White.copy(0.75f))
                            }
                        }
                    },
                    navigationIcon = {
                        if (searching) IconButton(onClick = { searching = false; query = "" }) {
                            Icon(Icons.Default.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        if (searching) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, "清除") }
                        } else {
                            IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, "搜索") }
                            IconButton(onClick = {
                                screen = if (screen == Screen.LIST) Screen.CALENDAR else Screen.LIST
                            }) {
                                Icon(if (screen == Screen.LIST) Icons.Default.DateRange else Icons.Default.Menu, "视图")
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
                            IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "设置") }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = C_PRIMARY,
                        titleContentColor = Color.White,
                        actionIconContentColor = Color.White,
                        navigationIconContentColor = Color.White
                    )
                )
                msg?.let {
                    Surface(color = C_PRIMARY.copy(alpha = 0.15f)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(it, Modifier.weight(1f), fontSize = 12.sp, fontFamily = Fonts.cn, color = C_TEXT)
                            Text("×", Modifier.clickable { msg = null }.padding(6.dp), fontSize = 15.sp, color = C_SUB)
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = null; showEditor = true },
                containerColor = C_PRIMARY
            ) { Icon(Icons.Default.Add, "写日记", tint = Color.White) }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (screen) {
                Screen.LIST ->
                    if (shown.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (query.isBlank()) "写下第一篇日记吧" else "没有找到",
                                fontSize = 13.sp, color = C_SUB, fontFamily = Fonts.cn
                            )
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(shown, key = { it.uuid }) { d ->
                                DiaryRow(d) { detail = d }
                            }
                            item { Spacer(Modifier.height(80.dp)) }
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

/** 原版 vh_diary.xml 复刻：左侧 70dp 日期列 + 右侧圆角卡片 */
@Composable
fun DiaryRow(d: Diary, onClick: () -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = d.createTime }
    val day = SimpleDateFormat("dd", Locale.CHINA).format(cal.time)
    val week = weekName(cal.get(Calendar.DAY_OF_WEEK))
    val mon = SimpleDateFormat("M月", Locale.CHINA).format(cal.time)
    val hm = SimpleDateFormat("HH:mm", Locale.CHINA).format(cal.time)
    val hasImg = d.images.isNotBlank()

    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(top = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        // 左：日期列
        Column(
            Modifier.width(70.dp).padding(top = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(day, fontSize = 20.sp, fontFamily = Fonts.day, color = C_TEXT)
            Text("$mon/$week", fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB,
                modifier = Modifier.padding(top = 4.dp))
            if (hasImg) Text("📷", fontSize = 9.sp, modifier = Modifier.padding(top = 3.dp))
        }
        // 右：卡片
        Surface(
            modifier = Modifier.weight(1f).padding(end = 12.dp, bottom = 4.dp),
            shape = RoundedCornerShape(8.dp),
            color = C_CARD,
            shadowElevation = 1.dp
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                // 标题（有的话）
                if (d.tag.isNotBlank()) {
                    Text(
                        d.tag, fontSize = 12.sp, fontFamily = Fonts.cn,
                        color = C_PRIMARY, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                // 正文
                Text(
                    d.content.ifBlank { "（无内容）" },
                    fontSize = 15.sp, fontFamily = Fonts.cn, color = C_TEXT,
                    lineHeight = 21.sp, maxLines = 6, overflow = TextOverflow.Ellipsis
                )
                // 底部：时间 · 地点
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(hm, fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB)
                    Spacer(Modifier.weight(1f))
                    if (d.address.isNotBlank()) {
                        Text(
                            "📍 ${d.address.take(12)}", fontSize = 10.sp,
                            fontFamily = Fonts.cn, color = C_SUB, maxLines = 1
                        )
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
            m["${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"] =
                (m["${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"] ?: 0) + 1
        }
        m
    }
    val y = month.get(Calendar.YEAR)
    val mo = month.get(Calendar.MONTH)
    val first = Calendar.getInstance().apply { set(y, mo, 1) }
    val maxDay = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    val startDow = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange((month.clone() as Calendar).apply { add(Calendar.MONTH, -1) }) }) {
                Icon(Icons.Default.ChevronLeft, "上月", tint = C_PRIMARY)
            }
            Text("$y 年 ${mo + 1} 月", Modifier.weight(1f), fontSize = 16.sp,
                fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = C_TEXT,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onClick = { onChange((month.clone() as Calendar).apply { add(Calendar.MONTH, 1) }) }) {
                Icon(Icons.Default.ChevronRight, "下月", tint = C_PRIMARY)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                Text(it, Modifier.weight(1f), fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        var day = 1
        var dow = 0
        while (day <= maxDay) {
            Row(Modifier.fillMaxWidth().height(46.dp)) {
                for (i in 0..6) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        if (dow >= startDow && day <= maxDay) {
                            val key = "$y-$mo-$day"
                            val cnt = marked[key] ?: 0
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier.size(32.dp).clip(RoundedCornerShape(16.dp))
                                        .background(if (cnt > 0) C_PRIMARY else Color.Transparent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "$day", fontSize = 13.sp, fontFamily = Fonts.num,
                                        color = if (cnt > 0) Color.White else C_TEXT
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
        Text("共 ${diaries.size} 篇日记 · 高亮为有记录的日子",
            fontSize = 11.sp, fontFamily = Fonts.cn, color = C_SUB,
            modifier = Modifier.padding(top = 16.dp))
    }
}

@Composable
fun EditorScreen(initial: Diary?, onDismiss: () -> Unit, onSave: (Diary) -> Unit) {
    var text by remember { mutableStateOf(initial?.content ?: "") }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = C_BG) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(C_PRIMARY).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("取消", color = Color.White, fontFamily = Fonts.cn, fontSize = 14.sp) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        if (text.isBlank()) return@TextButton
                        val now = System.currentTimeMillis()
                        onSave(initial?.copy(content = text, updateTime = now)
                            ?: Diary(content = text, createTime = now, updateTime = now))
                    }) { Text("保存", color = Color.White, fontFamily = Fonts.cn, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
                BasicTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    textStyle = TextStyle(fontSize = 16.sp, lineHeight = 28.sp, color = C_TEXT, fontFamily = Fonts.cn),
                    decorationBox = { inner ->
                        if (text.isEmpty()) Text("今天发生了什么…", color = C_SUB, fontSize = 16.sp, fontFamily = Fonts.cn)
                        inner()
                    }
                )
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
                Row(
                    Modifier.fillMaxWidth().background(C_PRIMARY).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.ArrowBack, "返回", tint = Color.White) }
                    Text(full, Modifier.weight(1f), fontSize = 13.sp, color = Color.White, fontFamily = Fonts.cn)
                    IconButton(onClick = { onEdit(d) }) { Icon(Icons.Default.Edit, "编辑", tint = Color.White) }
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Text(d.content, fontSize = 16.sp, lineHeight = 28.sp, fontFamily = Fonts.cn, color = C_TEXT)
                    if (d.images.isNotBlank()) {
                        Spacer(Modifier.height(16.dp))
                        ImagesSection(d, dav)
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (d.address.isNotBlank()) Text("📍 ${d.address}", fontSize = 11.sp, fontFamily = Fonts.cn, color = C_SUB)
                        if (d.weather.isNotBlank()) Text("${d.weather} ${d.temperature}".trim(), fontSize = 11.sp, fontFamily = Fonts.cn, color = C_SUB)
                        if (d.device.isNotBlank()) Text("📱 ${d.device}", fontSize = 11.sp, fontFamily = Fonts.cn, color = C_SUB)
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
                val bmp = runCatching { android.graphics.BitmapFactory.decodeFile(f.absolutePath) }
                    .getOrNull()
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
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.FillWidth
            )
        }
        if (bitmaps.isEmpty() && names.isNotEmpty()) {
            Text(err ?: "图片加载中…", fontSize = 11.sp, fontFamily = Fonts.cn, color = C_SUB)
        }
    }
}
