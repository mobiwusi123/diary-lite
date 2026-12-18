package com.diary.lite

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.toArgb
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

// ── 原版取色（浅色，供未接入主题的旧代码用） ──────────────
val C_PRIMARY = Color(0xFF3BB4C1)
val C_PRIMARY_DARK = Color(0xFF069EAF)
val C_PRIMARY_SOFT = Color(0xFFE4F5F7)
val C_BG = Color(0xFFF8F8F8)
val C_TEXT = Color(0xFF363847)
val C_TEXT_DARK = Color(0xFF2B2D38)
val C_SUB = Color(0xFFB2B2B2)
val C_DIVIDER = Color(0xFFEEEEEE)
val C_CARD = Color(0xFFFFFFFF)
val C_DANGER = Color(0xFFD9534F)

// 统一圆角 / 间距
val CARD_RADIUS = 14.dp
val GUTTER = 14.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = DiaryStore(this)
        val dav = WebDavSync(this)
        setContent {
            var mode by remember { mutableStateOf(ThemePrefs.get(this)) }
            DiaryTheme(mode) {
                DiaryApp(store, dav, mode, onTheme = {
                    ThemePrefs.set(this, it); mode = it
                }, onImport = { text ->
                    val incoming = Share.parseDiaryJson(text)
                    if (incoming == null) "导入失败：不是有效的 diary.json"
                    else {
                        val (merged, added, updated) = Share.importInto(store.loadAll(), incoming)
                        store.save(merged)
                        "导入完成：新增 $added 篇，更新 $updated 篇"
                    }
                })
            }
        }
    }
}

enum class Screen { LIST, CALENDAR, STATS }

fun monthLabel(time: Long): String =
    SimpleDateFormat("yyyy 年 M 月", Locale.CHINA).format(Date(time))

/** 日期键：yyyy-M-d（本地时区） */
fun dayKey(time: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = time }
    return "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"
}

fun dayStartMs(y: Int, m: Int, d: Int): Long =
    Calendar.getInstance().apply {
        clear(); set(y, m, d)
    }.timeInMillis

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DiaryApp(
    store: DiaryStore, dav: WebDavSync,
    themeMode: ThemeMode, onTheme: (ThemeMode) -> Unit,
    onImport: (String) -> String = { "" },
) {
    val ctx = LocalContext.current
    val p = palette()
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
    var calSelectedDay by remember { mutableStateOf<Long?>(null) } // 点日历某天 -> 回到列表看那天
    var exportDialog by remember { mutableStateOf(false) }
    var colorTarget by remember { mutableStateOf<Diary?>(null) }
    var showReader by remember { mutableStateOf(false) }
    var readerInitialUuid by remember { mutableStateOf<String?>(null) }
    var showShelf by remember { mutableStateOf(false) }
    var readerBook by remember { mutableStateOf<Book?>(null) }
    var showReaderNotes by remember { mutableStateOf(false) }
    var shelfRefresh by remember { mutableIntStateOf(0) }
    var annotationVersion by remember { mutableIntStateOf(0) }
    val annotationStore = remember { AnnotationStore(ctx) }
    val bookshelfStore = remember { BookStore(ctx) }
    val scope = rememberCoroutineScope()

    fun refresh() { diaries = store.load().sortedByDescending { it.createTime } }

    fun setColor(d: Diary, argb: Int) {
        val hex = String.format("#%06X", 0xFFFFFF and argb)
        val all = store.loadAll().map { if (it.uuid == d.uuid) it.copy(color = hex, updateTime = System.currentTimeMillis()) else it }
        store.save(all); refresh()
        detail = if (detail?.uuid == d.uuid) all.firstOrNull { it.uuid == d.uuid } else detail
        if (dav.account.isNotEmpty()) scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val etag = dav.etag()
                    runCatching { dav.push(all, etag) }.onFailure { e ->
                        if (e.message?.contains("已被其他设备修改") == true) {
                            val merged = Merge.merge(store.loadAll(), dav.pull() ?: emptyList())
                            store.save(merged); dav.push(merged, dav.etag())
                        } else throw e
                    }
                }
            }
        }
        msg = "底色已改"
    }


    // 置顶：旧 SharedPreferences 里的 uuid 迁到日记的 color 字段（随 diary.json 同步）
    LaunchedEffect(Unit) {
        val legacy = loadPinned(ctx)
        if (legacy.isNotEmpty()) {
            val all = store.loadAll().map { if (legacy.contains(it.uuid) && !it.isPinned) it.withPinned(true) else it }
            store.save(all)
            savePinned(ctx, emptySet())
            refresh()
        }
    }

    val shown = remember(diaries, query, calSelectedDay) {
        var base = diaries
        if (calSelectedDay != null) {
            val lo = calSelectedDay!!
            val hi = lo + 24L * 3600 * 1000
            base = base.filter { it.createTime in lo until hi }
        }
        if (query.isNotBlank()) base = base.filter {
            it.content.contains(query, true) || it.address.contains(query, true) || it.tag.contains(query, true)
        }
        base.sortedWith(
            compareByDescending<Diary> { it.isPinned }.thenByDescending { it.createTime }
        ).groupBy { if (it.isPinned) "置顶" else monthLabel(it.createTime) }.toList()
    }
    val months = remember(diaries) { diaries.map { monthLabel(it.createTime) }.distinct().size }

    fun togglePin(d: Diary) {
        val all = store.loadAll().map { if (it.uuid == d.uuid) it.withPinned(!it.isPinned) else it }
        store.save(all); refresh()
        msg = if (d.isPinned) "已取消置顶" else "已置顶，会随日记同步"
        // 立刻把本次改动推到云端（带 ETag 乐观锁，冲突则重新合并后再推）
        if (dav.account.isNotEmpty()) {
            val snapshot = all
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching {
                    val etag = dav.etag()
                    runCatching { dav.push(snapshot, etag) }.onFailure { e ->
                        if (e.message?.contains("已被其他设备修改") == true) {
                            val merged = Merge.merge(store.loadAll(), dav.pull() ?: emptyList())
                            store.save(merged)
                            dav.push(merged, dav.etag())
                        } else throw e
                    }
                }.isSuccess }
                if (!r) msg = "已置顶（云端同步稍后进行）"
            }
        }
    }

    fun deleteDiary(target: Diary) {
        scope.launch {
            val all = withContext(Dispatchers.IO) {
                val list = store.loadAll().map { if (it.uuid == target.uuid) it.softDelete() else it }
                store.save(list)
                annotationStore.removeDiary(target.uuid)
                // 本地图片缓存清理（云端图留着无妨，软删除标记会传播）
                (target.allImageNames).forEach { ImageStore.delete(ctx, it) }
                list
            }
            refresh(); detail = null; msg = "已删除"
            if (dav.account.isNotEmpty()) {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val etag = dav.etag()
                        runCatching { dav.push(all, etag) }.onFailure { e ->
                            if (e.message?.contains("已被其他设备修改") == true) {
                                val merged = Merge.merge(store.loadAll(), dav.pull() ?: emptyList())
                                store.save(merged)
                                dav.push(merged, dav.etag())
                            } else throw e
                        }
                    }.isSuccess
                }
                if (!ok) msg = "已删除（云端同步稍后进行）"
            }
        }
    }

    // 后台自动同步：进应用和每 60 秒一次（只在已配置 WebDAV 时）
    fun doSync(silent: Boolean = false, onDone: (String) -> Unit = {}) {
        if (dav.account.isEmpty()) {
            if (!silent) { msg = "请先配置坚果云"; onDone("no-account") }
            return
        }
        scope.launch {
            if (!silent) syncing = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val local = store.loadAll()
                    var remote = dav.pull()
                    var merged = if (remote == null) local else Merge.merge(local, remote)
                    // 乐观锁：带 ETag 条件写；云端并发改了（412）就重新拉一次算
                    if (remote != null) {
                        val etag = dav.etag()
                        runCatching { dav.push(merged, etag) }.onFailure { e ->
                            if (e.message?.contains("已被其他设备修改") == true) {
                                remote = dav.pull()
                                merged = Merge.merge(local, remote ?: emptyList())
                                dav.push(merged, dav.etag())
                            } else throw e
                        }
                    } else {
                        dav.push(merged)
                    }
                    // 补传本地图片
                    val up = dav.uploadMissing(merged)
                    store.save(merged)
                    // 书籍与阅读进度同步（坚果云）
                    val bookResult = runCatching { dav.syncBooks(bookshelfStore) }
                    val alive = merged.filter { !it.isDeleted }.size
                    buildString {
                        append("同步完成，共 $alive 篇")
                        if (up > 0) append("，上传图片 $up 张")
                        bookResult.onSuccess { bookSync ->
                            if (bookSync.uploaded > 0) append("，上传书籍 ${bookSync.uploaded} 本")
                            if (bookSync.downloaded > 0) append("，下载书籍 ${bookSync.downloaded} 本")
                            if (bookSync.removed > 0) append("，清理书籍 ${bookSync.removed} 本")
                        }.onFailure { error ->
                            append("；书籍同步失败：${error.message ?: "未知错误"}")
                        }
                    }
                }.getOrElse { "同步失败：${it.message}" }
            }
            refresh()
            shelfRefresh++
            annotationVersion++
            if (!silent) { msg = result; syncing = false }
            else if (result.startsWith("同步失败")) msg = result
            onDone(result)
        }
    }

    LaunchedEffect(Unit) {
        if (dav.account.isNotEmpty()) doSync(silent = true)
    }
    // 后台定时静默同步
    LaunchedEffect(dav.account) {
        while (dav.account.isNotEmpty()) {
            delay(60_000)
            doSync(silent = true)
        }
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            Column {
                Box(Modifier.background(Brush.horizontalGradient(listOf(p.primary, p.primaryDark)))) {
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
                                            Screen.LIST -> "阅记"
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
                                 IconButton(onClick = { readerInitialUuid = null; showReader = true }) {
                                     Icon(Icons.Default.MenuBook, "阅读")
                                 }
                                 IconButton(onClick = { showReaderNotes = true }) {
                                     Icon(Icons.Default.EditNote, "阅读标注")
                                 }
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
                                IconButton(onClick = { doSync() }) {
                                    if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                    else Icon(Icons.Default.Sync, "同步")
                                    if (false) {}
                                }
                                Box {
                                    IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.MoreVert, "更多") }
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        DropdownMenuItem(
                                            text = { Text("写新日记", fontFamily = Fonts.cn, fontSize = 14.sp) },
                                            leadingIcon = { Icon(Icons.Default.Add, null, tint = p.primary) },
                                            onClick = { menuExpanded = false; editing = null; showEditor = true }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("阅读", fontFamily = Fonts.cn, fontSize = 14.sp) },
                                            leadingIcon = { Icon(Icons.Default.MenuBook, null, tint = p.primary) },
                                            onClick = { menuExpanded = false; readerInitialUuid = null; showReader = true }
                                        )

                                        DropdownMenuItem(
                                            text = { Text("导出 / 分享", fontFamily = Fonts.cn, fontSize = 14.sp) },
                                            leadingIcon = { Icon(Icons.Default.FileDownload, null, tint = p.primary) },
                                            onClick = { menuExpanded = false; exportDialog = true }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("设置", fontFamily = Fonts.cn, fontSize = 14.sp) },
                                            leadingIcon = { Icon(Icons.Default.Settings, null, tint = p.primary) },
                                            onClick = { menuExpanded = false; showSettings = true }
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
                    Surface(color = p.primarySoft, shadowElevation = 1.dp) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (it.startsWith("同步失败")) Icons.Default.Warning else Icons.Default.CloudDone,
                                null, tint = if (it.startsWith("同步失败")) p.danger else p.primaryDark,
                                modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(it, Modifier.weight(1f), fontSize = 12.sp, fontFamily = Fonts.cn, color = p.text)
                            Icon(Icons.Default.Close, "关闭", tint = p.sub,
                                modifier = Modifier.size(16.dp).clickable { msg = null })
                        }
                    }
                }
                calSelectedDay?.let { day ->
                    val c = Calendar.getInstance().apply { timeInMillis = day }
                    Surface(color = p.primarySoft, shadowElevation = 1.dp) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CalendarToday, null, tint = p.primaryDark, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("只看 ${c.get(Calendar.YEAR)} 年 ${c.get(Calendar.MONTH) + 1} 月 ${c.get(Calendar.DAY_OF_MONTH)} 日",
                                Modifier.weight(1f), fontSize = 12.sp, fontFamily = Fonts.cn, color = p.text)
                            TextButton(onClick = { calSelectedDay = null }) {
                                Text("查看全部", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.primaryDark)
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = p.card, tonalElevation = 0.dp) {
                NavigationBarItem(
                    selected = !showShelf,
                    onClick = { showShelf = false },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, "日记") },
                    label = { Text("日记", fontFamily = Fonts.cn, fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = p.primary,
                        selectedTextColor = p.primary,
                        indicatorColor = p.primarySoft,
                        unselectedIconColor = p.sub,
                        unselectedTextColor = p.sub
                    )
                )
                NavigationBarItem(
                    selected = showShelf,
                    onClick = { showShelf = true },
                    icon = { Icon(Icons.Default.LibraryBooks, "书架") },
                    label = { Text("书架", fontFamily = Fonts.cn, fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = p.primary,
                        selectedTextColor = p.primary,
                        indicatorColor = p.primarySoft,
                        unselectedIconColor = p.sub,
                        unselectedTextColor = p.sub
                    )
                )
            }
        },
        floatingActionButton = {
            if (!showShelf) FloatingActionButton(
                onClick = { editing = null; showEditor = true },
                containerColor = p.primary,
                contentColor = p.onPrimary,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp)
            ) { Icon(Icons.Default.Add, "写日记") }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (showShelf) {
                BookShelfScreen(
                    bookStore = bookshelfStore,
                    annotationStore = annotationStore,
                    onBack = { showShelf = false },
                    onOpenBook = { book -> readerBook = book },
                    refreshKey = shelfRefresh
                )
            } else when (screen) {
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
                                        pinnedFlag = d.isPinned,
                                        onPin = { togglePin(d) },
                                        onEdit = { editing = d; detail = null; showEditor = true },
                                        onShare = { Share.shareText(ctx, "分享日记", Share.one(d)) },
                                        onCopy = { Share.copyText(ctx, Share.one(d)); msg = "已复制到剪贴板" },
                                        onColor = { colorTarget = d },
                                        onDelete = { deleteDiary(d) }
                                    )
                                }
                            }
                        }
                    }
                Screen.CALENDAR -> CalendarScreen(diaries, calMonth, { calMonth = it }) { day ->
                    calSelectedDay = day
                    screen = Screen.LIST
                }
                Screen.STATS -> StatsScreen(diaries)
            }
        }
    }

    if (showEditor) EditorScreen(
        initial = editing,
        dav = dav,
        onDismiss = { showEditor = false },
        onSaved = { d, imgsChanged ->
            val list = store.loadAll().toMutableList()
            val i = list.indexOfFirst { it.uuid == d.uuid }
            // 正文编辑后按实际替换区间平移划线锚点；与改动相交的标注会被移除
            val old = editing?.content ?: ""
            annotationStore.onContentEdited(d.uuid, old, d.content)
            if (i >= 0) list[i] = d else list.add(d)
            store.save(list); refresh(); showEditor = false
            // 保存后自动把图片和日记传到云端（配置了账号才传）
            if (dav.account.isNotEmpty()) {
                scope.launch {
                    val r = withContext(Dispatchers.IO) {
                        runCatching {
                            dav.ensureDir()
                            val up = dav.uploadMissing(listOf(d), force = imgsChanged)
                            val etag = dav.etag()
                            runCatching { dav.push(list, etag) }.onFailure { e ->
                                if (e.message?.contains("已被其他设备修改") == true) {
                                    val merged = Merge.merge(store.loadAll(), dav.pull() ?: emptyList())
                                    store.save(merged)
                                    dav.push(merged, dav.etag())
                                } else throw e
                            }
                            up
                        }
                    }
                    msg = r.getOrNull()?.let { if (it > 0) "已保存，图片 $it 张已上云" else "已保存并同步" }
                        ?: "已保存（云端同步失败，可稍后手动同步）"
                }
            } else msg = "已保存"
        }
    )

    detail?.let { d ->
        DetailScreen(d, dav,
            onDismiss = { detail = null },
            onEdit = { editing = it; detail = null; showEditor = true },
            onDelete = { target -> deleteDiary(target) },
            onShare = { Share.shareText(ctx, "分享日记", Share.one(d)) },
            onCopy = { Share.copyText(ctx, Share.one(d)); msg = "已复制到剪贴板" },
            onColor = { colorTarget = d },
            onSyncStatus = { msg = it },
            onRead = { target -> detail = null; readerInitialUuid = target.uuid; showReader = true }
        )
    }

    if (showReader) ReaderScreen(
        diaries = diaries,
        annotationStore = annotationStore,
        initialDiaryUuid = readerInitialUuid,
        onDismiss = { showReader = false },
        onEdit = { target -> showReader = false; editing = target; showEditor = true }
    )

    if (showReaderNotes) ReadingNotesScreen(
        annotationStore = annotationStore,
        diaries = diaries,
        books = remember { bookshelfStore.loadAll() },
        onBack = { showReaderNotes = false },
        onOpenBook = { book -> showReaderNotes = false; readerBook = book },
        onOpenDiary = { diary -> showReaderNotes = false; detail = diary },
        refreshKey = annotationVersion
    )
    readerBook?.let { book ->
        BookReaderScreen(
            book = book,
            bookStore = bookshelfStore,
            annotationStore = annotationStore,
            onDismiss = { readerBook = null; shelfRefresh++ }
        )
    }

    if (showSettings) SettingsDialog(
        dav, onDismiss = { showSettings = false; refresh() }, themeMode, onTheme, onImport,
        annotationStore = annotationStore, onMsg = { msg = it }
    )
    if (exportDialog) ExportDialog(diaries, onDismiss = { exportDialog = false }, onMsg = { msg = it })
    colorTarget?.let { target ->
        val start = remember(target.uuid) {
            val c = runCatching { android.graphics.Color.parseColor(target.color) }.getOrElse { 0xFFF8F8F8.toInt() }
            Color(c)
        }
        CardColorDialog(target.color, p, onDismiss = { colorTarget = null }) { argb ->
            setColor(target, argb); colorTarget = null
        }
    }
}

/** 月份分组头 */
@Composable
fun MonthHeader(label: String, count: Int) {
    val p = palette()
    Row(
        Modifier.fillMaxWidth().background(p.bg).padding(start = GUTTER, end = GUTTER, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(p.primary))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.sp, fontFamily = Fonts.cn, color = p.textDark, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(1.dp).background(p.divider))
        Spacer(Modifier.width(8.dp))
        Text("$count 篇", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub)
    }
}

/** 空状态 */
@Composable
fun EmptyState(query: String, onWrite: () -> Unit) {
    val p = palette()
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.size(84.dp).clip(RoundedCornerShape(42.dp)).background(p.primarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Edit, null, tint = p.primary, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(if (query.isBlank()) "写下第一篇日记吧" else "没有找到相关日记",
            fontSize = 15.sp, fontFamily = Fonts.cn, color = p.text, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(if (query.isBlank()) "记录此刻，之后每一篇都会留在这里" else "换个关键词试试",
            fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
        if (query.isBlank()) {
            Spacer(Modifier.height(22.dp))
            Button(onClick = onWrite, colors = ButtonDefaults.buttonColors(
                containerColor = p.primary, contentColor = p.onPrimary),
                shape = RoundedCornerShape(20.dp)) {
                Text("开始写", fontFamily = Fonts.cn, fontSize = 13.sp)
            }
        }
    }
}

/** 卡片底色选择：预设色板 + 自定义 RGB 滑块 */
@Composable
fun CardColorDialog(current: String, p: Palette, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val presets = listOf(
        "#F8F8F8", "#FFF3E0", "#FFEBEE", "#E8F5E9", "#E3F2FD",
        "#F3E5F5", "#FFFDE7", "#E0F2F1", "#FCE4EC", "#EDE7F6",
        "#FBE9E7", "#E8EAF6", "#F1F8E9", "#FFF8E1", "#E1F5FE",
    )
    val startRgb = remember(current) {
        val v = runCatching { android.graphics.Color.parseColor(if (current == Diary.PIN_COLOR) "#F8F8F8" else current) }
            .getOrElse { 0xFFF8F8F8.toInt() }
        Triple((v shr 16) and 255, (v shr 8) and 255, v and 255)
    }
    var r by remember { mutableStateOf(startRgb.first.toFloat()) }
    var g by remember { mutableStateOf(startRgb.second.toFloat()) }
    var b by remember { mutableStateOf(startRgb.third.toFloat()) }
    val cur = Color(android.graphics.Color.rgb(r.toInt(), g.toInt(), b.toInt()))

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        title = { Text("卡片底色", fontFamily = Fonts.cn, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(cur))
                // 预设色板
                val rows = presets.chunked(5)
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { hex ->
                            val c = Color(android.graphics.Color.parseColor(hex))
                            Box(
                                Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(8.dp)).background(c)
                                    .border(1.dp, p.divider, RoundedCornerShape(8.dp))
                                    .clickable { onPick(android.graphics.Color.parseColor(hex)) }
                            )
                        }
                    }
                }
                Text("自定义", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
                listOf("R" to r, "G" to g, "B" to b).forEachIndexed { i, (label, value) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, fontSize = 11.sp, fontFamily = Fonts.num, color = p.sub,
                            modifier = Modifier.width(16.dp))
                        Slider(
                            value = value, onValueChange = {
                                when (i) { 0 -> r = it; 1 -> g = it; else -> b = it }
                            },
                            valueRange = 0f..255f, modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(thumbColor = cur, activeTrackColor = cur)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(android.graphics.Color.rgb(r.toInt(), g.toInt(), b.toInt())) }) {
                Text("使用这个颜色", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.primaryDark)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.sub) }
        }
    )
}

/** 原版 vh_diary.xml 复刻：左侧 70dp 日期列 + 右侧圆角卡片，加时间轴细线 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DiaryRow(
    d: Diary, onClick: () -> Unit, pinnedFlag: Boolean = false,
    onPin: () -> Unit = {}, onEdit: () -> Unit = {}, onShare: () -> Unit = {},
    onCopy: () -> Unit = {}, onColor: () -> Unit = {}, onDelete: () -> Unit = {},
) {
    val p = palette()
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
                drawLine(p.divider, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawCircle(p.primary, 3.dp.toPx(), Offset(x, 26.dp.toPx()))
            }
            .combinedClickable(onClick = { onClick() }, onLongClick = { menu = true })
            .padding(bottom = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            Modifier.width(70.dp).padding(top = 12.dp, end = 20.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(day, fontSize = 24.sp, fontFamily = Fonts.day, color = p.textDark, lineHeight = 26.sp)
            Text("$mon/$week", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub,
                modifier = Modifier.padding(top = 2.dp))
        }
        val cardColor = if (d.color.isNotBlank() && d.color != Diary.PIN_COLOR && d.color != "#F8F8F8") {
            runCatching { Color(android.graphics.Color.parseColor(d.color)) }.getOrNull()
        } else null
        Surface(
            modifier = Modifier.weight(1f).padding(end = GUTTER),
            shape = RoundedCornerShape(CARD_RADIUS),
            color = cardColor ?: p.card,
            shadowElevation = 2.dp,
            tonalElevation = 0.dp
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .border(1.dp, p.divider, RoundedCornerShape(CARD_RADIUS))
                    .padding(horizontal = 15.dp, vertical = 14.dp)
            ) {
                if (pinnedFlag) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)) {
                        Icon(Icons.Default.VerticalAlignTop, null, tint = p.primary,
                            modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("置顶", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.primaryDark)
                    }
                }
                if (d.tag.isNotBlank() && !d.isPinned) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)) {
                        Box(Modifier.width(3.dp).height(12.dp).clip(RoundedCornerShape(2.dp)).background(p.primary))
                        Spacer(Modifier.width(6.dp))
                        Text(d.tag, fontSize = 12.sp, fontFamily = Fonts.cn,
                            color = p.primaryDark, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    d.content.ifBlank { "（无内容）" },
                    fontSize = 15.sp, fontFamily = Fonts.cn, color = p.text,
                    lineHeight = 24.sp, maxLines = 6, overflow = TextOverflow.Ellipsis
                )
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, null, tint = p.sub, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(hm, fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub)
                    if (imgCount > 0) {
                        Spacer(Modifier.width(12.dp))
                        Icon(Icons.Default.Image, null, tint = p.sub, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("$imgCount 张", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub)
                    }
                    Spacer(Modifier.weight(1f))
                    if (d.address.isNotBlank()) {
                        Icon(Icons.Default.LocationOn, null, tint = p.sub, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(d.address.take(10), fontSize = 10.sp,
                            fontFamily = Fonts.cn, color = p.sub, maxLines = 1)
                    }
                }
            }
        }
    }
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        DropdownMenuItem(
            text = { Text(if (pinnedFlag) "取消置顶" else "置顶", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.VerticalAlignTop, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
            onClick = { menu = false; onPin() }
        )
        DropdownMenuItem(
            text = { Text("编辑", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Edit, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
            onClick = { menu = false; onEdit() }
        )
        DropdownMenuItem(
            text = { Text("分享", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Share, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
            onClick = { menu = false; onShare() }
        )
        DropdownMenuItem(
            text = { Text("复制文字", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
            onClick = { menu = false; onCopy() }
        )
        DropdownMenuItem(
            text = { Text("卡片底色", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Palette, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
            onClick = { menu = false; onColor() }
        )
        DropdownMenuItem(
            text = { Text("删除", fontFamily = Fonts.cn, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = p.danger, modifier = Modifier.size(18.dp)) },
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
fun CalendarScreen(
    diaries: List<Diary>, month: Calendar, onChange: (Calendar) -> Unit,
    onPickDay: (Long) -> Unit = {},
) {
    val p = palette()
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
        Surface(shape = RoundedCornerShape(CARD_RADIUS), color = p.card, shadowElevation = 2.dp) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onChange((month.clone() as Calendar).apply { add(Calendar.MONTH, -1) }) }) {
                        Icon(Icons.Default.ChevronLeft, "上月", tint = p.primary)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$y 年 ${mo + 1} 月", fontSize = 17.sp,
                            fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.text)
                        val monthCount = (1..maxDay).sumOf { marked["$y-$mo-$it"] ?: 0 }
                        Text("本月 $monthCount 篇", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub)
                    }
                    IconButton(onClick = { onChange((month.clone() as Calendar).apply { add(Calendar.MONTH, 1) }) }) {
                        Icon(Icons.Default.ChevronRight, "下月", tint = p.primary)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                        Text(it, Modifier.weight(1f), fontSize = 11.sp, fontFamily = Fonts.cn,
                            color = if (it == "六" || it == "日") p.primary else p.sub,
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
                                            .clickable { selected = cur; onPickDay(dayStartMs(y, mo, cur)) }
                                            .size(36.dp),
                                        verticalArrangement = Arrangement.Center) {
                                        Box(
                                            Modifier.size(32.dp).clip(RoundedCornerShape(16.dp))
                                                .background(
                                                    when {
                                                        isSel -> p.primary
                                                        isToday -> p.primarySoft
                                                        else -> Color.Transparent
                                                    }
                                                )
                                                .then(if (isToday && !isSel) Modifier.border(1.dp, p.primary, RoundedCornerShape(16.dp)) else Modifier),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("$cur", fontSize = 13.sp, fontFamily = Fonts.num,
                                                color = when {
                                                    isSel -> p.onPrimary
                                                    isToday -> p.primaryDark
                                                    else -> p.text
                                                })
                                        }
                                        if (cnt > 0 && !isSel) {
                                            Spacer(Modifier.height(2.dp))
                                            Box(Modifier.size(3.dp).clip(RoundedCornerShape(2.dp)).background(p.primary))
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
            Surface(shape = RoundedCornerShape(CARD_RADIUS), color = p.card, shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth().clickable {
                    selected?.let { onPickDay(dayStartMs(y, mo, it)) }
                }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp))
                        .background(if (selCnt > 0) p.primary else p.divider))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${mo + 1} 月 $selected 日", fontSize = 14.sp,
                            fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.text)
                        Text(if (selCnt > 0) "这一天写了 $selCnt 篇日记 · 点此查看" else "这一天没有记录",
                            fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = p.sub)
                }
            }
        }
        Text("共 ${diaries.size} 篇日记 · 圆点为有记录的日子，点任意一天可查看当天日记",
            fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub,
            modifier = Modifier.padding(top = 16.dp))
    }
}

/** 草稿文件：编辑页自动保存 / 恢复（filesDir/draft.json） */
object DraftStore {
    private fun file(ctx: android.content.Context) =
        java.io.File(ctx.filesDir, "draft.json")

    fun save(ctx: android.content.Context, initialId: String?, content: String, tag: String, images: List<String>) {
        val o = org.json.JSONObject().apply {
            put("initialId", initialId ?: "")
            put("content", content)
            put("tag", tag)
            put("images", images.joinToString("|"))
            put("ts", System.currentTimeMillis())
        }
        file(ctx).writeText(o.toString())
    }

    fun load(ctx: android.content.Context, initialId: String?): DraftData? {
        val f = file(ctx)
        if (!f.exists()) return null
        return runCatching {
            val o = org.json.JSONObject(f.readText())
            val d = DraftData(
                content = o.optString("content"),
                tag = o.optString("tag"),
                images = o.optString("images").split("|").filter { it.isNotBlank() },
                ts = o.optLong("ts")
            )
            if (o.optString("initialId") == (initialId ?: "")) d else null
        }.getOrNull()
    }

    fun clear(ctx: android.content.Context) {
        runCatching { file(ctx).delete() }
    }
}

data class DraftData(val content: String, val tag: String, val images: List<String>, val ts: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    initial: Diary?, dav: WebDavSync,
    onDismiss: () -> Unit,
    onSaved: (Diary, Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val p = palette()
    val draft = remember(initial?.uuid) { DraftStore.load(ctx, initial?.uuid) }
    // 有未保存草稿时优先恢复
    var text by remember { mutableStateOf(draft?.content ?: initial?.content ?: "") }
    var tag by remember { mutableStateOf(draft?.tag ?: (initial?.tag?.takeIf { it != Diary.PIN_TAG } ?: "")) }
    var images by remember { mutableStateOf(draft?.images ?: initial?.let { it.localImageNames.ifEmpty { it.remoteImageNames } } ?: emptyList()) }
    var originalImages by remember { mutableStateOf(initial?.let { it.localImageNames.ifEmpty { it.remoteImageNames } } ?: emptyList()) }
    var restored by remember { mutableStateOf(draft != null) }
    var autoSavedAt by remember { mutableStateOf<Long?>(null) }
    var showDiscard by remember { mutableStateOf(false) }
    var showBgPicker by remember { mutableStateOf(false) }
    val nowLabel = remember(initial) {
        SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
            .format(Date(initial?.createTime ?: System.currentTimeMillis()))
    }
    val hasBg = remember { Bg.name(ctx) != null && Bg.editEnabled(ctx) }
    val bgBmp = remember { if (hasBg) Bg.loadBitmap(ctx)?.asImageBitmap() else null }
    val alpha = remember { Bg.alpha(ctx) }

    // 定时自动保存（每 2 秒，内容有变化才写）
    LaunchedEffect(text, tag, images) {
        if (text.isBlank() && tag.isBlank() && images.isEmpty()) return@LaunchedEffect
        delay(1200)
        DraftStore.save(ctx, initial?.uuid, text, tag, images)
        autoSavedAt = System.currentTimeMillis()
    }

    fun discard() {
        DraftStore.clear(ctx); onDismiss()
    }

    fun save() {
        if (text.isBlank() && images.isEmpty()) return
        val now = System.currentTimeMillis()
        val base = initial ?: Diary(
            createTime = now, updateTime = now,
            device = ThemePrefs.deviceName()
        )
        // 图片字段：新加的用文件名写 images；旧条目原本是 URL 的，保留原 URL，
        // 新增的部分追加进 localImages，原版 App 仍能识别旧图。
        // 原始字段按顺序保留（images 原有值可能带 URL，不动它原来的写法）
        val origImages = initial?.images?.split("|")?.filter { it.isNotBlank() } ?: emptyList()
        val origLocal = initial?.localImages?.split("|")?.filter { it.isNotBlank() } ?: emptyList()
        fun origName(raw: String): String {
            val b = raw.substringAfterLast('/').substringBefore('?')
            return if (b.endsWith(".jpeg")) b else b.substringBeforeLast('.', b) + ".jpeg"
        }
        val origSet = (origImages + origLocal).map { origName(it) }.toSet()
        val keptRemote = origImages.filter { origName(it) in images }
        val keptLocal = origLocal.filter { origName(it) in images }
        val added = images.filter { it !in origSet }
        val newImages = (keptRemote + added).joinToString("|")
        val newLocal = (keptLocal + added).distinct().joinToString("|")
        onSaved(
            base.copy(
                content = text.trim(),
                tag = tag.trim(),
                images = newImages,
                localImages = newLocal,
                updateTime = now
            ),
            images.toSet() != originalImages.toSet()
        )
        DraftStore.clear(ctx)
    }

    BackHandler {
        if (text.isNotBlank() || tag.isNotBlank() || images.isNotEmpty()) showDiscard = true
        else discard()
    }
    Dialog(
        onDismissRequest = { /* 交给取消按钮处理，避免误触丢失 */ showDiscard = true },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Box(Modifier.fillMaxSize().background(p.bg)) {
            if (bgBmp != null) Image(
                bitmap = bgBmp, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
            )
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.background(Brush.horizontalGradient(listOf(p.primary, p.primaryDark)))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            if (text.isNotBlank() || tag.isNotBlank() || images.isNotEmpty()) showDiscard = true
                            else discard()
                        }) {
                            Text("取消", color = Color.White, fontFamily = Fonts.cn, fontSize = 14.sp)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (initial == null) "写日记" else "编辑", fontSize = 15.sp,
                                color = Color.White, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold)
                            Text(
                                nowLabel + if (restored) " · 已恢复草稿" else if (autoSavedAt != null) " · 已自动保存" else "",
                                fontSize = 10.sp, color = Color.White.copy(0.72f), fontFamily = Fonts.cn)
                        }
                        IconButton(onClick = { showBgPicker = true }) {
                            Icon(Icons.Default.Wallpaper, "背景图", tint = Color.White)
                        }
                        TextButton(onClick = { save() }) {
                            Text("保存", color = Color.White, fontFamily = Fonts.cn,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                // 正文 + 标签 + 图片放进半透明卡片，背景图可见
                Column(
                    Modifier.weight(1f).padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(CARD_RADIUS))
                        .background(p.card.copy(alpha = alpha))
                        .border(1.dp, p.divider.copy(alpha = alpha), RoundedCornerShape(CARD_RADIUS))
                        .padding(horizontal = 8.dp)
                ) {
                    BasicTextField(
                        value = tag, onValueChange = { tag = it }, singleLine = true,
                        textStyle = TextStyle(fontSize = 12.sp, color = p.primaryDark, fontFamily = Fonts.cn),
                        cursorBrush = SolidColor(p.primary),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            if (tag.isEmpty()) Text("＋ 加个标签（可选）", color = p.sub, fontSize = 12.sp, fontFamily = Fonts.cn)
                            inner()
                        }
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.divider.copy(alpha = alpha * 0.6f)))
                    Box(Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                        EditorImageStrip(
                            names = images,
                            onAdd = { images = images + it },
                            onRemove = { n -> images = images - n },
                            dav = dav
                        )
                    }
                    BasicTextField(
                        value = text, onValueChange = { text = it },
                        modifier = Modifier.fillMaxSize().padding(20.dp),
                        cursorBrush = SolidColor(p.primary),
                        textStyle = TextStyle(fontSize = 16.sp, lineHeight = 30.sp, color = p.text, fontFamily = Fonts.cn),
                        decorationBox = { inner ->
                            if (text.isEmpty()) Text("今天发生了什么…", color = p.sub, fontSize = 16.sp, fontFamily = Fonts.cn)
                            inner()
                        }
                    )
                }
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.BottomEnd) {
                    Surface(shape = RoundedCornerShape(14.dp), color = p.card.copy(alpha = 0.92f), shadowElevation = 2.dp) {
                        Text("${text.length} 字" + if (autoSavedAt != null) " · 草稿已存" else "",
                            fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
        }
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            containerColor = p.card,
            title = { Text("放弃这次编辑？", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text) },
            text = { Text("草稿已经自动保存，下次打开这篇仍可以恢复。", fontFamily = Fonts.cn, fontSize = 12.sp, color = p.sub) },
            confirmButton = {
                TextButton(onClick = { showDiscard = false; discard() }) {
                    Text("放弃", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) {
                    Text("继续编辑", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.primaryDark)
                }
            }
        )
    }

    if (showBgPicker) BgDialog(ctx, onDismiss = { showBgPicker = false })
}

/** 背景图选择 / 更换 / 清除 / 透明度（编辑页右上角入口，也能在设置里找到） */
@Composable
fun BgDialog(ctx: android.content.Context, onDismiss: () -> Unit) {
    val p = palette()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(Bg.name(ctx)) }
    var alpha by remember { mutableStateOf(Bg.alpha(ctx)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val n = withContext(Dispatchers.IO) { Bg.import(ctx, uri) }
            if (n != null) { Bg.set(ctx, n, alpha); name = n }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        title = { Text("背景图", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        name == null -> "还没设置，整页铺一张背景图，文字卡片半透明。"
                        Bg.editEnabled(ctx) && Bg.detailEnabled(ctx) -> "编辑页和详情页都铺底。"
                        Bg.editEnabled(ctx) -> "只在编辑页铺底。"
                        Bg.detailEnabled(ctx) -> "只在详情页铺底。"
                        else -> "背景图已设置，但两个页面都没打开。"
                    },
                    fontFamily = Fonts.cn, fontSize = 12.sp, color = p.sub
                )
                Text("卡片不透明度 ${(alpha * 100).toInt()}%", fontFamily = Fonts.cn, fontSize = 12.sp, color = p.text)
                Slider(value = alpha, onValueChange = { alpha = it; Bg.setAlpha(ctx, it) },
                    valueRange = 0.2f..1f, colors = SliderDefaults.colors(
                        thumbColor = p.primary, activeTrackColor = p.primary))
            }
        },
        confirmButton = {
            Row {
                if (name != null) TextButton(onClick = { Bg.clear(ctx); name = null }) {
                    Text("清除", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.danger)
                }
                TextButton(onClick = onDismiss) { Text("完成", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.primaryDark) }
            }
        },
        dismissButton = {
            TextButton(onClick = { picker.launch("image/*") }) {
                Text(if (name == null) "选择图片" else "更换", fontFamily = Fonts.cn, fontSize = 13.sp)
            }
        }
    )
}

@Composable
fun DetailScreen(
    d: Diary, dav: WebDavSync,
    onDismiss: () -> Unit, onEdit: (Diary) -> Unit,
    onDelete: (Diary) -> Unit = {},
    onShare: () -> Unit = {}, onCopy: () -> Unit = {},
    onColor: () -> Unit = {},
    onSyncStatus: (String) -> Unit = {},
    onRead: (Diary) -> Unit = {},
) {
    val ctx = LocalContext.current
    val p = palette()
    var confirmDel by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val cal = Calendar.getInstance().apply { timeInMillis = d.createTime }
    val full = SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(cal.time)
    val hasBg = remember { Bg.name(ctx) != null && Bg.detailEnabled(ctx) }
    val bgBmp = remember { if (hasBg) Bg.loadBitmap(ctx)?.asImageBitmap() else null }
    val alpha = remember { Bg.alpha(ctx) }
    val scope = rememberCoroutineScope()
    var cloudState by remember(d.uuid) { mutableStateOf<CloudState>(CloudState.Unknown) }

    // 进详情页时查图片同步状态（本地有、云端缺 => 提示可手动上传）
    LaunchedEffect(d.uuid, d.images) {
        if (dav.account.isEmpty() || d.allImageNames.isEmpty()) return@LaunchedEffect
        val missing = withContext(Dispatchers.IO) { runCatching { dav.missingLocalImages(d) }.getOrNull() }
        cloudState = if (missing == null) CloudState.Unknown
        else if (missing > 0) CloudState.Pending(missing) else CloudState.Uploaded
    }

    BackHandler { onDismiss() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(p.bg)) {
            if (bgBmp != null) Image(
                bitmap = bgBmp, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
            )
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.background(Brush.horizontalGradient(listOf(p.primary, p.primaryDark)))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White)
                        }
                        Text(full, Modifier.weight(1f), fontSize = 13.sp, color = Color.White, fontFamily = Fonts.cn)
                        IconButton(onClick = { onRead(d) }) { Icon(Icons.Default.MenuBook, "阅读", tint = Color.White) }
                        IconButton(onClick = onShare) { Icon(Icons.Default.Share, "分享", tint = Color.White) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "更多", tint = Color.White) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("编辑", fontFamily = Fonts.cn, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
                                    onClick = { menu = false; onEdit(d) }
                                )
                                DropdownMenuItem(
                                    text = { Text("阅读此篇", fontFamily = Fonts.cn, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Default.MenuBook, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
                                    onClick = { menu = false; onRead(d) }
                                )
                                DropdownMenuItem(
                                    text = { Text("复制文字", fontFamily = Fonts.cn, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
                                    onClick = { menu = false; onCopy() }
                                )
                                DropdownMenuItem(
                                    text = { Text("卡片底色", fontFamily = Fonts.cn, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Default.Palette, null, tint = p.primary, modifier = Modifier.size(18.dp)) },
                                    onClick = { menu = false; onColor() }
                                )
                                DropdownMenuItem(
                                    text = { Text("删除", fontFamily = Fonts.cn, fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = p.danger, modifier = Modifier.size(18.dp)) },
                                    onClick = { menu = false; confirmDel = true }
                                )
                            }
                        }
                        IconButton(onClick = { confirmDel = true }) {
                            Icon(Icons.Default.DeleteOutline, "删除", tint = Color.White)
                        }
                    }
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    val detailColor = if (d.color.isNotBlank() && d.color != Diary.PIN_COLOR && d.color != "#F8F8F8")
                        runCatching { Color(android.graphics.Color.parseColor(d.color)) }.getOrNull()
                    else null
                    Surface(shape = RoundedCornerShape(CARD_RADIUS),
                        color = (detailColor ?: p.card).copy(alpha = if (bgBmp != null) alpha else 1f),
                        shadowElevation = 2.dp) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp)) {
                            if (d.tag.isNotBlank() && !d.isPinned) {
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(bottom = 12.dp)) {
                                    Box(Modifier.width(3.dp).height(13.dp).clip(RoundedCornerShape(2.dp)).background(p.primary))
                                    Spacer(Modifier.width(7.dp))
                                    Text(d.tag, fontSize = 12.sp, fontFamily = Fonts.cn,
                                        color = p.primaryDark, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(d.content, fontSize = 16.sp, lineHeight = 30.sp,
                                fontFamily = Fonts.cn, color = p.text)
                            if (d.images.isNotBlank()) {
                                Spacer(Modifier.height(16.dp))
                                ImagesSection(d, dav)
                            }
                            Spacer(Modifier.height(16.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(p.divider.copy(alpha = 0.7f)))
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("${d.content.length} 字", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub)
                                if (d.address.isNotBlank()) {
                                    Icon(Icons.Default.LocationOn, null, tint = p.sub, modifier = Modifier.size(12.dp))
                                    Text(d.address, fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub)
                                }
                                if (d.weather.isNotBlank()) {
                                    Text("${d.weather} ${d.temperature}".trim(), fontSize = 10.sp,
                                        fontFamily = Fonts.cn, color = p.sub)
                                }
                            }
                        }
                    }
                    // 图片同步状态条
                    val cs = cloudState
                    if (cs != CloudState.Unknown) {
                        Spacer(Modifier.height(10.dp))
                        Surface(shape = RoundedCornerShape(12.dp), color = p.primarySoft) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (cs == CloudState.Uploaded) Icons.Default.CloudDone else Icons.Default.CloudUpload,
                                    null, tint = p.primaryDark, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    when (cs) {
                                        is CloudState.Pending -> "有 ${cs.count} 张图片还没上传到云端"
                                        else -> "图片已在云端"
                                    },
                                    Modifier.weight(1f), fontSize = 11.sp, fontFamily = Fonts.cn,
                                    color = if (d.isPinned) p.textDark else p.text
                                )
                                if (cs is CloudState.Pending) {
                                    var working by remember { mutableStateOf(false) }
                                    TextButton(onClick = {
                                        working = true
                                        scope.launch {
                                            val n = withContext(Dispatchers.IO) {
                                                runCatching { dav.uploadMissing(listOf(d), force = false) }.getOrDefault(0)
                                            }
                                            working = false
                                            cloudState = if (n > 0) CloudState.Uploaded else CloudState.Pending(cs.count)
                                            onSyncStatus(if (n > 0) "已上传 $n 张图片" else "已是最新")
                                        }
                                    }, enabled = !working) {
                                        if (working) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp, color = p.primaryDark)
                                        else Text("立即上传", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.primaryDark)
                                    }
                                }
                            }
                        }
                    }
                    if (d.device.isNotBlank()) {
                        Text("来自 ${d.device}", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub,
                            modifier = Modifier.padding(top = 12.dp, start = 4.dp))
                    }
                    Spacer(Modifier.height(40.dp))
                }
            }
        }
    }
    if (confirmDel) {
        Dialog(onDismissRequest = { confirmDel = false }) {
            Surface(shape = RoundedCornerShape(18.dp), color = p.card, shadowElevation = 6.dp) {
                Column(Modifier.padding(22.dp)) {
                    Text("删除这篇日记？", fontFamily = Fonts.cn, fontSize = 16.sp,
                        fontWeight = FontWeight.Bold, color = p.text)
                    Spacer(Modifier.height(8.dp))
                    Text("删除后本地移除，并在多端同步时一并删除（软删除标记）。", fontFamily = Fonts.cn,
                        fontSize = 12.sp, color = p.sub, lineHeight = 18.sp)
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { confirmDel = false },
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text("取消", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.text) }
                        Button(
                            onClick = { confirmDel = false; onDelete(d) },
                            colors = ButtonDefaults.buttonColors(containerColor = p.danger),
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text("删除", fontFamily = Fonts.cn, fontSize = 13.sp) }
                    }
                }
            }
        }
    }
}

sealed interface CloudState {
    data object Unknown : CloudState
    data object Uploaded : CloudState
    data class Pending(val count: Int) : CloudState
}

@Composable
fun ImagesSection(d: Diary, dav: WebDavSync) {
    val ctx = LocalContext.current
    val p = palette()
    val remote = d.remoteImageNames
    val remoteUrls = remember(d.images) {
        d.images.split("|").filter { it.startsWith("http") }.associateBy { it.substringAfterLast('/') }
    }
    var items by remember(d.uuid, d.images) { mutableStateOf<List<Pair<String, android.graphics.Bitmap>>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(d.uuid, d.images, remote) {
        loading = true; err = null
        val out = withContext(Dispatchers.IO) {
            val list = mutableListOf<Pair<String, android.graphics.Bitmap>>()
            val names = d.allImageNames
            names.forEach { n ->
                val local = ImageStore.localFile(ctx, n)
                var f: java.io.File? = if (local.exists() && local.length() > 0) local else dav.downloadImage(n)
                if (f == null) {
                    // 原版远程 URL（不在 /diary/ 下，例如云存储直链）
                    val url = remoteUrls[n] ?: return@forEach
                    val out = java.io.File(ImageStore.dir(ctx), n)
                    val ok = runCatching {
                        val req = okhttp3.Request.Builder().url(url).get().build()
                        okhttp3.OkHttpClient().newCall(req).execute().use { r ->
                            if (!r.isSuccessful) false
                            else { out.writeBytes(r.body?.bytes() ?: ByteArray(0)); true }
                        }
                    }.getOrDefault(false)
                    if (ok) f = out
                }
                if (f == null) { err = "下载失败：$n"; return@forEach }
                val bmp = dav.decodeFile(f, 1400)
                    ?: runCatching { android.graphics.BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
                if (bmp == null) { err = "解码失败：$n" } else list.add(n to bmp)
            }
            list
        }
        items = out
        loading = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEachIndexed { i, (name, bmp) ->
            Column {
                Image(
                    bitmap = bmp.asImageBitmap(), contentDescription = null,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.FillWidth
                )
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp)) {
                    val local = ImageStore.localFile(ctx, name)
                    Icon(
                        if (local.exists() && local.length() > 0) Icons.Default.CloudDone else Icons.Default.CloudDownload,
                        null, tint = p.sub, modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(name.take(36), fontSize = 9.sp, fontFamily = Fonts.cn, color = p.sub)
                    Spacer(Modifier.weight(1f))
                    Text("${i + 1}/${remote.size}", fontSize = 9.sp, fontFamily = Fonts.cn, color = p.sub)
                }
            }
        }
        if (items.isEmpty() && d.allImageNames.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (loading) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = p.primary)
                Spacer(Modifier.width(8.dp))
                Text(err ?: "图片加载中…", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
            }
        }
        if (d.allImageNames.isNotEmpty()) {
            Text("${d.allImageNames.size} 张图片", fontSize = 9.sp, fontFamily = Fonts.cn, color = p.sub)
        }
    }
}

/** 统计时间范围 */
enum class StatRange(val label: String) {
    ALL("全部"), YEAR("近一年"), HALF("近半年"), QUARTER("近三月");
}

/** 统计页：时间范围筛选 + 总览数字 + 每月柱状 + 记录天数 */
@Composable
fun StatsScreen(diaries: List<Diary>) {
    val p = palette()
    var range by remember { mutableStateOf(StatRange.ALL) }
    val filtered = remember(diaries, range) {
        if (range == StatRange.ALL) diaries
        else {
            val now = Calendar.getInstance()
            val from = when (range) {
                StatRange.YEAR -> (now.clone() as Calendar).apply { add(Calendar.MONTH, -11); set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0) }.timeInMillis
                StatRange.HALF -> (now.clone() as Calendar).apply { add(Calendar.MONTH, -5); set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0) }.timeInMillis
                else -> (now.clone() as Calendar).apply { add(Calendar.MONTH, -2); set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0) }.timeInMillis
            }
            diaries.filter { it.createTime >= from }
        }
    }
    if (diaries.isEmpty()) {
        EmptyState("") {}; return
    }
    val total = filtered.size
    val totalChars = filtered.sumOf { it.content.length }
    val totalImgs = filtered.sumOf { it.imageNames.size }
    val days = filtered.map {
        val c = Calendar.getInstance().apply { timeInMillis = it.createTime }
        "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}-${c.get(Calendar.DAY_OF_MONTH)}"
    }.distinct().size
    val daySet = filtered.map {
        val c = Calendar.getInstance().apply { timeInMillis = it.createTime }
        val k = Calendar.getInstance().apply { set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        k.timeInMillis
    }.toSet()
    var streak = 0
    val cur = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    if (!daySet.contains(cur.timeInMillis)) cur.add(Calendar.DAY_OF_MONTH, -1)
    while (daySet.contains(cur.timeInMillis)) { streak++; cur.add(Calendar.DAY_OF_MONTH, -1) }

    // 每月篇数：按所选范围生成月份轴
    val now = Calendar.getInstance()
    val months = when (range) {
        StatRange.ALL -> {
            val earliest = filtered.minOfOrNull { it.createTime } ?: now.timeInMillis
            val e = Calendar.getInstance().apply { timeInMillis = earliest }
            val start = Calendar.getInstance().apply {
                clear(); set(e.get(Calendar.YEAR), e.get(Calendar.MONTH), 1)
            }
            val list = mutableListOf<Calendar>()
            val c = start.clone() as Calendar
            while (c.timeInMillis <= now.timeInMillis && list.size < 24) {
                list.add(c.clone() as Calendar); c.add(Calendar.MONTH, 1)
            }
            if (list.isEmpty()) list.add(now.clone() as Calendar)
            list
        }
        StatRange.YEAR -> (0 until 12).map { (now.clone() as Calendar).apply { add(Calendar.MONTH, -it) } }.reversed()
        StatRange.HALF -> (0 until 6).map { (now.clone() as Calendar).apply { add(Calendar.MONTH, -it) } }.reversed()
        StatRange.QUARTER -> (0 until 3).map { (now.clone() as Calendar).apply { add(Calendar.MONTH, -it) } }.reversed()
    }
    val counts = months.map { m ->
        val y = m.get(Calendar.YEAR); val mo = m.get(Calendar.MONTH)
        filtered.count {
            val c = Calendar.getInstance().apply { timeInMillis = it.createTime }
            c.get(Calendar.YEAR) == y && c.get(Calendar.MONTH) == mo
        }
    }
    val maxCount = (counts.maxOrNull() ?: 1).coerceAtLeast(1)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        // 时间范围选择
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            StatRange.values().forEach { r ->
                val sel = r == range
                Surface(shape = RoundedCornerShape(10.dp),
                    color = if (sel) p.primary else p.card,
                    shadowElevation = if (sel) 0.dp else 1.dp,
                    modifier = Modifier.weight(1f).clickable { range = r }) {
                    Text(r.label, Modifier.padding(vertical = 8.dp), textAlign = TextAlign.Center,
                        fontSize = 11.sp, fontFamily = Fonts.cn,
                        color = if (sel) p.onPrimary else p.text, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        // 概览卡
        Surface(shape = RoundedCornerShape(CARD_RADIUS), color = p.card, shadowElevation = 2.dp) {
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
        Surface(shape = RoundedCornerShape(CARD_RADIUS), color = p.card, shadowElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp)) {
                StatCell(fmtNum(totalChars), "总字数", Modifier.weight(1f))
                VerticalDivider()
                StatCell("$totalImgs", "张图片", Modifier.weight(1f))
                VerticalDivider()
                StatCell(fmtNum(if (total > 0) totalChars / total else 0), "篇均字数", Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))
        // 每月柱状
        if (filtered.isEmpty()) {
            Surface(shape = RoundedCornerShape(CARD_RADIUS), color = p.card, shadowElevation = 2.dp) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("这个时间范围内没有日记", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
                }
            }
        } else {
            Surface(shape = RoundedCornerShape(CARD_RADIUS), color = p.card, shadowElevation = 2.dp) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        when (range) {
                            StatRange.ALL -> "共 ${months.size} 个月"
                            StatRange.YEAR -> "近 12 个月"
                            StatRange.HALF -> "近 6 个月"
                            StatRange.QUARTER -> "近 3 个月"
                        },
                        fontSize = 13.sp, fontFamily = Fonts.cn,
                        fontWeight = FontWeight.Bold, color = p.text)
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth().height(120.dp), verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(if (months.size > 12) 4.dp else 8.dp)) {
                        months.forEachIndexed { i, _ ->
                            val h = if (maxCount == 0) 0f else (counts[i].toFloat() / maxCount)
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom) {
                                if (counts[i] > 0 && months.size <= 12) Text("${counts[i]}", fontSize = 9.sp,
                                    fontFamily = Fonts.num, color = p.primaryDark,
                                    modifier = Modifier.padding(bottom = 4.dp))
                                Box(
                                    Modifier.fillMaxWidth().fillMaxHeight(if (h < 0.04f) 0.04f else h)
                                        .clip(RoundedCornerShape(if (months.size > 12) 3.dp else 6.dp))
                                        .background(
                                            if (counts[i] > 0) Brush.verticalGradient(listOf(p.primary, p.primaryDark))
                                            else SolidColor(p.divider)
                                        )
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (months.size > 12) 4.dp else 8.dp)) {
                        months.forEachIndexed { i, m ->
                            Text(
                                if (months.size > 12 && i % 2 == 1) "" else "${m.get(Calendar.MONTH) + 1}月",
                                Modifier.weight(1f), fontSize = 9.sp, fontFamily = Fonts.cn, color = p.sub,
                                textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            val bestIdx = counts.indices.maxByOrNull { counts[it] }
            if (bestIdx != null && counts[bestIdx] > 0) {
                Surface(shape = RoundedCornerShape(CARD_RADIUS), color = p.primarySoft) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.EmojiEvents, null, tint = p.primaryDark, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("这段时间最勤的是 ${months[bestIdx].get(Calendar.MONTH) + 1} 月",
                                fontSize = 13.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.text)
                            Text("写了 ${counts[bestIdx]} 篇", fontSize = 11.sp, fontFamily = Fonts.cn,
                                color = p.sub, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    val p = palette()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 22.sp, fontFamily = Fonts.num, color = p.primaryDark,
            fontWeight = FontWeight.Bold)
        Text(label, fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub,
            modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun VerticalDivider() {
    Box(Modifier.width(1.dp).height(28.dp).background(palette().divider))
}

fun fmtNum(n: Int): String = when {
    n >= 10000 -> String.format("%.1f万", n / 10000f)
    n >= 1000 -> String.format("%,d", n)
    else -> "$n"
}

// ── 置顶持久化（旧版 SharedPreferences，首次启动迁移到 diary.json 的 color 字段） ──
fun loadPinned(ctx: android.content.Context): Set<String> =
    ctx.getSharedPreferences("pinned", android.content.Context.MODE_PRIVATE)
        .getStringSet("uuids", emptySet())?.toSet() ?: emptySet()

fun savePinned(ctx: android.content.Context, set: Set<String>) {
    ctx.getSharedPreferences("pinned", android.content.Context.MODE_PRIVATE)
        .edit().putStringSet("uuids", set).apply()
}

/** 导出 / 分享对话框：全部、单选日期范围、格式 md / json / csv */
@Composable
fun ExportDialog(diaries: List<Diary>, onDismiss: () -> Unit, onMsg: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = palette()
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
    var from by remember { mutableStateOf(fmt.format(Date((diaries.minOfOrNull { it.createTime } ?: System.currentTimeMillis())))) }
    var to by remember { mutableStateOf(fmt.format(Date(System.currentTimeMillis()))) }
    var useRange by remember { mutableStateOf(false) }
    var rangeInvalid by remember { mutableStateOf(false) }

    fun getList(): List<Diary> {
        if (!useRange) return diaries
        val f = runCatching { fmt.parse(from) }.getOrNull()
        val t = runCatching { fmt.parse(to) }.getOrNull()
        if (f == null || t == null) { rangeInvalid = true; return emptyList() }
        val end = t.time + 24L * 3600 * 1000
        if (f.time > t.time) { rangeInvalid = true; return emptyList() }
        rangeInvalid = false
        return Share.inRange(diaries, f.time, end)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        title = { Text("导出 / 分享", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(useRange, { useRange = it })
                    Text("按日期范围（含起止日）", fontFamily = Fonts.cn, fontSize = 12.sp, color = p.text)
                }
                if (useRange) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(from, { from = it }, label = { Text("起 yyyy-MM-dd", fontSize = 10.sp, fontFamily = Fonts.cn) },
                            singleLine = true, modifier = Modifier.weight(1f),
                            textStyle = TextStyle(fontSize = 12.sp, fontFamily = Fonts.cn),
                            shape = RoundedCornerShape(10.dp))
                        OutlinedTextField(to, { to = it }, label = { Text("止 yyyy-MM-dd", fontSize = 10.sp, fontFamily = Fonts.cn) },
                            singleLine = true, modifier = Modifier.weight(1f),
                            textStyle = TextStyle(fontSize = 12.sp, fontFamily = Fonts.cn),
                            shape = RoundedCornerShape(10.dp))
                    }
                }
                if (rangeInvalid) Text("日期格式不对或起始晚于结束", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.danger)
                Text("选一种格式导出：", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
                listOf("Markdown 文本" to "md", "JSON（一本日记兼容）" to "json", "CSV 表格" to "csv").forEach { (label, kind) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val list = getList()
                                if (list.isEmpty() && useRange) { onMsg("所选范围没有日记"); return@OutlinedButton }
                                val name = "diary_${fmt.format(Date())}.$kind"
                                val text = when (kind) {
                                    "json" -> Share.json(list)
                                    "csv" -> Share.csv(list)
                                    else -> Share.many(list)
                                }
                                runCatching { Share.shareFile(ctx, name, text) }
                                    .onFailure { onMsg("导出失败：${it.message}") }
                                onMsg("已生成 $name（${list.size} 篇）")
                            },
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)
                        ) { Text("导出 $label", fontFamily = Fonts.cn, fontSize = 11.sp, maxLines = 1) }
                        OutlinedButton(
                            onClick = {
                                val list = getList()
                                if (list.isEmpty() && useRange) { onMsg("所选范围没有日记"); return@OutlinedButton }
                                val text = Share.many(list)
                                if (kind == "json") Share.shareText(ctx, "diary.json", Share.json(list))
                                else if (kind == "csv") Share.shareText(ctx, "diary.csv", Share.csv(list))
                                else Share.shareWithImages(ctx, "我的日记", text, list)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)
                        ) { Text("纯文本分享", fontFamily = Fonts.cn, fontSize = 11.sp, maxLines = 1) }
                    }
                }
                Text("导出用系统分享面板发送；JSON 结构与 diary.json 一致，可直接导入「一本日记」或其他设备。",
                    fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub, lineHeight = 15.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.primaryDark) }
        }
    )
}
