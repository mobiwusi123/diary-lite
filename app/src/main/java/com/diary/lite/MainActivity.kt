package com.diary.lite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var mode by remember { mutableStateOf(ThemePrefs.get(this)) }
            var accent by remember { mutableStateOf(ThemePrefs.accent(this)) }
            DiaryTheme(mode, accent) {
                AppRoot(
                    themeMode = mode,
                    accent = accent,
                    onTheme = { ThemePrefs.set(this, it); mode = it },
                    onAccent = { ThemePrefs.setAccent(this, it); accent = it },
                )
            }
        }
    }
}

/** 底部四个主区 */
enum class Tab(val label: String, val icon: ImageVector) {
    TIMELINE("日记", Icons.Default.MenuBook),
    CALENDAR("日历", Icons.Default.CalendarMonth),
    STATS("统计", Icons.Default.Insights),
    SHELF("书架", Icons.Default.Bookmarks),
}

@Composable
fun AppRoot(
    themeMode: ThemeMode,
    accent: Accent,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { AppState.create(ctx, scope) }
    val p = palette()
    val wide = LocalConfiguration.current.screenWidthDp >= 840

    var tab by remember { mutableStateOf(Tab.TIMELINE) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(TimelineFilter.ALL) }
    var selectedUuid by remember { mutableStateOf<String?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Diary?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var showReader by remember { mutableStateOf(false) }
    var readerUuid by remember { mutableStateOf<String?>(null) }
    var readerBook by remember { mutableStateOf<Book?>(null) }
    var colorTarget by remember { mutableStateOf<Diary?>(null) }

    // 旧版把置顶 uuid 存在 SharedPreferences 里，首次启动迁到日记的 color 字段
    LaunchedEffect(Unit) {
        val legacy = loadPinned(ctx)
        if (legacy.isNotEmpty()) {
            val all = state.store.loadAll().map {
                if (legacy.contains(it.uuid) && !it.isPinned) it.withPinned(true) else it
            }
            state.store.save(all)
            savePinned(ctx, emptySet())
        }
        state.refresh()
        runCatching { BookStore(ctx).ensureMetadata() }
        if (state.hasAccount) state.sync(silent = true)
    }
    // 后台每 60 秒静默同步一次
    LaunchedEffect(state.hasAccount) {
        while (state.hasAccount) {
            delay(60_000)
            state.sync(silent = true)
        }
    }

    // 从原生阅读器回来：刷新标注汇总，并把刚划的线推到云端
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = object : androidx.lifecycle.LifecycleEventObserver {
            override fun onStateChanged(source: androidx.lifecycle.LifecycleOwner, event: androidx.lifecycle.Lifecycle.Event) {
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    state.bumpAnnotations()
                    state.syncMarksQuiet()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val selected = selectedUuid?.let { state.find(it) }
    val notify: (String, Tone) -> Unit = { t, tone -> state.notify(t, tone) }

    fun openDetail(d: Diary) {
        if (wide) selectedUuid = d.uuid else selectedUuid = d.uuid
    }

    fun openEditor(d: Diary?) {
        editing = d
        showEditor = true
    }

    // 系统返回键：先关浮层，再回到时间线
    BackHandler(enabled = showEditor || showSettings || showExport || showNotes || showReader || (!wide && selected != null)) {
        when {
            showEditor -> showEditor = false
            showSettings -> showSettings = false
            showExport -> showExport = false
            showNotes -> showNotes = false
            showReader -> showReader = false
            !wide && selected != null -> selectedUuid = null
            else -> Unit
        }
    }

    Scaffold(
        containerColor = p.bg,
        bottomBar = {
            if (!wide && !showSettings) {
                // 悬浮胶囊底栏：卡片色 + 大圆角 + 柔和阴影，选中态是 primarySoft 药丸指示器
                Surface(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    shape = RoundedCornerShape(30.dp),
                    color = p.card,
                    border = BorderStroke(1.dp, p.border),
                    shadowElevation = 12.dp,
                ) {
                    NavigationBar(
                        modifier = Modifier.height(76.dp),
                        containerColor = p.card,
                        tonalElevation = 0.dp,
                    ) {
                        Tab.entries.forEach { t ->
                            val selected = tab == t
                            NavigationBarItem(
                                selected = selected,
                                onClick = { tab = t },
                                icon = { Icon(t.icon, t.label, modifier = Modifier.size(24.dp)) },
                                label = {
                                    Text(
                                        t.label,
                                        fontFamily = Fonts.cn,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = p.decoAccent,
                                    selectedTextColor = p.primary,
                                    indicatorColor = p.decoAccentSoft,
                                    unselectedIconColor = p.sub,
                                    unselectedTextColor = p.sub,
                                ),
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.TIMELINE && !showSettings) {
                // 强调色胶囊：小龙探头 + 粗字，底色随强调色走
                FloatingActionButton(
                    onClick = { openEditor(null) },
                    containerColor = p.primary,
                    contentColor = p.onPrimary,
                    shape = RoundedCornerShape(999.dp),
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 10.dp,
                        pressedElevation = 14.dp,
                    ),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MascotArt(Mascot.DRAGON, size = 44.dp, bob = false)
                        Spacer(Modifier.width(8.dp))
                        Text("写日记", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
    ) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
            if (wide) {
                NavigationRail(containerColor = p.card) {
                    Spacer(Modifier.height(8.dp))
                    Tab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, t.label, modifier = Modifier.size(24.dp)) },
                            label = {
                                Text(
                                    t.label,
                                    fontFamily = Fonts.cn,
                                    fontSize = 12.sp,
                                    fontWeight = if (tab == t) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = p.decoAccent,
                                selectedTextColor = p.primary,
                                indicatorColor = p.decoAccentSoft,
                                unselectedIconColor = p.sub,
                                unselectedTextColor = p.sub,
                            ),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    SoftIconButton(onClick = { state.sync() }) {
                        if (state.syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.primary)
                        else Icon(Icons.Default.Sync, "同步", tint = p.decoAccent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    SoftIconButton(onClick = { showNotes = true }) {
                        Icon(Icons.Default.Bookmarks, "阅读标注", tint = p.decoAccent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    SoftIconButton(onClick = { showExport = true }) {
                        Icon(Icons.Default.FileDownload, "导出", tint = p.decoAccent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    SoftIconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, "设置", tint = p.decoAccent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (showSettings) {
                    SettingsScreen(
                        dav = state.dav,
                        themeMode = themeMode,
                        onTheme = onTheme,
                        accent = accent,
                        onAccent = onAccent,
                        annotationStore = state.annotationStore,
                        onImport = { state.importJson(it) },
                        onNotice = notify,
                        onBack = { showSettings = false; state.refresh() },
                        versionName = "2.10",
                    )
                } else when (tab) {
                    Tab.TIMELINE -> {
                        Row(Modifier.fillMaxSize()) {
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                HomeBar(
                                    count = state.diaries.size,
                                    wide = wide,
                                    syncing = state.syncing,
                                    onSync = { state.sync() },
                                    onNotes = { showNotes = true },
                                    onExport = { showExport = true },
                                    onSettings = { showSettings = true },
                                )
                                TimelinePane(
                                    diaries = state.diaries,
                                    query = query,
                                    onQuery = { query = it },
                                    filter = filter,
                                    onFilter = { filter = it },
                                    selectedUuid = if (wide) selectedUuid else null,
                                    onSelect = { openDetail(it) },
                                    onEdit = { openEditor(it) },
                                    onPin = { state.togglePin(it) },
                                    onShare = { Share.shareText(ctx, "分享日记", Share.one(it)) },
                                    onCopy = { Share.copyText(ctx, Share.one(it)); notify("已复制到剪贴板", Tone.GOOD) },
                                    onColor = { colorTarget = it },
                                    onDelete = { state.delete(it) },
                                    onWrite = { openEditor(null) },
                                )
                            }
                            if (wide) {
                                Box(
                                    Modifier.width(1.dp).fillMaxHeight().background(p.divider)
                                )
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    val d = selected
                                    if (d == null) {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            EmptyState(
                                                icon = Icons.Default.MenuBook,
                                                title = "奶龙挑一篇看看",
                                                subtitle = "左边点一下日记，详情会出现在这里",
                                            )
                                        }
                                    } else {
                                        DetailPane(
                                            d = d,
                                            dav = state.dav,
                                            onClose = { selectedUuid = null },
                                            onEdit = { openEditor(it) },
                                            onDelete = { state.delete(it); selectedUuid = null },
                                            onShare = { Share.shareText(ctx, "分享日记", Share.one(d)) },
                                            onCopy = { Share.copyText(ctx, Share.one(d)); notify("已复制到剪贴板", Tone.GOOD) },
                                            onColor = { colorTarget = d },
                                            onPin = { state.togglePin(d) },
                                            onRead = { readerUuid = d.uuid; showReader = true },
                                            onNotice = notify,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Tab.CALENDAR -> CalendarPane(state.diaries, Modifier.fillMaxSize()) { openDetail(it) }
                    Tab.STATS -> StatsPane(state.diaries, Modifier.fillMaxSize())
                    Tab.SHELF -> BookShelfScreen(
                        bookStore = state.bookStore,
                        annotationStore = state.annotationStore,
                        onBack = { tab = Tab.TIMELINE },
                        onOpenBook = { readerBook = it },
                        refreshKey = state.shelfVersion,
                        showBack = false,
                    )
                }

                // 手机上详情整页盖在下面
                if (!wide && selected != null && !showSettings) {
                    Surface(color = p.bg, modifier = Modifier.fillMaxSize()) {
                        DetailPane(
                            d = selected,
                            dav = state.dav,
                            onClose = { selectedUuid = null },
                            onEdit = { openEditor(it) },
                            onDelete = { state.delete(it); selectedUuid = null },
                            onShare = { Share.shareText(ctx, "分享日记", Share.one(selected)) },
                            onCopy = { Share.copyText(ctx, Share.one(selected)); notify("已复制到剪贴板", Tone.GOOD) },
                            onColor = { colorTarget = selected },
                            onPin = { state.togglePin(selected) },
                            onRead = { readerUuid = selected.uuid; showReader = true },
                            onNotice = notify,
                        )
                    }
                }

                // 轻提示：悬浮在顶部，不占布局
                MessageHost(
                    message = state.message,
                    onDismiss = { state.clearMessage() },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.systemBars)
                        .padding(top = 8.dp),
                )
            }
        }
    }

    if (showEditor) {
        EditorScreen(
            initial = editing,
            dav = state.dav,
            onDismiss = { showEditor = false },
            onSaved = { d, imgsChanged, oldContent ->
                showEditor = false
                state.save(d, imgsChanged, oldContent)
                if (wide) selectedUuid = d.uuid
            },
        )
    }

    if (showReader) {
        ReaderScreen(
            diaries = state.diaries,
            annotationStore = state.annotationStore,
            initialDiaryUuid = readerUuid,
            onDismiss = { showReader = false },
            onEdit = { target -> showReader = false; openEditor(target) },
            onMarksChanged = { state.syncMarksQuiet() },
        )
    }

    if (showNotes) {
        ReadingNotesScreen(
            annotationStore = state.annotationStore,
            diaries = state.diaries,
            books = remember { state.bookStore.loadAll() },
            onBack = { showNotes = false },
            onOpenBook = { book -> showNotes = false; readerBook = book },
            onOpenDiary = { diary -> showNotes = false; tab = Tab.TIMELINE; openDetail(diary) },
            refreshKey = state.annotationVersion,
            onMarksChanged = { state.syncMarksQuiet(); state.bumpAnnotations() },
        )
    }

    readerBook?.let { book ->
        LaunchedEffect(book.id) {
            ctx.startActivity(
                android.content.Intent(ctx, NativeBookReaderActivity::class.java)
                    .putExtra("book_id", book.id)
            )
            readerBook = null
            state.bumpShelf()
        }
    }

    if (showExport) {
        ExportDialog(state.diaries, onDismiss = { showExport = false }) { notify(it, Tone.GOOD) }
    }

    colorTarget?.let { target ->
        CardColorDialog(
            current = target.color,
            onDismiss = { colorTarget = null },
            onPick = { argb -> state.setColor(target, argb); colorTarget = null },
        )
    }
}

/** 柔软的圆形图标按钮：fill 浅底圆，顶栏和宽屏侧栏共用。 */
@Composable
private fun SoftIconButton(onClick: () -> Unit, size: Dp = 40.dp, content: @Composable () -> Unit) {
    val p = palette()
    // 用 Box 而不是 IconButton：IconButton 有 48dp 最小触摸区，会把 36dp 的圆撑大到互相重叠
    Box(
        modifier = Modifier.size(size).clip(CircleShape)
            .background(p.primarySoft.copy(alpha = 0.55f))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * 时间线顶栏：一张大圆角卡片。
 * 小龙坐在 primarySoft 软圆里，标题放大，动作收进第二行靠右的软圆按钮，
 * 免得四个图标把副标题挤没。宽屏时动作在侧栏里，这里只留标题行。
 */
@Composable
private fun HomeBar(
    count: Int,
    wide: Boolean,
    syncing: Boolean,
    onSync: () -> Unit,
    onNotes: () -> Unit,
    onExport: () -> Unit,
    onSettings: () -> Unit,
) {
    val p = palette()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Dim.page, end = Dim.page, top = 8.dp, bottom = 4.dp),
        shape = RoundedCornerShape(24.dp),
        color = p.card,
        border = BorderStroke(1.dp, p.border),
        shadowElevation = 3.dp,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(p.decoAccentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    MascotArt(Mascot.DRAGON, size = 44.dp, bob = false)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "阅记",
                        fontSize = 23.sp,
                        lineHeight = 26.sp,
                        fontFamily = Fonts.cn,
                        fontWeight = FontWeight.Bold,
                        color = p.textDark,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        "奶龙 · 热爱记录与阅读 · 共${count}篇",
                        fontSize = 12.sp,
                        fontFamily = Fonts.cn,
                        color = p.sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!wide) {
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SoftIconButton(size = 36.dp, onClick = onSync) {
                        if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.primary)
                        else Icon(Icons.Default.Sync, "同步", tint = p.decoAccent, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    SoftIconButton(size = 36.dp, onClick = onNotes) {
                        Icon(Icons.Default.Bookmarks, "阅读标注", tint = p.decoAccent, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    SoftIconButton(size = 36.dp, onClick = onExport) {
                        Icon(Icons.Default.FileDownload, "导出", tint = p.decoAccent, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    SoftIconButton(size = 36.dp, onClick = onSettings) {
                        Icon(Icons.Default.Settings, "设置", tint = p.decoAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

// ── 置顶持久化（旧版 SharedPreferences，首次启动迁移到 diary.json 的 color 字段） ──
fun loadPinned(ctx: android.content.Context): Set<String> =
    ctx.getSharedPreferences("pinned", android.content.Context.MODE_PRIVATE)
        .getStringSet("uuids", emptySet())?.toSet() ?: emptySet()

fun savePinned(ctx: android.content.Context, set: Set<String>) {
    ctx.getSharedPreferences("pinned", android.content.Context.MODE_PRIVATE)
        .edit().putStringSet("uuids", set).apply()
}
