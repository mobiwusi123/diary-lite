package com.diary.lite

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 日记阅读器：以全文连续字符索引保存选区，段落换行只参与展示。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    diaries: List<Diary>,
    annotationStore: AnnotationStore,
    initialDiaryUuid: String? = null,
    onDismiss: () -> Unit,
    onEdit: (Diary) -> Unit,
) {
    val p = palette()
    val entries = remember(diaries) { diaries.filterNot { it.isDeleted }.sortedByDescending { it.createTime } }
    var selectedUuid by remember(initialDiaryUuid, entries) {
        mutableStateOf(initialDiaryUuid?.takeIf { id -> entries.any { it.uuid == id } } ?: entries.firstOrNull()?.uuid)
    }
    val diary = entries.firstOrNull { it.uuid == selectedUuid }
    var annotations by remember(selectedUuid) { mutableStateOf(diary?.let { annotationStore.forDiary(it.uuid) } ?: emptyList()) }
    var textSize by remember { mutableFloatStateOf(20f) }
    var showNotes by remember { mutableStateOf(false) }
    var noteSelection by remember { mutableStateOf<TextSelection?>(null) }
    var noteDraft by remember { mutableStateOf("") }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showTypography by remember { mutableStateOf(false) }
    var showDiaryPicker by remember { mutableStateOf(false) }
    var diaryQuery by remember { mutableStateOf("") }
    val renderedContent = remember(diary?.uuid, diary?.content, annotations) {
        buildAnnotatedString {
            append(diary?.content.orEmpty())
            annotations.filter { Annotations.isAnchorValid(it, diary?.content.orEmpty()) }.forEach { a ->
                val color = when (a.color) {
                    "green" -> Color(0x663ECF8E)
                    "blue" -> Color(0x665EA7F5)
                    "pink" -> Color(0x66F080A8)
                    else -> Color(0x66F4D35E)
                }
                addStyle(SpanStyle(background = color, textDecoration = TextDecoration.Underline), a.start, a.end)
            }
        }
    }
    var fieldValue by remember(diary?.uuid, diary?.content) {
        mutableStateOf(TextFieldValue(renderedContent))
    }
    LaunchedEffect(renderedContent) {
        fieldValue = TextFieldValue(renderedContent, selection = fieldValue.selection)
    }
    BackHandler(onBack = onDismiss)

    fun saveAnnotations(next: List<Annotation>) {
        annotations = next
        annotationStore.save(next + annotationStore.loadAll().filterNot { it.diaryUuid == diary?.uuid })
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("阅记", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                        Text(diary?.let { SimpleDateFormat("yyyy年M月d日 · EEEE", Locale.CHINA).format(Date(it.createTime)) } ?: "书架",
                            fontSize = 11.sp, color = p.sub)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = p.text)
                    }
                },
                actions = {
                    if (diary != null) IconButton(onClick = { onEdit(diary) }) {
                        Icon(Icons.Default.Edit, "编辑日记", tint = p.text)
                    }
                    IconButton(onClick = { showNotes = !showNotes }) {
                        Icon(Icons.Default.Notes, "笔记", tint = if (showNotes) p.primary else p.text)
                    }
                    IconButton(onClick = { showTypography = !showTypography }) {
                        Icon(Icons.Default.FormatSize, "字体设置", tint = p.text)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.bg)
            )
        },
        bottomBar = {
            if (diary != null) Row(
                Modifier.fillMaxWidth().background(p.bar).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${entries.indexOf(diary) + 1} / ${entries.size} 篇日记", color = p.sub, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("选中文字即可划线", color = p.sub, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.MenuBook, null, tint = p.primary, modifier = Modifier.size(18.dp))
                }
            }
        }
    ) { padding ->
        if (diary == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("还没有可阅读的日记", color = p.sub)
            }
        } else {
            Row(Modifier.fillMaxSize().padding(padding)) {
                if (showNotes) {
                    Column(Modifier.width(150.dp).fillMaxHeight().background(p.card).padding(12.dp)) {
                        Text("本篇笔记", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        if (annotations.isEmpty()) Text("选中正文添加划线或笔记", color = p.sub, fontSize = 12.sp)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(annotations, key = { it.id }) { a ->
                                Column(Modifier.fillMaxWidth().clickable {
                                    fieldValue = fieldValue.copy(selection = TextRange(a.start, a.end))
                                }.padding(vertical = 6.dp)) {
                                    Text(a.quote, color = p.text, fontSize = 11.sp, maxLines = 3)
                                    if (a.hasNote) Text(a.note, color = p.sub, fontSize = 10.sp, maxLines = 3)
                                }
                                HorizontalDivider(color = p.divider)
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Row(
                        Modifier.fillMaxWidth().background(p.card).clickable {
                            diaryQuery = ""
                            showDiaryPicker = true
                        }.padding(horizontal = 20.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("全部日记", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("${entries.size} 篇 · 当前第 ${entries.indexOf(diary) + 1} 篇", color = p.sub, fontSize = 11.sp)
                        }
                        Text("更换 ›", color = p.primaryDark, fontSize = 13.sp)
                    }
                    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                        Spacer(Modifier.height(24.dp))
                        Text(diary.tag.takeIf { it.isNotBlank() } ?: "日记", color = p.primaryDark,
                            fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(8.dp))
                        Text(SimpleDateFormat("M月d日", Locale.CHINA).format(Date(diary.createTime)),
                            color = p.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text(SimpleDateFormat("yyyy · EEEE", Locale.CHINA).format(Date(diary.createTime)),
                            color = p.sub, fontSize = 13.sp)
                        Spacer(Modifier.height(18.dp))
                        HorizontalDivider(color = p.divider)
                        Spacer(Modifier.height(18.dp))
                        BasicTextField(
                            value = fieldValue,
                            onValueChange = { fieldValue = TextFieldValue(renderedContent, selection = it.selection) },
                            readOnly = true,
                            textStyle = TextStyle(color = p.text, fontSize = textSize.sp, lineHeight = (textSize * 1.85f).sp,
                                fontFamily = Fonts.cn, textAlign = TextAlign.Start),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(p.primary),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            decorationBox = { inner ->
                                Box {
                                    if (diary.content.isBlank()) Text("（这篇日记没有文字内容）", color = p.sub, fontSize = textSize.sp)
                                    inner()
                                }
                            }
                        )
                        val selection = fieldValue.selection
                        val chosen = TextSelection(selection.min, selection.max).normalize(diary.content)
                        if (chosen != null) {
                            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                                Text("划线", Modifier.clickable {
                                    val a = Annotation(diaryUuid = diary.uuid, start = chosen.start, end = chosen.end,
                                        quote = diary.content.substring(chosen.start, chosen.end))
                                    saveAnnotations(annotations + a)
                                    fieldValue = fieldValue.copy(selection = TextRange.Zero)
                                }.background(p.primarySoft, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                                    color = p.primaryDark, fontSize = 13.sp)
                                Spacer(Modifier.width(8.dp))
                                Text("写笔记", Modifier.clickable {
                                    noteSelection = chosen; noteDraft = ""; showNoteDialog = true
                                }.background(p.primary, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                                    color = p.onPrimary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDiaryPicker) {
        val filteredEntries = remember(entries, diaryQuery) {
            if (diaryQuery.isBlank()) entries else entries.filter {
                it.content.contains(diaryQuery, ignoreCase = true) ||
                    it.tag.contains(diaryQuery, ignoreCase = true) ||
                    it.address.contains(diaryQuery, ignoreCase = true)
            }
        }
        Dialog(
            onDismissRequest = { showDiaryPicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 520.dp).fillMaxHeight(0.82f),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = p.card)
            ) {
                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("选择日记", color = p.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            Text("共 ${entries.size} 篇", color = p.sub, fontSize = 12.sp)
                        }
                        TextButton(onClick = { showDiaryPicker = false }) { Text("完成") }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = diaryQuery,
                        onValueChange = { diaryQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("搜索日记内容或标签") }
                    )
                    Spacer(Modifier.height(8.dp))
                    if (filteredEntries.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("没有找到匹配的日记", color = p.sub, fontSize = 13.sp)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filteredEntries, key = { it.uuid }) { item ->
                                val active = item.uuid == selectedUuid
                                Column(
                                    Modifier.fillMaxWidth().background(
                                        if (active) p.primarySoft else Color.Transparent,
                                        RoundedCornerShape(12.dp)
                                    ).clickable {
                                        selectedUuid = item.uuid
                                        showDiaryPicker = false
                                    }.padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            SimpleDateFormat("yyyy年M月d日 · EEEE", Locale.CHINA).format(Date(item.createTime)),
                                            Modifier.weight(1f), color = if (active) p.primaryDark else p.text,
                                            fontSize = 13.sp, fontWeight = FontWeight.Medium
                                        )
                                        if (active) Text("正在阅读", color = p.primaryDark, fontSize = 10.sp)
                                    }
                                    val excerpt = item.content.replace('\n', ' ').trim().ifBlank { "（无文字内容）" }
                                    Text(
                                        text = item.tag.takeIf { it.isNotBlank() }?.let { "$it · $excerpt" } ?: excerpt,
                                        color = p.sub, fontSize = 12.sp, maxLines = 2,
                                        modifier = Modifier.padding(top = 5.dp)
                                    )
                                }
                                HorizontalDivider(color = p.divider)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTypography) AlertDialog(
        onDismissRequest = { showTypography = false },
        title = { Text("阅读设置") },
        text = { Column {
            Text("字号 ${textSize.toInt()}", color = p.text)
            Slider(value = textSize, onValueChange = { textSize = it }, valueRange = 16f..28f, steps = 5)
        } },
        confirmButton = { TextButton(onClick = { showTypography = false }) { Text("完成") } }
    )

    if (showNoteDialog && diary != null && noteSelection != null) AlertDialog(
        onDismissRequest = { showNoteDialog = false },
        title = { Text("添加笔记") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(diary.content.substring(noteSelection!!.start, noteSelection!!.end), color = p.sub, fontSize = 13.sp)
                OutlinedTextField(value = noteDraft, onValueChange = { noteDraft = it },
                    placeholder = { Text("写下此刻的想法") }, minLines = 3)
            }
        },
        confirmButton = { TextButton(onClick = {
            val s = noteSelection!!
            val a = Annotation(diaryUuid = diary.uuid, start = s.start, end = s.end,
                quote = diary.content.substring(s.start, s.end), note = noteDraft.trim())
            saveAnnotations(annotations + a)
            showNoteDialog = false
            fieldValue = fieldValue.copy(selection = TextRange.Zero)
        }) { Text("保存") } },
        dismissButton = { TextButton(onClick = { showNoteDialog = false }) { Text("取消") } }
    )
}
