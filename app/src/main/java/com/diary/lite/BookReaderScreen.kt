package com.diary.lite

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.snapshotFlow

/** Namespaced key stored in the legacy Annotation.diaryUuid column. */
fun bookAnnotationKey(bookId: String, chapterIndex: Int): String = "book:$bookId:chapter:$chapterIndex"

private enum class BookPageTheme { PAPER, SEPIA, DARK }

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
    val chapterCount = book.chapters.size
    val initialChapter = if (chapterCount == 0) 0 else book.lastReadChapter.coerceIn(0, chapterCount - 1)
    var chapterIndex by remember(book.id) { mutableIntStateOf(initialChapter) }
    var textSize by remember(book.id) { mutableFloatStateOf(20f) }
    var pageTheme by remember(book.id) { mutableStateOf(BookPageTheme.PAPER) }
    var showContents by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showNoteEditor by remember { mutableStateOf(false) }
    var noteDraft by remember { mutableStateOf("") }
    var noteSelection by remember { mutableStateOf<TextSelection?>(null) }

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
        BookPageTheme.PAPER -> Color(0xFFFCFAF5)
        BookPageTheme.SEPIA -> Color(0xFFF2E8D6)
        BookPageTheme.DARK -> Color(0xFF1B1D21)
    }
    val pageText = when (pageTheme) {
        BookPageTheme.PAPER -> Color(0xFF292923)
        BookPageTheme.SEPIA -> Color(0xFF43382B)
        BookPageTheme.DARK -> Color(0xFFE6E1D7)
    }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    var progressReady by remember(book.id, chapterIndex) { mutableStateOf(false) }
    val scrollFraction = if (scrollState.maxValue <= 0) 0f else
        scrollState.value.toFloat() / scrollState.maxValue
    val bookPercent = if (chapterCount == 0) 0 else
        (((chapterIndex + scrollFraction) * 100f) / chapterCount).toInt().coerceIn(0, 100)
    fun currentCharOffset(): Int = if (scrollState.maxValue <= 0) 0 else
        (chapterText.length * scrollState.value.toFloat() / scrollState.maxValue)
            .toInt().coerceIn(0, chapterText.length)
    fun closeReader() {
        val offset = currentCharOffset()
        scope.launch(Dispatchers.IO) { bookStore.saveProgress(book.id, chapterIndex, offset) }
        onDismiss()
    }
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

    // Restore the stored character offset after the new chapter has been measured.
    LaunchedEffect(book.id, chapterIndex, chapterText) {
        if (chapterText.isNotBlank()) {
            androidx.compose.runtime.withFrameNanos { }
            val savedOffset = if (chapterIndex == book.lastReadChapter) book.lastReadOffset else 0
            val fraction = savedOffset.toFloat() / chapterText.length.coerceAtLeast(1)
            scrollState.scrollTo((scrollState.maxValue * fraction.coerceIn(0f, 1f)).toInt())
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

    BackHandler(onBack = { closeReader() })

    Scaffold(
        containerColor = pageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(book.title, color = pageText, fontSize = 15.sp, maxLines = 1)
                        Text(
                            book.author.ifBlank { book.format.name },
                            color = pageText.copy(alpha = 0.62f),
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { closeReader() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回书架", tint = pageText)
                    }
                },
                actions = {
                    IconButton(onClick = { showContents = true }) {
                        Icon(Icons.Default.List, "目录", tint = pageText)
                    }
                    IconButton(onClick = { showNotes = true }) {
                        Icon(Icons.Default.Notes, "划线和笔记", tint = pageText)
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.FormatSize, "阅读设置", tint = pageText)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = pageBackground),
            )
        },
        bottomBar = {
            if (chapterCount > 0) Row(
                Modifier.fillMaxWidth().background(pageBackground).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = { if (chapterIndex > 0) chapterIndex-- }, enabled = chapterIndex > 0) {
                    Text("上一章")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${chapterIndex + 1} / $chapterCount", color = pageText, fontSize = 12.sp)
                    Text("$bookPercent%", color = p.sub, fontSize = 10.sp)
                }
                TextButton(onClick = { if (chapterIndex < chapterCount - 1) chapterIndex++ }, enabled = chapterIndex < chapterCount - 1) {
                    Text("下一章")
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
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(scrollState)
                    .padding(horizontal = 25.dp, vertical = 20.dp),
            ) {
                Text(
                    book.chapters[chapterIndex].title,
                    color = pageText.copy(alpha = 0.58f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(26.dp))
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { fieldValue = TextFieldValue(renderedContent, selection = it.selection) },
                    readOnly = true,
                    textStyle = TextStyle(
                        color = pageText,
                        fontSize = textSize.sp,
                        lineHeight = (textSize * 1.9f).sp,
                        fontFamily = Fonts.cn,
                        textAlign = TextAlign.Start,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(p.primary),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box {
                            if (chapterText.isBlank()) Text("（本章没有文字内容）", color = p.sub, fontSize = textSize.sp)
                            inner()
                        }
                    },
                )
                Spacer(Modifier.height(32.dp))
                Text(
                    "— ${book.chapters[chapterIndex].title} —",
                    Modifier.fillMaxWidth(),
                    color = pageText.copy(alpha = 0.5f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
                val selection = fieldValue.selection
                val selected = TextSelection(selection.min, selection.max).normalize(chapterText)
                if (selected != null) {
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            "划线",
                            Modifier.clickable {
                                val annotation = Annotation(
                                    diaryUuid = annotationKey,
                                    start = selected.start,
                                    end = selected.end,
                                    quote = chapterText.substring(selected.start, selected.end),
                                )
                                persistAnnotations(annotations + annotation)
                                fieldValue = fieldValue.copy(selection = TextRange.Zero)
                            }.background(Color(0xFFEADFAE), RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                            color = Color(0xFF5D4B16),
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "写笔记",
                            Modifier.clickable {
                                noteSelection = selected
                                noteDraft = ""
                                showNoteEditor = true
                            }.background(p.primary, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                            color = p.onPrimary,
                            fontSize = 13.sp,
                        )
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
            colors = CardDefaults.cardColors(containerColor = p.card),
        ) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("目录", color = p.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        Text("${book.chapters.size} 章", color = p.sub, fontSize = 12.sp)
                    }
                    TextButton(onClick = { showContents = false }) { Text("关闭") }
                }
                HorizontalDivider(color = p.divider)
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(book.chapters.indices.toList(), key = { it }) { index ->
                        val active = index == chapterIndex
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                chapterIndex = index
                                showContents = false
                            }.background(if (active) p.primarySoft else Color.Transparent, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 13.dp),
                        ) {
                            Text(
                                book.chapters[index].title,
                                color = if (active) p.primaryDark else p.text,
                                fontSize = 14.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            if (index == book.lastReadChapter && book.lastReadOffset > 0) {
                                Text("上次读到这里", color = p.sub, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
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
            colors = CardDefaults.cardColors(containerColor = p.card),
        ) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("本章划线和笔记", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(book.chapters.getOrNull(chapterIndex)?.title.orEmpty(), color = p.sub, fontSize = 12.sp)
                    }
                    TextButton(onClick = { showNotes = false }) { Text("关闭") }
                }
                HorizontalDivider(color = p.divider)
                if (annotations.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("选中正文即可添加划线或笔记", color = p.sub, fontSize = 13.sp)
                    }
                } else LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(annotations, key = { it.id }) { annotation ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f).clickable {
                                fieldValue = fieldValue.copy(selection = TextRange(annotation.start, annotation.end))
                                showNotes = false
                            }.padding(8.dp)) {
                                Text(annotation.quote, color = p.text, fontSize = 13.sp, maxLines = 3)
                                if (annotation.hasNote) Text(annotation.note, color = p.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                            }
                            IconButton(onClick = {
                                annotationStore.remove(annotation.id)
                                annotations = annotations.filterNot { it.id == annotation.id }
                            }) {
                                Icon(Icons.Default.DeleteOutline, "删除标注", tint = p.sub)
                            }
                        }
                        HorizontalDivider(color = p.divider)
                    }
                }
            }
        }
    }

    if (showSettings) AlertDialog(
        onDismissRequest = { showSettings = false },
        title = { Text("阅读设置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("字号 ${textSize.toInt()}", color = p.text)
                Slider(value = textSize, onValueChange = { textSize = it }, valueRange = 16f..30f, steps = 6)
                Text("页面底色", color = p.text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(BookPageTheme.PAPER to "纸白", BookPageTheme.SEPIA to "护眼", BookPageTheme.DARK to "夜间").forEach { (theme, label) ->
                        FilterChip(
                            selected = pageTheme == theme,
                            onClick = { pageTheme = theme },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showSettings = false }) { Text("完成") } },
    )

    if (showNoteEditor && noteSelection != null) AlertDialog(
        onDismissRequest = { showNoteEditor = false },
        title = { Text("添加笔记") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val selected = noteSelection!!
                Text(chapterText.substring(selected.start, selected.end), color = p.sub, fontSize = 13.sp)
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text("写下此刻的想法") },
                    minLines = 3,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val selected = noteSelection!!
                val annotation = Annotation(
                    diaryUuid = annotationKey,
                    start = selected.start,
                    end = selected.end,
                    quote = chapterText.substring(selected.start, selected.end),
                    note = noteDraft.trim(),
                )
                persistAnnotations(annotations + annotation)
                showNoteEditor = false
                fieldValue = fieldValue.copy(selection = TextRange.Zero)
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = { showNoteEditor = false }) { Text("取消") } },
    )
}
