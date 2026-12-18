package com.diary.lite

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.snapshotFlow

/** Namespaced key stored in the legacy Annotation.diaryUuid column. */
fun bookAnnotationKey(bookId: String, chapterIndex: Int): String = "book:$bookId:chapter:$chapterIndex"

private enum class BookPageTheme { WHITE, SEPIA, NIGHT, DARK }


private fun writeAnnotationToBookDiary(
    context: android.content.Context,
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
        val updated = existing.copy(content = existing.content.trimEnd() + "\n\n" + body,
            updateTime = System.currentTimeMillis())
        val idx = all.indexOfFirst { it.uuid == existing.uuid }
        all[idx] = updated
    }
    diaryStore.save(all)
}

/** EPUB/TXT reader: chapter-local offsets keep each book's annotations independent from diary notes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookReaderScreen(
    book: Book,
    bookStore: BookStore,
    annotationStore: AnnotationStore,
    onDismiss: () -> Unit,
) {
    val p = palette()
    val context = LocalContext.current
    val readerPrefs = remember(context) { context.getSharedPreferences("book_reader", android.content.Context.MODE_PRIVATE) }
    val chapterCount = book.chapters.size
    val initialChapter = if (chapterCount == 0) 0 else book.lastReadChapter.coerceIn(0, chapterCount - 1)
    var chapterIndex by remember(book.id) { mutableIntStateOf(initialChapter) }
    var textSize by remember(book.id) { mutableFloatStateOf(readerPrefs.getFloat("textSize", 20f)) }
    var lineSpacing by remember(book.id) { mutableFloatStateOf(readerPrefs.getFloat("lineSpacing", 1.85f)) }
    val systemDark = isSystemInDarkTheme()
    var pageTheme by remember {
        mutableStateOf(runCatching { BookPageTheme.valueOf(readerPrefs.getString("theme", "WHITE")!!) }
            .getOrDefault(if (systemDark) BookPageTheme.DARK else BookPageTheme.WHITE))
    }
    var chromeVisible by remember(book.id) { mutableStateOf(true) }
    var closing by remember(book.id) { mutableStateOf(false) }
    var showContents by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showNoteEditor by remember { mutableStateOf(false) }
    var showAnnotationPopup by remember { mutableStateOf<Annotation?>(null) }
    var noteDraft by remember { mutableStateOf("") }
    var noteSelection by remember { mutableStateOf<TextSelection?>(null) }
    var editingAnnotation by remember { mutableStateOf<Annotation?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var dragProgress by remember { mutableFloatStateOf(-1f) }
    var scrubChapter by remember { mutableIntStateOf(-1) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var pendingScrollFraction by remember { mutableStateOf<Float?>(null) }

    val annotationKey = remember(book.id, chapterIndex) { bookAnnotationKey(book.id, chapterIndex) }
    var annotations by remember(annotationKey) {
        mutableStateOf(annotationStore.forDiary(annotationKey))
    }
    val chapterText by produceState(initialValue = "", book.id, chapterIndex) {
        value = withContext(Dispatchers.IO) {
            bookStore.readChapter(book.id, chapterIndex).orEmpty()
        }
    }
    val pageBackground = when (pageTheme) {
        BookPageTheme.WHITE -> Color(0xFFFFFFFF)
        BookPageTheme.SEPIA -> Color(0xFFF2E8D6)
        BookPageTheme.NIGHT -> Color(0xFF25282E)
        BookPageTheme.DARK -> Color(0xFF111315)
    }
    val pageText = when (pageTheme) {
        BookPageTheme.WHITE -> Color(0xFF24262B)
        BookPageTheme.SEPIA -> Color(0xFF43382B)
        BookPageTheme.NIGHT -> Color(0xFFE0DED8)
        BookPageTheme.DARK -> Color(0xFFE6E1D7)
    }
    // 强调色：纸白/护眼用墨青，夜间/深色用柔和的浅青，保证深色下不刺眼
    val pageAccent = if (pageTheme == BookPageTheme.WHITE || pageTheme == BookPageTheme.SEPIA)
        Color(0xFF118A6E) else Color(0xFF8FD3C4)
    // 弹窗面：纸白/护眼用纯白或近白卡面，夜间/深色用比底略亮的卡片面，层次更清楚
    val dialogSurface = when (pageTheme) {
        BookPageTheme.WHITE -> Color(0xFFFFFFFF)
        BookPageTheme.SEPIA -> Color(0xFFFBF6EC)
        BookPageTheme.NIGHT -> Color(0xFF2E323A)
        BookPageTheme.DARK -> Color(0xFF1C1F24)
    }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    var progressReady by remember(book.id, chapterIndex) { mutableStateOf(false) }
    val chapterCountSafe = chapterCount.coerceAtLeast(1)
    val scrollFraction = if (scrollState.maxValue <= 0) 0f else
        (scrollState.value.toFloat() / scrollState.maxValue).coerceIn(0f, 1f)
    // 全书真实阅读比例：第 1 章开头 0%，最后一章读完 100%
    val bookFraction = ((chapterIndex + scrollFraction) / chapterCountSafe).coerceIn(0f, 1f)
    val bookPercent = (bookFraction * 100).toInt().coerceIn(0, 100)
    val sliderProgress = if (dragProgress >= 0f) dragProgress else bookFraction
    fun currentCharOffset(): Int = if (scrollState.maxValue <= 0) 0 else
        (chapterText.length * scrollState.value.toFloat() / scrollState.maxValue)
            .toInt().coerceIn(0, chapterText.length)
    fun closeReader() {
        if (closing) return
        closing = true
        val savedChapter = chapterIndex
        val offset = currentCharOffset()
        scope.launch {
            withContext(Dispatchers.IO) { bookStore.saveProgress(book.id, savedChapter, offset) }
            onDismiss()
        }
    }
    fun setReaderTheme(theme: BookPageTheme) {
        pageTheme = theme
        readerPrefs.edit().putString("theme", theme.name).apply()
    }
    LaunchedEffect(textSize) { readerPrefs.edit().putFloat("textSize", textSize).apply() }
    LaunchedEffect(lineSpacing) { readerPrefs.edit().putFloat("lineSpacing", lineSpacing).apply() }
    val renderedContent = remember(chapterText, annotations) {
        buildAnnotatedString {
            append(chapterText)
            annotations.filter { Annotations.isAnchorValid(it, chapterText) }.forEach { annotation ->
                addStyle(
                    SpanStyle(
                        background = Color(0x66F4D35E),
                        textDecoration = TextDecoration.Underline,
                    ),
                    annotation.start,
                    annotation.end,
                )
            }
        }
    }
    var fieldValue by remember(book.id, chapterIndex, chapterText) {
        mutableStateOf(TextFieldValue(renderedContent))
    }
    LaunchedEffect(renderedContent) {
        fieldValue = TextFieldValue(renderedContent, selection = fieldValue.selection)
    }

    // Restore a seek request first, otherwise restore the saved position after chapter layout.
    LaunchedEffect(book.id, chapterIndex, chapterText, pendingScrollFraction) {
        if (chapterText.isNotBlank()) {
            androidx.compose.runtime.withFrameNanos { }
            val seekFraction = pendingScrollFraction
            val fraction = if (seekFraction != null) seekFraction else {
                val savedOffset = if (chapterIndex == book.lastReadChapter) book.lastReadOffset else 0
                savedOffset.toFloat() / chapterText.length.coerceAtLeast(1)
            }
            scrollState.scrollTo((scrollState.maxValue * fraction.coerceIn(0f, 1f)).toInt())
            if (seekFraction != null) pendingScrollFraction = null
            progressReady = true
        }
    }
    LaunchedEffect(book.id, chapterIndex, chapterText, scrollState) {
        snapshotFlow { scrollState.value to scrollState.maxValue }
            .distinctUntilChanged()
            .debounce(500)
            .map { (position, max) ->
                if (max <= 0) 0 else (chapterText.length * position.toFloat() / max).toInt()
            }
            .collect { offset ->
                if (progressReady) withContext(Dispatchers.IO) {
                    bookStore.saveProgress(book.id, chapterIndex, offset)
                }
            }
    }

    fun persistAnnotations(next: List<Annotation>) {
        annotations = next
        annotationStore.save(next + annotationStore.loadAll().filterNot { it.diaryUuid == annotationKey })
    }

    BackHandler(enabled = !closing, onBack = { closeReader() })

    Scaffold(
        containerColor = pageBackground,
        topBar = {
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn() + slideInVertically { -it / 3 },
                exit = fadeOut() + slideOutVertically { -it / 3 },
            ) {
                Column(Modifier.background(pageBackground)) {
                    Row(
                        Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { closeReader() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回书架", tint = pageText)
                        }
                        Column(Modifier.weight(1f).padding(start = 2.dp)) {
                            Text(book.title, color = pageText, fontSize = 14.sp, maxLines = 1,
                                fontWeight = FontWeight.Medium)
                            Text(book.chapters.getOrNull(chapterIndex)?.title.orEmpty(),
                                color = pageText.copy(alpha = 0.58f), fontSize = 10.sp, maxLines = 1)
                        }
                        IconButton(onClick = { showContents = true }) {
                            Icon(Icons.Default.List, "目录", tint = pageText)
                        }
                        IconButton(onClick = { showNotes = true }) {
                            Icon(Icons.Default.Notes, "笔记", tint = pageText)
                        }
                        IconButton(onClick = { searchQuery = ""; showSearch = true }) {
                            Icon(Icons.Default.Search, "搜索本章", tint = pageText)
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.FormatSize, "阅读设置", tint = pageText)
                        }
                    }
                    HorizontalDivider(color = pageText.copy(alpha = 0.08f))
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = chromeVisible && chapterCount > 0,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
            ) {
                Column(Modifier.fillMaxWidth().background(pageBackground)) {
                    HorizontalDivider(color = pageText.copy(alpha = 0.08f))
                    Row(
                        Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("第 ${chapterIndex + 1} 章 / 共 $chapterCount 章",
                            color = pageText.copy(alpha = 0.62f), fontSize = 11.sp)
                        Text("全书 $bookPercent%", color = pageAccent, fontSize = 11.sp)
                    }
                    Slider(
                        value = sliderProgress.coerceIn(0f, 1f),
                        onValueChange = { progress ->
                            dragProgress = progress.coerceIn(0f, 1f)
                            val chapterPosition = dragProgress * chapterCount
                            scrubChapter = if (dragProgress >= 1f) chapterCount - 1 else chapterPosition.toInt().coerceIn(0, chapterCount - 1)
                            scrubFraction = if (dragProgress >= 1f) 1f else (chapterPosition - scrubChapter).coerceIn(0f, 1f)
                        },
                        onValueChangeFinished = {
                            if (scrubChapter >= 0) {
                                chapterIndex = scrubChapter
                                pendingScrollFraction = scrubFraction
                            }
                            scrubChapter = -1
                            dragProgress = -1f
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).height(28.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = pageAccent,
                            activeTrackColor = pageAccent,
                            inactiveTrackColor = pageText.copy(alpha = 0.16f),
                        ),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = { if (chapterIndex > 0) chapterIndex-- }, enabled = chapterIndex > 0) {
                            Text("上一章", color = pageText.copy(alpha = if (chapterIndex > 0) 0.8f else 0.35f))
                        }
                        Text(book.chapters.getOrNull(chapterIndex)?.title.orEmpty().take(12),
                            color = pageText.copy(alpha = 0.5f), fontSize = 11.sp, maxLines = 1)
                        TextButton(onClick = { if (chapterIndex < chapterCount - 1) chapterIndex++ },
                            enabled = chapterIndex < chapterCount - 1) {
                            Text("下一章", color = pageText.copy(alpha = if (chapterIndex < chapterCount - 1) 0.8f else 0.35f))
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (chapterCount == 0) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("这本书没有可阅读的章节", color = p.sub)
            }
        } else if (chapterText.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = p.primary)
            }
        } else {
            val selection = fieldValue.selection
            val selected = TextSelection(selection.min, selection.max).normalize(chapterText)
            Box(Modifier.fillMaxSize().padding(padding)) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(scrollState)
                        .padding(horizontal = 28.dp, vertical = 22.dp),
                ) {
                    Text(
                        "${chapterIndex + 1} / $chapterCount",
                        color = pageText.copy(alpha = 0.48f),
                        fontSize = 12.sp,
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        book.chapters[chapterIndex].title,
                        color = pageText,
                        fontSize = 24.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.3.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.width(26.dp).height(3.dp)
                            .background(pageAccent.copy(alpha = 0.9f), RoundedCornerShape(2.dp))
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = pageAccent.copy(alpha = 0.09f),
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        Text(
                            "长按正文选中文字，添加划线或笔记",
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            color = pageAccent,
                            fontSize = 12.sp,
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = { fieldValue = TextFieldValue(renderedContent, selection = it.selection) },
                        readOnly = true,
                        textStyle = TextStyle(
                            color = pageText,
                            fontSize = textSize.sp,
                            lineHeight = (textSize * lineSpacing).sp,
                            fontFamily = Fonts.cn,
                            textAlign = TextAlign.Justify,
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(p.primary),
                        modifier = Modifier.fillMaxWidth().pointerInput(book.id, chapterIndex) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var moved = false
                                var tapped = false
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                    val changes = event.changes
                                    if (changes.any { it.positionChange().getDistance() > viewConfiguration.touchSlop }) moved = true
                                    val up = changes.firstOrNull { it.changedToUpIgnoreConsumed() }
                                    if (up != null) {
                                        tapped = up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                                        break
                                    }
                                    if (changes.none { it.pressed }) break
                                }
                                if (!moved && tapped) {
                                    chromeVisible = !chromeVisible
                                }
                            }
                        },
                        decorationBox = { inner ->
                            Box {
                                if (chapterText.isBlank()) Text("（本章没有文字内容）", color = pageText.copy(alpha = 0.6f), fontSize = textSize.sp)
                                inner()
                            }
                        },
                    )
                    Spacer(Modifier.height(42.dp))
                    Text(
                        "— ${book.chapters[chapterIndex].title} —",
                        Modifier.fillMaxWidth(),
                        color = pageText.copy(alpha = 0.45f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (chapterIndex < chapterCount - 1) {
                        Spacer(Modifier.height(18.dp))
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = pageAccent.copy(alpha = 0.10f),
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                "下一章 →",
                                Modifier.clickable { chapterIndex++ }.padding(horizontal = 26.dp, vertical = 11.dp),
                                color = pageAccent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Spacer(Modifier.height(110.dp))
                }
                if (selected != null) {
                    val accentText = if (pageTheme == BookPageTheme.WHITE || pageTheme == BookPageTheme.SEPIA) {
                        Color.White
                    } else Color(0xFF19231F)
                    Surface(
                        Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp)
                            .fillMaxWidth().widthIn(max = 480.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = dialogSurface,
                        contentColor = pageText,
                        shadowElevation = 10.dp,
                        tonalElevation = 4.dp,
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("已选中 ${selected.end - selected.start} 个字", fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold, color = pageText)
                                    Text("添加后可在日记页的「标注」中查看", fontSize = 10.sp,
                                        color = pageText.copy(alpha = 0.58f), modifier = Modifier.padding(top = 2.dp))
                                }
                                TextButton(onClick = { fieldValue = fieldValue.copy(selection = TextRange.Zero) }) {
                                    Text("取消", color = pageText.copy(alpha = 0.65f), fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val annotation = Annotation(
                                            diaryUuid = annotationKey,
                                            start = selected.start,
                                            end = selected.end,
                                            quote = chapterText.substring(selected.start, selected.end),
                                        )
                                        if (annotations.none { it.start == selected.start && it.end == selected.end }) {
                                            persistAnnotations(annotations + annotation)
                                        }
                                        fieldValue = fieldValue.copy(selection = TextRange.Zero)
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(13.dp),
                                ) { Text("添加划线", fontSize = 13.sp, color = pageAccent) }
                                Button(
                                    onClick = {
                                        editingAnnotation = annotations.firstOrNull {
                                            it.start == selected.start && it.end == selected.end
                                        }
                                        noteSelection = selected
                                        noteDraft = editingAnnotation?.note.orEmpty()
                                        showNoteEditor = true
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(13.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = pageAccent, contentColor = accentText),
                                ) { Text("写笔记", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                            }
                        }
                    }
                }
            }
        }
    }
    val searchHits = remember(chapterText, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) emptyList() else buildList {
            var offset = chapterText.indexOf(query, ignoreCase = true)
            while (offset >= 0 && size < 100) {
                add(offset)
                offset = chapterText.indexOf(query, startIndex = offset + query.length, ignoreCase = true)
            }
        }
    }
    LaunchedEffect(book.id, chromeVisible, fieldValue.selection) {
        if (chromeVisible && fieldValue.selection.collapsed) {
            delay(3500)
            chromeVisible = false
        }
    }

    // 点按正文：折叠选区落在某条划线内，就弹出该划线的笔记
    LaunchedEffect(fieldValue.selection) {
        val sel = fieldValue.selection
        if (sel.collapsed && chapterText.isNotBlank()) {
            val hit = annotations.firstOrNull {
                Annotations.isAnchorValid(it, chapterText) && sel.start >= it.start && sel.start < it.end
            }
            if (hit != null) {
                showAnnotationPopup = hit
            }
        }
    }

    if (showSearch) Dialog(
        onDismissRequest = { showSearch = false },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            Modifier.fillMaxWidth(0.9f).widthIn(max = 520.dp).fillMaxHeight(0.72f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = dialogSurface),
        ) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("搜索本章", Modifier.weight(1f), color = pageText, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { showSearch = false }) { Text("关闭", color = pageText) }
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("输入要查找的文字") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = pageText,
                        unfocusedTextColor = pageText,
                        focusedBorderColor = pageAccent,
                        unfocusedBorderColor = pageText.copy(alpha = 0.34f),
                        focusedLabelColor = pageAccent,
                        unfocusedLabelColor = pageText.copy(alpha = 0.62f),
                    ),
                )
                Spacer(Modifier.height(12.dp))
                Text("${searchHits.size} 处匹配", color = pageText.copy(alpha = 0.62f), fontSize = 12.sp)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = pageText.copy(alpha = 0.12f))
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(searchHits, key = { it }) { offset ->
                        val end = (offset + searchQuery.length).coerceAtMost(chapterText.length)
                        val startContext = (offset - 24).coerceAtLeast(0)
                        val endContext = (end + 44).coerceAtMost(chapterText.length)
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                fieldValue = fieldValue.copy(selection = TextRange(offset, end))
                                showSearch = false
                                chromeVisible = true
                                scope.launch {
                                    val fraction = offset.toFloat() / chapterText.length.coerceAtLeast(1)
                                    scrollState.animateScrollTo((scrollState.maxValue * fraction).toInt())
                                }
                            }.padding(vertical = 11.dp),
                        ) {
                            Text(
                                chapterText.substring(startContext, endContext).replace('\n', ' '),
                                color = pageText,
                                fontSize = 13.sp,
                                maxLines = 2,
                            )
                            Text("第 ${offset + 1} 个字符", color = pageText.copy(alpha = 0.55f), fontSize = 10.sp)
                        }
                        HorizontalDivider(color = pageText.copy(alpha = 0.1f))
                    }
                }
            }
        }
    }

    if (showContents) Dialog(
        onDismissRequest = { showContents = false },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            Modifier.fillMaxWidth(0.9f).widthIn(max = 520.dp).fillMaxHeight(0.82f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = dialogSurface),
        ) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("目录", color = pageText, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        Text("${book.chapters.size} 章", color = pageText.copy(alpha = 0.62f), fontSize = 12.sp)
                    }
                    TextButton(onClick = { showContents = false }) { Text("关闭", color = pageText) }
                }
                HorizontalDivider(color = pageText.copy(alpha = 0.12f))
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(book.chapters.indices.toList(), key = { it }) { index ->
                        val active = index == chapterIndex
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                chapterIndex = index
                                showContents = false
                            }.background(if (active) pageAccent.copy(alpha = 0.14f) else Color.Transparent, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 13.dp),
                        ) {
                            Text(
                                book.chapters[index].title,
                                color = if (active) pageAccent else pageText,
                                fontSize = 14.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            if (index == book.lastReadChapter && book.lastReadOffset > 0) {
                                Text("上次读到这里", color = pageText.copy(alpha = 0.58f), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNotes) Dialog(
        onDismissRequest = { showNotes = false },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            Modifier.fillMaxWidth(0.9f).widthIn(max = 520.dp).fillMaxHeight(0.78f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = dialogSurface),
        ) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("本章划线和笔记", color = pageText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(book.chapters.getOrNull(chapterIndex)?.title.orEmpty(), color = pageText.copy(alpha = 0.62f), fontSize = 12.sp)
                    }
                    TextButton(onClick = { showNotes = false }) { Text("关闭", color = pageText) }
                }
                HorizontalDivider(color = pageText.copy(alpha = 0.12f))
                if (annotations.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("选中正文即可添加划线或笔记", color = pageText.copy(alpha = 0.68f), fontSize = 13.sp)
                    }
                } else LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(annotations, key = { it.id }) { annotation ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f).padding(8.dp)) {
                                Text(
                                    annotation.quote,
                                    Modifier.clickable {
                                        fieldValue = fieldValue.copy(selection = TextRange(annotation.start, annotation.end))
                                        showNotes = false
                                    },
                                    color = pageText,
                                    fontSize = 13.sp,
                                    maxLines = 3,
                                )
                                if (annotation.hasNote) Text(annotation.note, color = pageText.copy(alpha = 0.68f), fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = {
                                            editingAnnotation = annotation
                                            noteSelection = TextSelection(annotation.start, annotation.end)
                                            noteDraft = annotation.note
                                            showNotes = false
                                            showNoteEditor = true
                                        },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    ) {
                                        Text(if (annotation.hasNote) "修改笔记" else "给这条划线写笔记",
                                            color = pageAccent, fontSize = 11.sp)
                                    }
                                }
                            }
                            TextButton(onClick = {
                                annotationStore.remove(annotation.id)
                                annotations = annotations.filterNot { it.id == annotation.id }
                            }) {
                                Text("删除", color = pageText.copy(alpha = 0.68f), fontSize = 11.sp)
                            }
                        }
                        HorizontalDivider(color = pageText.copy(alpha = 0.12f))
                    }
                }
            }
        }
    }

    if (showSettings) Dialog(
        onDismissRequest = { showSettings = false },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Card(
                Modifier.fillMaxWidth().widthIn(max = 560.dp),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                colors = CardDefaults.cardColors(containerColor = dialogSurface),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("阅读设置", Modifier.weight(1f), color = pageText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("完成", color = pageAccent, fontSize = 13.sp,
                            modifier = Modifier.clickable { showSettings = false }.padding(6.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    // 页面底色：四个色块（纸白/护眼/夜间/深色）
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(
                                BookPageTheme.WHITE to "纸白",
                                BookPageTheme.SEPIA to "护眼",
                                BookPageTheme.NIGHT to "夜间",
                                BookPageTheme.DARK to "深色",
                            ).forEach { (theme, label) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier.size(38.dp).background(
                                            when (theme) {
                                                BookPageTheme.WHITE -> Color(0xFFFFFFFF)
                                                BookPageTheme.SEPIA -> Color(0xFFF2E8D6)
                                                BookPageTheme.NIGHT -> Color(0xFF25282E)
                                                BookPageTheme.DARK -> Color(0xFF111315)
                                            },
                                            RoundedCornerShape(10.dp)
                                        ).border(
                                            width = if (pageTheme == theme) 2.dp else 1.dp,
                                            color = if (pageTheme == theme) pageAccent else pageText.copy(alpha = 0.25f),
                                            shape = RoundedCornerShape(10.dp)
                                        ).clickable { setReaderTheme(theme) }
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    Text(label, color = if (pageTheme == theme) pageAccent else pageText.copy(alpha = 0.7f),
                                        fontSize = 10.sp)
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("A−", color = pageText.copy(alpha = 0.75f), fontSize = 13.sp,
                                    modifier = Modifier.clickable { textSize = (textSize - 1f).coerceIn(16f, 30f) }.padding(6.dp))
                                Text("${textSize.toInt()}", color = pageText, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
                                Text("A+", color = pageText.copy(alpha = 0.75f), fontSize = 15.sp,
                                    modifier = Modifier.clickable { textSize = (textSize + 1f).coerceIn(16f, 30f) }.padding(6.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("行距", color = pageText.copy(alpha = 0.75f), fontSize = 12.sp)
                                Text("−", color = pageText.copy(alpha = 0.75f), fontSize = 14.sp,
                                    modifier = Modifier.clickable { lineSpacing = (lineSpacing - 0.1f).coerceIn(1.45f, 2.2f) }.padding(6.dp))
                                Text("+", color = pageText.copy(alpha = 0.75f), fontSize = 14.sp,
                                    modifier = Modifier.clickable { lineSpacing = (lineSpacing + 0.1f).coerceIn(1.45f, 2.2f) }.padding(6.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = pageText.copy(alpha = 0.08f))
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("当前：${when (pageTheme) {
                            BookPageTheme.WHITE -> "纸白"
                            BookPageTheme.SEPIA -> "护眼"
                            BookPageTheme.NIGHT -> "夜间"
                            BookPageTheme.DARK -> "深色"
                        }}", color = pageText.copy(alpha = 0.5f), fontSize = 11.sp)
                        Text("字号 ${textSize.toInt()} · 行距 ${"%.2f".format(lineSpacing)}", color = pageText.copy(alpha = 0.5f), fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }

    if (showNoteEditor && noteSelection != null) MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(surface = dialogSurface, onSurface = pageText),
    ) { AlertDialog(
        onDismissRequest = { showNoteEditor = false; editingAnnotation = null },
        title = { Text(if (editingAnnotation == null) "添加笔记（保存后同步到日记）" else "修改笔记（同步到日记）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val selected = noteSelection!!
                Text(chapterText.substring(selected.start, selected.end), color = pageText.copy(alpha = 0.68f), fontSize = 13.sp)
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text("写下此刻的想法") },
                    minLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = pageText,
                        unfocusedTextColor = pageText,
                        focusedBorderColor = pageAccent,
                        unfocusedBorderColor = pageText.copy(alpha = 0.34f),
                        focusedLabelColor = pageAccent,
                        unfocusedLabelColor = pageText.copy(alpha = 0.62f),
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val selected = noteSelection!!
                val editing = editingAnnotation
                val next = if (editing == null) {
                    annotations + Annotation(
                        diaryUuid = annotationKey,
                        start = selected.start,
                        end = selected.end,
                        quote = chapterText.substring(selected.start, selected.end),
                        note = noteDraft.trim(),
                    )
                } else annotations.map { annotation ->
                    if (annotation.id == editing.id) annotation.copy(note = noteDraft.trim()) else annotation
                }
                persistAnnotations(next)
                val savedNote = noteDraft.trim()
                val savedQuote = chapterText.substring(selected.start, selected.end)
                if (savedNote.isNotBlank() || editing != null) {
                    writeAnnotationToBookDiary(context, book, chapterIndex, chapterText, savedNote, savedQuote)
                }
                showNoteEditor = false
                editingAnnotation = null
                fieldValue = fieldValue.copy(selection = TextRange.Zero)
            }) { Text("保存", color = pageText) }
        },
        dismissButton = { TextButton(onClick = { showNoteEditor = false; editingAnnotation = null }) { Text("取消", color = pageText) } },
    ) }

    // 点划线弹出的笔记面板
    showAnnotationPopup?.let { a ->
        Dialog(
            onDismissRequest = { showAnnotationPopup = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Card(
                Modifier.fillMaxWidth(0.88f).widthIn(max = 480.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = dialogSurface),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("划线笔记", color = pageText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text("“${a.quote}”", color = pageText.copy(alpha = 0.75f), fontSize = 13.sp, lineHeight = 20.sp)
                    if (a.hasNote) {
                        Spacer(Modifier.height(8.dp))
                        Surface(shape = RoundedCornerShape(10.dp), color = pageAccent.copy(alpha = 0.10f)) {
                            Text(a.note, Modifier.fillMaxWidth().padding(10.dp),
                                color = pageText, fontSize = 14.sp, lineHeight = 22.sp)
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        Text("还没有笔记，点下面「写笔记」补充。", color = pageText.copy(alpha = 0.55f), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val s0 = TextSelection(a.start, a.end).normalize(chapterText)
                                if (s0 != null) {
                                    editingAnnotation = a
                                    noteSelection = s0
                                    noteDraft = a.note
                                    showNoteEditor = true
                                    showAnnotationPopup = null
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text(if (a.hasNote) "改笔记" else "写笔记", color = pageAccent, fontSize = 13.sp) }
                        TextButton(
                            onClick = {
                                annotationStore.remove(a.id)
                                annotations = annotations.filterNot { it.id == a.id }
                                showAnnotationPopup = null
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("删除划线", color = pageText.copy(alpha = 0.7f), fontSize = 13.sp) }
                    }
                    TextButton(
                        onClick = { showAnnotationPopup = null },
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("关闭", color = pageText.copy(alpha = 0.6f), fontSize = 12.sp) }
                }
            }
        }
    }
}
