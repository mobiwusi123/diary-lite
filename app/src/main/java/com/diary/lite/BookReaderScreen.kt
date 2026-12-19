package com.diary.lite

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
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
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Namespaced key stored in the legacy Annotation.diaryUuid column. */
fun bookAnnotationKey(bookId: String, chapterIndex: Int): String = "book:$bookId:chapter:$chapterIndex"

private enum class BookPageTheme { WHITE, SEPIA, NIGHT, DARK }

private fun sameBookmark(a: BookBookmark, bookId: String, chapterIndex: Int, offset: Int): Boolean =
    a.bookId == bookId && a.chapterIndex == chapterIndex && abs(a.offset - offset) <= 24

private fun bookmarkTimeLabel(at: Long): String =
    if (at <= 0) "" else runCatching { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(at)) }.getOrDefault("")

private fun writeAnnotationToBookDiary(
    context: Context,
    book: Book,
    chapterIndex: Int,
    chapterText: String,
    note: String,
    quote: String,
) {
    val diaryStore = DiaryStore(context)
    val all = diaryStore.loadAll().toMutableList()
    val tag = "阅读·${book.title}"
    val marker = "【阅读笔记】《${book.title}》第 ${chapterIndex + 1} 章"
    val body = if (note.isNotBlank()) "$marker\n$quote\n笔记：$note" else "$marker\n$quote"
    val existing = all.firstOrNull { it.tag == tag && !it.isDeleted }
    if (existing == null) {
        all.add(Diary(content = body, tag = tag))
    } else {
        val updated = existing.copy(
            content = existing.content.trimEnd() + "\n\n" + body,
            updateTime = System.currentTimeMillis(),
        )
        val idx = all.indexOfFirst { it.uuid == existing.uuid }
        all[idx] = updated
    }
    diaryStore.save(all)
}

/** 整章一次排完，再按页高切页；首项恒为 0。 */
private fun paginateChapter(layout: TextLayoutResult, pageHeight: Int, textLength: Int): IntArray {
    if (layout.lineCount <= 0 || pageHeight <= 0 || textLength <= 0) return intArrayOf(0)
    val starts = IntArray(layout.lineCount) { layout.getLineStart(it).coerceIn(0, textLength) }
    val tops = IntArray(layout.lineCount) { layout.getLineTop(it).toInt() }
    val bottoms = IntArray(layout.lineCount) { layout.getLineBottom(it).toInt() }
    return BookPager.pageStarts(starts, tops, bottoms, pageHeight)
}

/** 长按取词：中文单字起选，拉丁/数字按连续段。返回章内绝对偏移。 */
private fun wordAt(text: String, start: Int, end: Int, offset: Int): TextSelection? {
    if (text.isEmpty() || end <= start) return null
    var s = offset.coerceIn(start, end - 1)
    var e = s + 1
    val c = text[s]
    if (c.code < 128 && Character.isLetterOrDigit(c)) {
        while (s > start && Character.isLetterOrDigit(text[s - 1])) s--
        while (e < end && Character.isLetterOrDigit(text[e])) e++
    }
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    if (e <= s) return null
    return TextSelection(s, e)
}

/**
 * 官方版式阅读页（对照 wereadlite 3.x 的 ReaderActivity / PageView / Pager）：
 * 页眉只有章节名；页脚一行：页码 / 书名·作者 / 全书百分比；
 * 左侧 30% 上一页，右侧 30% 下一页，中间 40% 唤工具条；
 * 顶部工具条：书签 / 笔记 / 目录 / 同步进度；底部工具条：返回 / 目录 / 进度 / 字体。
 * 目录是左侧抽屉（当前章整行黑底白字、书签内联）；笔记是覆盖页（书签 + 划线）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookReaderScreen(
    book: Book,
    bookStore: BookStore,
    annotationStore: AnnotationStore,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val readerPrefs = remember(context) {
        context.getSharedPreferences("book_reader", Context.MODE_PRIVATE)
    }
    val bookmarkStore = remember(context) { BookmarkStore(context) }
    var bookmarks by remember(book.id) { mutableStateOf(bookmarkStore.forBook(book.id)) }
    var chromeVisible by remember(book.id) { mutableStateOf(false) }
    var closing by remember(book.id) { mutableStateOf(false) }
    var showToc by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var showProgress by remember { mutableStateOf(false) }
    var showDisplay by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showAnnotationPopup by remember { mutableStateOf<Annotation?>(null) }
    var showNoteEditor by remember { mutableStateOf(false) }
    var noteDraft by remember { mutableStateOf("") }
    var noteSelection by remember { mutableStateOf<TextSelection?>(null) }
    var editingAnnotation by remember { mutableStateOf<Annotation?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var hintText by remember { mutableStateOf<String?>(null) }
    var tocBookmarksMode by remember { mutableStateOf(false) }
    var tocQuery by remember { mutableStateOf("") }
    val tocListState = rememberLazyListState()
    var tocScrollToBottom by remember { mutableStateOf(false) }

    val chapterCount = book.chapters.size
    val initialChapter = if (chapterCount == 0) 0 else book.lastReadChapter.coerceIn(0, chapterCount - 1)
    var chapterIndex by remember(book.id) { mutableIntStateOf(initialChapter) }
    val annotationKey = remember(book.id, chapterIndex) { bookAnnotationKey(book.id, chapterIndex) }
    var annotations by remember(annotationKey) { mutableStateOf(annotationStore.forDiary(annotationKey)) }
    val chapterText by produceState(initialValue = "", book.id, chapterIndex) {
        value = withContext(Dispatchers.IO) { bookStore.readChapter(book.id, chapterIndex).orEmpty() }
    }

    var textSize by remember(book.id) { mutableFloatStateOf(readerPrefs.getFloat("textSize", 20f)) }
    var lineSpacing by remember(book.id) { mutableFloatStateOf(readerPrefs.getFloat("lineSpacing", 1.75f)) }
    var marginDp by remember(book.id) { mutableFloatStateOf(readerPrefs.getFloat("marginDp", 24f)) }
    var autoFlipSec by remember(book.id) { mutableIntStateOf(readerPrefs.getInt("autoFlipSec", 30)) }
    var autoFlip by remember(book.id) { mutableStateOf(false) }
    val systemDark = isSystemInDarkTheme()
    var pageTheme by remember {
        mutableStateOf(
            runCatching { BookPageTheme.valueOf(readerPrefs.getString("theme", "WHITE")!!) }
                .getOrDefault(if (systemDark) BookPageTheme.DARK else BookPageTheme.WHITE)
        )
    }

    val (bgColor, textColor) = when (pageTheme) {
        BookPageTheme.WHITE -> Color(0xFFFFFFFF) to Color(0xFF212832)
        BookPageTheme.SEPIA -> Color(0xFFF2E8D6) to Color(0xFF43382B)
        BookPageTheme.NIGHT -> Color(0xFF25282E) to Color(0xFFE0DED8)
        BookPageTheme.DARK -> Color(0xFF111315) to Color(0xFFE6E1D7)
    }
    val accentColor = if (pageTheme == BookPageTheme.WHITE || pageTheme == BookPageTheme.SEPIA)
        Color(0xFF212832) else Color(0xFFD8D4CE)
    val subText = textColor.copy(alpha = 0.56f)
    val lightText = textColor.copy(alpha = 0.40f)
    val lineColor = textColor.copy(alpha = 0.12f)
    val dialogSurface = when (pageTheme) {
        BookPageTheme.WHITE -> Color(0xFFFFFFFF)
        BookPageTheme.SEPIA -> Color(0xFFFBF6EC)
        BookPageTheme.NIGHT -> Color(0xFF2E323A)
        BookPageTheme.DARK -> Color(0xFF1C1F24)
    }
    val tile = when (pageTheme) {
        BookPageTheme.WHITE -> Color(0xFFF2F2F2)
        BookPageTheme.SEPIA -> Color(0xFFEDE2CF)
        BookPageTheme.NIGHT -> Color(0xFF3A3F48)
        BookPageTheme.DARK -> Color(0xFF25282E)
    }
    val bodyStyle = TextStyle(
        color = textColor,
        fontSize = textSize.sp,
        lineHeight = (textSize * lineSpacing).sp,
        fontFamily = Fonts.cn,
        textAlign = TextAlign.Justify,
    )

    var pageStarts by remember(book.id, chapterIndex) { mutableStateOf(intArrayOf(0)) }
    var currentPage by remember(book.id, chapterIndex) { mutableIntStateOf(0) }
    var pageLayout by remember(book.id, chapterIndex) { mutableStateOf<TextLayoutResult?>(null) }
    var bodyWidthPx by remember { mutableIntStateOf(0) }
    var pageHeightPx by remember { mutableIntStateOf(0) }
    var progressReady by remember(book.id, chapterIndex) { mutableStateOf(false) }
    var pendingOffset by remember(book.id, chapterIndex) {
        mutableStateOf<Int?>(if (chapterIndex == book.lastReadChapter) book.lastReadOffset else 0)
    }
    var chapterOpenedAt by remember(book.id, chapterIndex) { mutableLongStateOf(System.currentTimeMillis()) }
    var readSeconds by remember(book.id) {
        mutableLongStateOf(readerPrefs.getLong("readSeconds_${book.id}", 0L))
    }

    val chapterCountSafe = chapterCount.coerceAtLeast(1)
    val safeStarts = pageStarts
    val safePage = currentPage.coerceIn(0, (safeStarts.size - 1).coerceAtLeast(0))
    val pageStart = safeStarts.getOrElse(safePage) { 0 }.coerceIn(0, chapterText.length)
    val pageEnd = (if (safePage + 1 < safeStarts.size) safeStarts[safePage + 1] else chapterText.length)
        .coerceIn(pageStart, chapterText.length)
    val chapterFraction = if (safeStarts.size <= 1) 0f else safePage.toFloat() / (safeStarts.size - 1)
    val bookFraction = ((chapterIndex + chapterFraction) / chapterCountSafe).coerceIn(0f, 1f)
    val bookPercent = (bookFraction * 100).toInt().coerceIn(0, 100)
    val currentOffset = pageStart
    val chapterTitle = book.chapters.getOrNull(chapterIndex)?.title.orEmpty()
    val hasBookmarkHere = bookmarks.any { sameBookmark(it, book.id, chapterIndex, currentOffset) }
    val scope = rememberCoroutineScope()

    fun showHint(text: String) { hintText = text }
    fun setReaderTheme(theme: BookPageTheme) {
        pageTheme = theme
        readerPrefs.edit().putString("theme", theme.name).apply()
    }
    fun persistAnnotations(next: List<Annotation>) {
        annotations = next
        annotationStore.save(next + annotationStore.loadAll().filterNot { it.diaryUuid == annotationKey })
    }
    fun closeReader() {
        if (closing) return
        closing = true
        val savedChapter = chapterIndex
        val offset = currentOffset
        val elapsed = ((System.currentTimeMillis() - chapterOpenedAt) / 1000).coerceAtLeast(0)
        scope.launch {
            withContext(Dispatchers.IO) {
                bookStore.saveProgress(book.id, savedChapter, offset)
                readerPrefs.edit()
                    .putLong("readSeconds_${book.id}", readSeconds + elapsed)
                    .apply()
            }
            onDismiss()
        }
    }
    fun gotoOffset(offset: Int) {
        currentPage = BookPager.pageOf(safeStarts, offset.coerceIn(0, chapterText.length))
            .coerceIn(0, (safeStarts.size - 1).coerceAtLeast(0))
        pageLayout = null
    }
    fun nextPage(): Boolean {
        if (currentPage < safeStarts.size - 1) {
            currentPage++
            pageLayout = null
            return true
        }
        if (chapterIndex < chapterCount - 1) {
            pendingOffset = 0
            chapterIndex++
            return true
        }
        return false
    }
    fun prevPage(): Boolean {
        if (currentPage > 0) {
            currentPage--
            pageLayout = null
            return true
        }
        if (chapterIndex > 0) {
            pendingOffset = Int.MAX_VALUE
            chapterIndex--
            return true
        }
        return false
    }
    fun toggleBookmarkHere() {
        if (chapterText.isEmpty()) return
        val added = bookmarkStore.toggle(
            BookBookmark(book.id, chapterIndex, currentOffset, bookmarkStore.excerptOf(chapterText, currentOffset))
        )
        bookmarks = bookmarkStore.forBook(book.id)
        showHint(if (added) "已加书签" else "已取消书签")
    }
    fun jumpToBookmark(bm: BookBookmark) {
        showNotes = false
        showToc = false
        if (chapterIndex != bm.chapterIndex) {
            pendingOffset = bm.offset
            chapterIndex = bm.chapterIndex
        } else {
            gotoOffset(bm.offset)
        }
    }
    fun openChapter(index: Int) {
        pendingOffset = 0
        chapterIndex = index.coerceIn(0, (chapterCount - 1).coerceAtLeast(0))
        showToc = false
        chromeVisible = false
    }

    LaunchedEffect(textSize) { readerPrefs.edit().putFloat("textSize", textSize).apply() }
    LaunchedEffect(lineSpacing) { readerPrefs.edit().putFloat("lineSpacing", lineSpacing).apply() }
    LaunchedEffect(marginDp) { readerPrefs.edit().putFloat("marginDp", marginDp).apply() }
    LaunchedEffect(autoFlipSec) { readerPrefs.edit().putInt("autoFlipSec", autoFlipSec).apply() }
    LaunchedEffect(hintText) {
        if (hintText != null) {
            delay(1800)
            hintText = null
        }
    }
    LaunchedEffect(book.id, chapterIndex) {
        chapterOpenedAt = System.currentTimeMillis()
        readSeconds = readerPrefs.getLong("readSeconds_${book.id}", 0L)
    }
    LaunchedEffect(autoFlip, autoFlipSec) {
        if (!autoFlip) return@LaunchedEffect
        while (autoFlip) {
            delay(autoFlipSec * 1000L)
            if (!nextPage()) {
                autoFlip = false
                showHint("已是最后一页")
            }
        }
    }
    // 换章 / 改样式后，重新等量行结果；量完在 onTextLayout 里切页并恢复位置
    LaunchedEffect(chapterIndex) {
        pageStarts = intArrayOf(0)
        currentPage = 0
        pageLayout = null
        progressReady = false
    }
    LaunchedEffect(bodyStyle, bodyWidthPx, pageHeightPx) {
        // 样式变化只重排，不换章；量行结果变化后由 onTextLayout 重新切页
        pageLayout = null
    }

    LaunchedEffect(tocScrollToBottom, showToc, tocBookmarksMode) {
        if (tocScrollToBottom && !tocBookmarksMode && showToc) {
            val n = book.chapters.size
            if (n > 0) tocListState.scrollToItem(n - 1)
        }
        tocScrollToBottom = false
    }
    BackHandler(enabled = !closing) {
        when {
            showNoteEditor -> { showNoteEditor = false; editingAnnotation = null }
            showAnnotationPopup != null -> showAnnotationPopup = null
            showToc -> showToc = false
            showNotes -> showNotes = false
            showProgress -> showProgress = false
            showDisplay -> showDisplay = false
            showSearch -> showSearch = false
            chromeVisible -> chromeVisible = false
            else -> closeReader()
        }
    }

    // 音量键 / 方向键 / 空格翻页
    val keyHandler: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { event ->
        val down = event.type == KeyEventType.KeyDown
        val native = event.key.nativeKeyCode
        when {
            native == android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> { if (down) nextPage(); true }
            native == android.view.KeyEvent.KEYCODE_VOLUME_UP -> { if (down) prevPage(); true }
            event.key == Key.DirectionRight || event.key == Key.DirectionDown ||
                event.key == Key.PageDown || event.key == Key.Spacebar -> { if (down) nextPage(); true }
            event.key == Key.DirectionLeft || event.key == Key.DirectionUp ||
                event.key == Key.PageUp -> { if (down) prevPage(); true }
            else -> false
        }
    }

    Box(
        Modifier.fillMaxSize().background(bgColor)
            .onKeyEvent(keyHandler)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (autoFlip) { autoFlip = false; showHint("已停止自动翻页") }
            },
    ) {
        if (chapterCount == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("这本书没有可阅读的章节", color = subText, fontFamily = Fonts.cn)
            }
        } else if (chapterText.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = accentColor)
            }
        } else {
            val annotated = remember(chapterText, annotations) {
                buildAnnotatedString {
                    append(chapterText)
                    annotations.filter { Annotations.isAnchorValid(it, chapterText) }.forEach { a ->
                        addStyle(
                            SpanStyle(background = if (pageTheme == BookPageTheme.WHITE || pageTheme == BookPageTheme.SEPIA)
                                Color(0x55EBD45A) else Color(0x55C8CCD4)),
                            a.start.coerceIn(0, chapterText.length),
                            a.end.coerceIn(0, chapterText.length),
                        )
                    }
                }
            }
            val pageBase = annotated
            Column(Modifier.fillMaxSize()) {
                // 页眉：只留章节名
                Box(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                    Text(chapterTitle, color = subText, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .onSizeChanged { size ->
                            bodyWidthPx = (size.width - 2 * with(density) { marginDp.dp.roundToPx() }).coerceAtLeast(0)
                            pageHeightPx = (size.height - with(density) { 8.dp.roundToPx() }).coerceAtLeast(0)
                        },
                ) {
                    // 隐形整章排版：只用于量行，整章一次排完
                    if (bodyWidthPx > 0) {
                        BasicText(
                            text = pageBase,
                            style = bodyStyle,
                            onTextLayout = { l ->
                                if (pageHeightPx > 0) {
                                    val starts = paginateChapter(l, pageHeightPx, chapterText.length)
                                    pageStarts = starts
                                    val wanted = pendingOffset
                                    val target = when {
                                        wanted == Int.MAX_VALUE -> (starts.size - 1).coerceAtLeast(0)
                                        wanted != null -> BookPager.pageOf(starts, wanted.coerceIn(0, chapterText.length))
                                        else -> 0
                                    }
                                    currentPage = target.coerceIn(0, (starts.size - 1).coerceAtLeast(0))
                                    pendingOffset = null
                                    progressReady = true
                                    pageLayout = null
                                }
                            },
                            modifier = Modifier.width(with(density) { bodyWidthPx.toDp() }).alpha(0f),
                        )
                    }
                    // 当前页正文
                    Box(
                        Modifier.fillMaxSize().padding(horizontal = marginDp.dp, vertical = 4.dp),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        val pageContent = remember(pageBase, pageStart, pageEnd) {
                            pageBase.subSequence(pageStart, pageEnd)
                        }
                        BasicText(
                            text = pageContent,
                            style = bodyStyle,
                            onTextLayout = { pageLayout = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    // 点击层：左 28% 上一页 / 中 44% 唤工具条 / 右 28% 下一页；长按取词
                    Box(
                        Modifier.fillMaxSize().pointerInput(pageStart, pageEnd, pageLayout) {
                            detectTapGestures(
                                onTap = { pos ->
                                    if (autoFlip) { autoFlip = false; showHint("已停止自动翻页") }
                                    val w = size.width.toFloat()
                                    val l = pageLayout
                                    val abs = if (l != null) pageStart + l.getOffsetForPosition(pos) else pageStart
                                    val hit = annotations.firstOrNull {
                                        Annotations.isAnchorValid(it, chapterText) && abs >= it.start && abs < it.end
                                    }
                                    when {
                                        hit != null -> showAnnotationPopup = hit
                                        pos.x < w * 0.28f -> prevPage()
                                        pos.x > w * 0.72f -> nextPage()
                                        else -> chromeVisible = !chromeVisible
                                    }
                                },
                                onLongPress = { pos ->
                                    if (autoFlip) { autoFlip = false; showHint("已停止自动翻页") }
                                    val l = pageLayout
                                    if (l != null) {
                                        val local = l.getOffsetForPosition(pos)
                                        wordAt(chapterText, pageStart, pageEnd, pageStart + local)?.let { sel ->
                                            noteSelection = sel
                                            editingAnnotation = annotations.firstOrNull {
                                                it.start == sel.start && it.end == sel.end
                                            }
                                            noteDraft = editingAnnotation?.note.orEmpty()
                                            showNoteEditor = true
                                        }
                                    }
                                },
                            )
                        },
                    )
                }
                // 页脚一行：左页码 / 中书名·作者 / 右百分比
                Box(Modifier.fillMaxWidth().height(34.dp)) {
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = marginDp.dp).height(1.dp)
                            .align(Alignment.TopCenter).background(lineColor),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = marginDp.dp).align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${safePage + 1}/${safeStarts.size.coerceAtLeast(1)}", color = subText, fontSize = 10.5.sp)
                        Text(
                            listOf(book.title, book.author).filter { it.isNotBlank() }.joinToString(" · "),
                            Modifier.weight(1f).padding(horizontal = 10.dp),
                            color = lightText, fontSize = 10.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        )
                        Text("$bookPercent%", color = subText, fontSize = 10.5.sp)
                    }
                }
            }
        }

        // 顶部工具条：书签 / 笔记 / 目录 / 进度
        if (chromeVisible) {
            Surface(color = bgColor, shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
                shadowElevation = 3.dp, modifier = Modifier.align(Alignment.TopEnd)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { toggleBookmarkHere() }) {
                        Icon(
                            if (hasBookmarkHere) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            "书签", tint = if (hasBookmarkHere) accentColor else textColor,
                        )
                    }
                    IconButton(onClick = { showNotes = true }) {
                        Icon(Icons.Default.Notes, "笔记", tint = textColor)
                    }
                    IconButton(onClick = { showToc = true }) {
                        Icon(Icons.Default.List, "章节目录", tint = textColor)
                    }
                    IconButton(onClick = { showProgress = true }) {
                        Icon(Icons.Default.Search, "进度", tint = textColor)
                    }
                }
            }
            // 底部工具条：返回 / 目录 / 进度 / 字体
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(bgColor)
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { closeReader() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回书架", tint = textColor)
                }
                IconButton(onClick = { showToc = true }) {
                    Icon(Icons.Default.List, "目录", tint = textColor)
                }
                IconButton(onClick = { showProgress = true }) {
                    Icon(Icons.Default.Notes, "阅读进度", tint = textColor)
                }
                IconButton(onClick = { showDisplay = true }) {
                    Icon(Icons.Default.Bookmark, "字体设置", tint = textColor)
                }
            }
        }

        hintText?.let { hint ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Surface(shape = RoundedCornerShape(8.dp),
                    color = if (pageTheme == BookPageTheme.WHITE || pageTheme == BookPageTheme.SEPIA)
                        Color(0xEE1F1F1F) else Color(0xEEEDEDED),
                    modifier = Modifier.padding(bottom = 96.dp)) {
                    Text(hint, Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        color = if (pageTheme == BookPageTheme.WHITE || pageTheme == BookPageTheme.SEPIA)
                            Color.White else Color(0xFF1F1F1F), fontSize = 13.sp)
                }
            }
        }

        // ---------------- 目录抽屉（左 89% 宽，当前章黑底白字 + 书签内联） ----------------
        if (showToc) {
            Box(Modifier.fillMaxSize().background(Color(0x33000000)).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null) { showToc = false })
            Surface(
                Modifier.fillMaxHeight().fillMaxWidth(0.89f).align(Alignment.CenterStart),
                color = dialogSurface,
                shape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp),
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(book.title, Modifier.weight(1f), color = textColor, fontSize = 18.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("↓ 去底部", color = subText, fontSize = 12.sp,
                            modifier = Modifier.clickable { tocScrollToBottom = true }.padding(6.dp))
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = tocQuery,
                            onValueChange = { tocQuery = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 13.sp, color = textColor),
                            placeholder = { Text("搜索章节", fontSize = 13.sp, color = lightText) },
                            shape = RoundedCornerShape(20.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = lineColor, unfocusedBorderColor = lineColor,
                                focusedContainerColor = bgColor, unfocusedContainerColor = bgColor,
                            ),
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(46.dp).height(62.dp).background(tile, RoundedCornerShape(3.dp)),
                            contentAlignment = Alignment.Center) {
                            Text("书", color = lightText, fontSize = 13.sp)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(book.title, color = textColor, fontSize = 14.5.sp, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            Text(book.author.ifBlank { " " }, color = lightText, fontSize = 11.sp,
                                modifier = Modifier.padding(top = 5.dp))
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(1.dp).background(lineColor))
                    // 目录 / 书签 双页签（对齐参考：目录 / 书签）
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                        listOf("目录" to false, "书签" to true).forEach { (label, mode) ->
                            val active = tocBookmarksMode == mode
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (active) accentColor else Color.Transparent,
                                modifier = Modifier.padding(end = 8.dp).clickable { tocBookmarksMode = mode },
                            ) {
                                Text(label, Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                                    color = if (active) bgColor else textColor, fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                    if (tocBookmarksMode) {
                        if (bookmarks.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("还没有书签\n\n读到这里时点顶部的书签图标就能记下来",
                                    color = lightText, fontSize = 13.sp, textAlign = TextAlign.Center)
                            }
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(bookmarks, key = { "${it.chapterIndex}:${it.offset}" }) { bm ->
                                    Row(Modifier.fillMaxWidth().clickable { jumpToBookmark(bm) }
                                        .padding(start = 18.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(bm.excerpt.ifBlank { "第 ${bm.chapterIndex + 1} 章" },
                                                color = textColor, fontSize = 12.5.sp, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis)
                                            Text(
                                                listOf(
                                                    book.chapters.getOrNull(bm.chapterIndex)?.title ?: "第 ${bm.chapterIndex + 1} 章",
                                                    bookmarkTimeLabel(bm.at),
                                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                                color = lightText, fontSize = 10.sp,
                                                modifier = Modifier.padding(top = 3.dp), maxLines = 1,
                                            )
                                        }
                                        Text("×", color = lightText, fontSize = 19.sp,
                                            modifier = Modifier.clickable {
                                                bookmarkStore.remove(bm)
                                                bookmarks = bookmarkStore.forBook(book.id)
                                            }.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                    } else {
                        val filtered = remember(tocQuery, book.chapters) {
                            if (tocQuery.isBlank()) book.chapters.indices.toList()
                            else book.chapters.indices.filter { book.chapters[it].title.contains(tocQuery.trim(), true) }
                        }
                        LazyColumn(Modifier.fillMaxSize(), state = tocListState) {
                            items(filtered, key = { it }) { index ->
                                val active = index == chapterIndex
                                val chapterMarks = bookmarks.filter { it.chapterIndex == index }
                                Column(Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier.fillMaxWidth().clickable { openChapter(index) }
                                            .background(if (active) accentColor else dialogSurface)
                                            .padding(start = 18.dp, end = 16.dp, top = 13.dp, bottom = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            book.chapters[index].title, Modifier.weight(1f),
                                            color = if (active) bgColor else textColor,
                                            fontSize = 14.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                        if (index == book.lastReadChapter && book.lastReadOffset > 0) {
                                            Text("上次读到这里", color = if (active) bgColor.copy(alpha = 0.8f) else lightText,
                                                fontSize = 10.sp, modifier = Modifier.padding(start = 8.dp))
                                        }
                                    }
                                    if (active) {
                                        // 当前读到 · 添加/取消书签（对齐参考的 currentRow）
                                        Row(
                                            Modifier.fillMaxWidth().clickable { toggleBookmarkHere() }
                                                .background(Color(0xFFF6F2E8).let {
                                                    if (pageTheme == BookPageTheme.WHITE || pageTheme == BookPageTheme.SEPIA) it
                                                    else tile
                                                })
                                                .padding(start = 18.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                if (hasBookmarkHere) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                                null, tint = Color(0xFFA8782C), modifier = Modifier.size(17.dp),
                                            )
                                            Text(
                                                if (hasBookmarkHere) "当前读到 · 取消书签" else "当前读到 · 添加书签",
                                                color = Color(0xFFA8782C), fontSize = 12.5.sp,
                                                modifier = Modifier.padding(start = 9.dp),
                                            )
                                        }
                                    }
                                    // 书签内联在所属章节下
                                    chapterMarks.forEach { bm ->
                                        Row(
                                            Modifier.fillMaxWidth().clickable { jumpToBookmark(bm) }
                                                .padding(start = 18.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Default.Bookmark, null, tint = Color(0xFF8A8A8A),
                                                modifier = Modifier.size(16.dp))
                                            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                                                Text(bm.excerpt.ifBlank { chapterTitle }, color = textColor,
                                                    fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    bookmarkTimeLabel(bm.at).let { t ->
                                                        if (t.isBlank()) book.chapters[index].title
                                                        else "${book.chapters[index].title} · $t"
                                                    },
                                                    color = lightText, fontSize = 10.sp,
                                                    modifier = Modifier.padding(top = 3.dp), maxLines = 1,
                                                )
                                            }
                                            Text("×", color = lightText, fontSize = 19.sp,
                                                modifier = Modifier.clickable {
                                                    bookmarkStore.remove(bm)
                                                    bookmarks = bookmarkStore.forBook(book.id)
                                                }.padding(horizontal = 8.dp, vertical = 2.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineColor))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⌃", color = subText, fontSize = 20.sp,
                            modifier = Modifier.clickable {
                                if (chapterIndex > 0) openChapter(chapterIndex - 1)
                            }.padding(horizontal = 16.dp, vertical = 10.dp))
                        Surface(
                            shape = RoundedCornerShape(20.dp), color = bgColor,
                            border = androidx.compose.foundation.BorderStroke(1.dp, lineColor),
                            modifier = Modifier.weight(1f).height(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(if (tocBookmarksMode) "目录" else "书签", color = textColor, fontSize = 14.sp)
                            }
                        }
                        Text("⌄", color = subText, fontSize = 20.sp,
                            modifier = Modifier.clickable {
                                if (chapterIndex < chapterCount - 1) openChapter(chapterIndex + 1)
                            }.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        // ---------------- 笔记覆盖页（对齐参考：书籍卡片 + 我的书签 + 我的划线） ----------------
        if (showNotes) {
            Surface(Modifier.fillMaxSize(), color = bgColor) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showNotes = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = textColor)
                        }
                        Text("笔记", color = textColor, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 2.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineColor))
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        // 书籍卡片
                        Row(Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 8.dp)
                            .border(1.dp, lineColor, RoundedCornerShape(8.dp)).padding(14.dp)) {
                            Box(Modifier.width(40.dp).height(54.dp).background(tile, RoundedCornerShape(3.dp)),
                                contentAlignment = Alignment.Center) { Text("书", color = lightText, fontSize = 12.sp) }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(book.title, color = textColor, fontSize = 15.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Text("已读到 $bookPercent% · ${bookmarks.size} 书签 · ${annotations.size} 划线",
                                    color = subText, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp))
                                Text("时长 ${durationLabel(readSeconds)}", color = subText, fontSize = 11.5.sp,
                                    modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                        // 我的书签
                        Text("我的书签 · ${bookmarks.size} 条", color = subText, fontSize = 13.sp,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp))
                        if (bookmarks.isEmpty()) {
                            Text("还没有书签。阅读时点顶部的书签图标添加。", color = lightText, fontSize = 12.sp,
                                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 8.dp))
                        } else {
                            bookmarks.forEach { bm ->
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp)
                                        .border(1.dp, lineColor, RoundedCornerShape(6.dp))
                                        .clickable { jumpToBookmark(bm) }
                                        .padding(start = 18.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(bm.excerpt.ifBlank { book.chapters.getOrNull(bm.chapterIndex)?.title.orEmpty() },
                                            color = textColor, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOf(
                                                book.chapters.getOrNull(bm.chapterIndex)?.title ?: "第 ${bm.chapterIndex + 1} 章",
                                                bookmarkTimeLabel(bm.at),
                                            ).filter { it.isNotBlank() }.joinToString(" · "),
                                            color = lightText, fontSize = 10.5.sp,
                                            modifier = Modifier.padding(top = 3.dp),
                                        )
                                    }
                                    Text("×", color = lightText, fontSize = 20.sp,
                                        modifier = Modifier.padding(start = 12.dp)
                                            .clickable {
                                                bookmarkStore.remove(bm)
                                                bookmarks = bookmarkStore.forBook(book.id)
                                            }.padding(4.dp))
                                }
                            }
                        }
                        // 我的划线
                        Text("我的划线 · ${annotations.size} 条", color = subText, fontSize = 13.sp,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp))
                        if (annotations.isEmpty()) {
                            Text("还没有划线。阅读时长按正文选中文字即可划线。", color = lightText, fontSize = 12.sp,
                                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 8.dp))
                        } else {
                            annotations.forEach { a ->
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp)
                                        .border(1.dp, lineColor, RoundedCornerShape(6.dp))
                                        .clickable {
                                            showNotes = false
                                            gotoOffset(a.start)
                                        }
                                        .padding(start = 18.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(a.quote.ifBlank { "（无摘录）" }, color = textColor, fontSize = 13.sp,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOf(
                                                book.chapters.getOrNull(chapterIndex)?.title ?: "第 ${chapterIndex + 1} 章",
                                                if (a.hasNote) "有笔记" else "仅划线",
                                            ).joinToString(" · "),
                                            color = lightText, fontSize = 10.5.sp,
                                            modifier = Modifier.padding(top = 3.dp),
                                        )
                                    }
                                    Text("×", color = lightText, fontSize = 20.sp,
                                        modifier = Modifier.padding(start = 12.dp)
                                            .clickable {
                                                annotationStore.remove(a.id)
                                                annotations = annotations.filterNot { it.id == a.id }
                                            }.padding(4.dp))
                                }
                            }
                        }
                        Text("本地书签与划线只保存在本机，导出在设置页。", color = lightText, fontSize = 10.5.sp,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 16.dp))
                    }
                }
            }
        }

        // ---------------- 进度面板：阅读进度 / 阅读时长 / 笔记 + 章节滑杆 + 自动翻页 ----------------
        if (showProgress) {
            Box(Modifier.fillMaxSize().background(Color(0x33000000)).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null) { showProgress = false })
            Surface(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                color = dialogSurface, shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                shadowElevation = 10.dp,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineColor))
                    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                        listOf(
                            "$bookPercent%" to "阅读进度",
                            durationLabel(readSeconds) to "阅读时长",
                            "${annotations.size} 条" to "笔记",
                        ).forEach { (value, label) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(value, color = textColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text(label, color = subText, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineColor))
                    // 章节进度滑杆（按全书比例映射到章/章内位置）
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("‹", color = subText, fontSize = 20.sp,
                            modifier = Modifier.clickable { showProgress = false; prevPage() }
                                .padding(horizontal = 14.dp, vertical = 10.dp))
                        Column(Modifier.weight(1f)) {
                            var sliderValue by remember(bookFraction) { mutableFloatStateOf(bookFraction) }
                            Slider(
                                value = sliderValue.coerceIn(0f, 1f),
                                onValueChange = { sliderValue = it },
                                onValueChangeFinished = {
                                    val target = (sliderValue * chapterCount)
                                    val targetChapter = if (sliderValue >= 1f) chapterCount - 1
                                    else target.toInt().coerceIn(0, chapterCount - 1)
                                    val frac = if (sliderValue >= 1f) 1f else (target - targetChapter).coerceIn(0f, 1f)
                                    showProgress = false
                                    if (targetChapter != chapterIndex) {
                                        pendingOffset = (frac * 1e9f).toInt()
                                        chapterIndex = targetChapter
                                    } else {
                                        gotoOffset((frac * chapterText.length).toInt())
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = SliderDefaults.colors(
                                    thumbColor = accentColor, activeTrackColor = accentColor,
                                    inactiveTrackColor = lineColor,
                                ),
                            )
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("章首", color = lightText, fontSize = 9.5.sp)
                                Text(chapterTitle, color = subText, fontSize = 10.5.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center)
                                Text("章末", color = lightText, fontSize = 9.5.sp)
                            }
                        }
                        Text("›", color = subText, fontSize = 20.sp,
                            modifier = Modifier.clickable { showProgress = false; nextPage() }
                                .padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                    // 翻页间隔 + 自动翻页按钮
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("翻页间隔", color = subText, fontSize = 13.5.sp)
                        Spacer(Modifier.weight(1f))
                        Text("−", color = textColor, fontSize = 16.sp,
                            modifier = Modifier.clickable { autoFlipSec = (autoFlipSec - 5).coerceIn(5, 60) }
                                .padding(horizontal = 10.dp, vertical = 4.dp))
                        Text("$autoFlipSec 秒", color = textColor, fontSize = 13.5.sp,
                            modifier = Modifier.width(64.dp), textAlign = TextAlign.Center)
                        Text("+", color = textColor, fontSize = 16.sp,
                            modifier = Modifier.clickable { autoFlipSec = (autoFlipSec + 5).coerceIn(5, 60) }
                                .padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(22.dp), color = bgColor,
                        border = androidx.compose.foundation.BorderStroke(1.dp, lineColor),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                            .clickable {
                                autoFlip = !autoFlip
                                showHint(if (autoFlip) "已开启自动翻页" else "已关闭自动翻页")
                                showProgress = false
                            },
                    ) {
                        Text(if (autoFlip) "停止自动翻页" else "开启自动翻页",
                            Modifier.padding(vertical = 11.dp), textAlign = TextAlign.Center,
                            color = textColor, fontSize = 13.5.sp)
                    }
                    Text("续读 · 自动翻页每页自动前进，触摸正文即停", color = lightText, fontSize = 10.5.sp,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), textAlign = TextAlign.Center)
                }
            }
        }

        // ---------------- 字体设置面板（对齐参考：字号/边距/行距/缩进滑杆 + 圆钮） ----------------
        if (showDisplay) {
            Box(Modifier.fillMaxSize().background(Color(0x33000000)).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null) { showDisplay = false })
            Surface(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                color = dialogSurface, shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                shadowElevation = 10.dp,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("字体设置", Modifier.weight(1f), color = textColor, fontSize = 15.sp)
                        Surface(shape = RoundedCornerShape(14.dp), color = tile,
                            border = androidx.compose.foundation.BorderStroke(1.dp, lineColor)) {
                            Text("完成", Modifier.clickable { showDisplay = false }
                                .padding(horizontal = 14.dp, vertical = 6.dp), color = textColor, fontSize = 12.sp)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineColor))
                    // 四个样式滑杆：字号 / 边距 / 行距 / 缩进
                    TextStyleRow("字号", "${textSize.toInt()}", "", textSize, 14f, 34f, 1f,
                        onChange = { textSize = it })
                    TextStyleRow("边距", "${marginDp.toInt()}", "", marginDp, 4f, 44f, 2f,
                        onChange = { marginDp = it })
                    TextStyleRow("行距", "%.2f".format(lineSpacing), "", lineSpacing, 1.08f, 2.0f, 0.04f,
                        onChange = { lineSpacing = it })
                    Text("轻点走一档，按住拖动选档；松手就记住", color = lightText, fontSize = 10.5.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
                        textAlign = TextAlign.Center)
                }
            }
        }

        // ---------------- 划线笔记编辑弹窗 ----------------
        if (showNoteEditor && noteSelection != null) {
            val sel = noteSelection!!
            AlertDialog(
                onDismissRequest = { showNoteEditor = false; editingAnnotation = null },
                containerColor = dialogSurface,
                title = {
                    Text(if (editingAnnotation == null) "添加笔记（保存后同步到日记）" else "修改笔记（同步到日记）",
                        color = textColor, fontSize = 16.sp)
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(chapterText.substring(sel.start.coerceIn(0, chapterText.length),
                            sel.end.coerceIn(0, chapterText.length)),
                            color = subText, fontSize = 13.sp)
                        OutlinedTextField(
                            value = noteDraft,
                            onValueChange = { noteDraft = it },
                            placeholder = { Text("写下此刻的想法", color = lightText) },
                            minLines = 3,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = textColor, unfocusedTextColor = textColor,
                                focusedBorderColor = accentColor, unfocusedBorderColor = lineColor,
                                focusedLabelColor = accentColor, unfocusedLabelColor = subText,
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            ),
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val editing = editingAnnotation
                        val next = if (editing == null) {
                            annotations + Annotation(
                                diaryUuid = annotationKey,
                                start = sel.start, end = sel.end,
                                quote = chapterText.substring(sel.start, sel.end),
                                note = noteDraft.trim(),
                            )
                        } else annotations.map { a ->
                            if (a.id == editing.id) a.copy(note = noteDraft.trim()) else a
                        }
                        persistAnnotations(next)
                        if (noteDraft.trim().isNotBlank() || editing != null) {
                            writeAnnotationToBookDiary(context, book, chapterIndex, chapterText,
                                noteDraft.trim(), chapterText.substring(sel.start, sel.end))
                        }
                        showNoteEditor = false
                        editingAnnotation = null
                        noteSelection = null
                    }) { Text("保存", color = textColor) }
                },
                dismissButton = {
                    TextButton(onClick = { showNoteEditor = false; editingAnnotation = null; noteSelection = null }) {
                        Text("取消", color = textColor)
                    }
                },
            )
        }

        // ---------------- 全文搜索：本章查找 ----------------
        if (showSearch) {
            val hits = remember(chapterText, searchQuery) {
                val q = searchQuery.trim()
                if (q.isEmpty()) emptyList() else buildList {
                    var i = chapterText.indexOf(q, ignoreCase = true)
                    while (i >= 0 && size < 100) {
                        add(i)
                        i = chapterText.indexOf(q, startIndex = i + q.length, ignoreCase = true)
                    }
                }
            }
            Box(Modifier.fillMaxSize().background(Color(0x33000000)).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null) { showSearch = false })
            Surface(
                Modifier.fillMaxWidth().fillMaxHeight(0.72f).align(Alignment.BottomCenter),
                color = dialogSurface, shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                shadowElevation = 10.dp,
            ) {
                Column(Modifier.fillMaxSize().padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("搜索本章", Modifier.weight(1f), color = textColor, fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold)
                        Text("关闭", color = subText, fontSize = 13.sp,
                            modifier = Modifier.clickable { showSearch = false }.padding(6.dp))
                    }
                    OutlinedTextField(
                        value = searchQuery, onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                        textStyle = TextStyle(color = textColor, fontSize = 14.sp),
                        placeholder = { Text("输入要查找的文字", color = lightText, fontSize = 14.sp) },
                        shape = RoundedCornerShape(20.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = lineColor, unfocusedBorderColor = lineColor,
                            focusedContainerColor = bgColor, unfocusedContainerColor = bgColor,
                        ),
                    )
                    Text("${hits.size} 处匹配", color = subText, fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineColor).padding(vertical = 6.dp))
                    if (hits.isNotEmpty()) {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            items(hits, key = { it }) { offset ->
                                val end = (offset + searchQuery.trim().length).coerceAtMost(chapterText.length)
                                val from = (offset - 24).coerceAtLeast(0)
                                val to = (end + 44).coerceAtMost(chapterText.length)
                                Column(Modifier.fillMaxWidth().clickable {
                                    val target = offset
                                    if (target < pageStart || target >= pageEnd) gotoOffset(target)
                                    showSearch = false
                                    chromeVisible = false
                                }.padding(vertical = 11.dp)) {
                                    Text(chapterText.substring(from, to).replace('\n', ' '),
                                        color = textColor, fontSize = 13.sp, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis)
                                    Text("第 ${offset + 1} 个字符", color = lightText, fontSize = 10.sp,
                                        modifier = Modifier.padding(top = 2.dp))
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(lineColor))
                            }
                        }
                    }
                }
            }
        }

        // ---------------- 点划线弹出的笔记面板 ----------------
        showAnnotationPopup?.let { a ->
            AlertDialog(
                onDismissRequest = { showAnnotationPopup = null },
                containerColor = dialogSurface,
                title = { Text("划线笔记", color = textColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                text = {
                    Column {
                        Text("“${a.quote}”", color = subText, fontSize = 13.sp, lineHeight = 20.sp)
                        if (a.hasNote) {
                            Surface(shape = RoundedCornerShape(10.dp),
                                color = accentColor.copy(alpha = 0.10f),
                                modifier = Modifier.padding(top = 10.dp)) {
                                Text(a.note, Modifier.fillMaxWidth().padding(10.dp),
                                    color = textColor, fontSize = 14.sp, lineHeight = 22.sp)
                            }
                        } else {
                            Text("还没有笔记，点下面「写笔记」补充。", color = lightText, fontSize = 12.sp,
                                modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                },
                confirmButton = {
                    Row {
                        TextButton(onClick = {
                            noteSelection = TextSelection(a.start, a.end)
                            editingAnnotation = a
                            noteDraft = a.note
                            showAnnotationPopup = null
                            showNoteEditor = true
                        }) { Text(if (a.hasNote) "改笔记" else "写笔记", color = textColor, fontSize = 13.sp) }
                        TextButton(onClick = {
                            annotationStore.remove(a.id)
                            annotations = annotations.filterNot { it.id == a.id }
                            showAnnotationPopup = null
                        }) { Text("删除划线", color = subText, fontSize = 13.sp) }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAnnotationPopup = null }) {
                        Text("关闭", color = subText, fontSize = 12.sp)
                    }
                },
            )
        }
    }
}

/** 阅读时长格式：不足 1 分钟显示「不足 1 分钟」，参考 Ui.duration。 */
private fun durationLabel(seconds: Long): String {
    if (seconds < 0) return ""
    if (seconds < 60) return "不足 1 分钟"
    val m = seconds / 60
    if (m < 60) return "$m 分钟"
    val h = m / 60
    val rest = m % 60
    return if (rest == 0L) "$h 小时" else "$h 小时 $rest 分"
}

/** 字体面板里的单行滑杆：左 − / 中数值与滑杆 / 右 +（对齐参考 SeekRow 的圆钮布局）。 */
@Composable
private fun TextStyleRow(
    label: String,
    valueText: String,
    unit: String,
    value: Float,
    min: Float,
    max: Float,
    step: Float,
    onChange: (Float) -> Unit,
) {
    val p = palette()
    val textColor = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(50), color = textColor.copy(alpha = 0.08f),
            modifier = Modifier.size(34.dp).clickable {
                onChange((value - step).coerceIn(min, max))
            },
        ) {
            Box(contentAlignment = Alignment.Center) { Text("−", color = textColor, fontSize = 17.sp) }
        }
        Column(Modifier.width(54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = textColor.copy(alpha = 0.56f), fontSize = 10.5.sp)
            Text(valueText, color = textColor, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = { raw ->
                val stepped = if (step <= 0f) raw else ((raw - min) / step).toInt() * step + min
                onChange(stepped.coerceIn(min, max))
            },
            valueRange = min..max,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = textColor, activeTrackColor = textColor,
                inactiveTrackColor = textColor.copy(alpha = 0.14f),
            ),
        )
        Surface(
            shape = RoundedCornerShape(50), color = textColor.copy(alpha = 0.08f),
            modifier = Modifier.size(34.dp).clickable {
                onChange((value + step).coerceIn(min, max))
            },
        ) {
            Box(contentAlignment = Alignment.Center) { Text("+", color = textColor, fontSize = 17.sp) }
        }
    }
}
