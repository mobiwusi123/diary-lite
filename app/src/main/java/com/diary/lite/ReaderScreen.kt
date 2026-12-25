package com.diary.lite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 日记阅读页：选中正文即可划线、写笔记。
 *
 * 旧版把「全部日记 / 更换」做成正文上方一整条常驻栏，笔记面板挤在左侧 150dp 的窄条里，
 * 选中后的「划线 / 写笔记」按钮还是两个纯文字 Text（没有按压反馈）。
 * 现在正文独占整页，笔记收进底部弹层，选中后出浮动的操作条。
 */
@Composable
fun ReaderScreen(
    diaries: List<Diary>,
    annotationStore: AnnotationStore,
    initialDiaryUuid: String? = null,
    onDismiss: () -> Unit,
    onEdit: (Diary) -> Unit,
) {
    val p = palette()
    val entries = remember(diaries) {
        diaries.filterNot { it.isDeleted }.sortedByDescending { it.createTime }
    }
    var selectedUuid by remember(initialDiaryUuid, entries) {
        mutableStateOf(initialDiaryUuid?.takeIf { id -> entries.any { it.uuid == id } } ?: entries.firstOrNull()?.uuid)
    }
    val diary = entries.firstOrNull { it.uuid == selectedUuid }
    var annotations by remember(selectedUuid) {
        mutableStateOf(diary?.let { annotationStore.forDiary(it.uuid) } ?: emptyList())
    }
    var textSize by remember { mutableFloatStateOf(20f) }
    var showNotes by remember { mutableStateOf(false) }
    var showTypography by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var pickerQuery by remember { mutableStateOf("") }
    var noteTarget by remember { mutableStateOf<TextSelection?>(null) }
    var noteDraft by remember { mutableStateOf("") }

    val content = diary?.content.orEmpty()
    val rendered = remember(diary?.uuid, content, annotations) {
        buildAnnotatedString {
            append(content)
            annotations.filter { Annotations.isAnchorValid(it, content) }.forEach { a ->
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
    var fieldValue by remember(diary?.uuid, content) { mutableStateOf(TextFieldValue(rendered)) }
    androidx.compose.runtime.LaunchedEffect(rendered) {
        fieldValue = TextFieldValue(rendered, selection = fieldValue.selection)
    }
    androidx.activity.compose.BackHandler(onBack = onDismiss)

    fun persist(next: List<Annotation>) {
        annotations = next
        annotationStore.save(next + annotationStore.loadAll().filterNot { it.diaryUuid == diary?.uuid })
    }

    val selection = fieldValue.selection
    val chosen = TextSelection(selection.min, selection.max).normalize(content)

    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize()) {
            PageBar(
                title = if (diary == null) "阅读" else Dates.date(diary.createTime),
                subtitle = if (diary == null) null else "${Dates.week(diary.createTime)} · 第 ${entries.indexOf(diary) + 1}/${entries.size} 篇",
                onBack = onDismiss,
                actions = {
                    if (diary != null) {
                        IconButton(onClick = { onEdit(diary) }) {
                            Icon(Icons.Default.Edit, "编辑", tint = p.textDark)
                        }
                        IconButton(onClick = { showPicker = true }) {
                            Icon(Icons.Default.SwapHoriz, "换一篇", tint = p.textDark)
                        }
                        IconButton(onClick = { showTypography = !showTypography }) {
                            Icon(
                                Icons.Default.FormatSize,
                                "字号",
                                tint = if (showTypography) p.primary else p.textDark,
                            )
                        }
                    }
                },
            )

            if (showTypography) {
                Surface(
                    shape = RoundedCornerShape(Dim.radiusSm),
                    color = p.card,
                    border = androidx.compose.foundation.BorderStroke(1.dp, p.border),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Dim.page, vertical = 4.dp),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("字号", fontSize = 13.sp, fontFamily = Fonts.cn, color = p.sub)
                        Spacer(Modifier.width(12.dp))
                        androidx.compose.material3.Slider(
                            value = textSize,
                            onValueChange = { textSize = it },
                            valueRange = 16f..28f,
                            steps = 5,
                            modifier = Modifier.weight(1f),
                            colors = androidx.compose.material3.SliderDefaults.colors(
                                thumbColor = p.primary, activeTrackColor = p.primary,
                            ),
                        )
                        Text("${textSize.toInt()}", fontSize = 13.sp, fontFamily = Fonts.num, color = p.textDark,
                            modifier = Modifier.width(26.dp))
                    }
                }
            }

            if (diary == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(Icons.Default.Notes, "没有可阅读的日记", "先写一篇，再回来划线写想法")
                }
            } else {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = Dim.page, vertical = 6.dp)
                        .clip(RoundedCornerShape(Dim.radius))
                        .background(p.card)
                        .border(1.dp, p.border, RoundedCornerShape(Dim.radius))
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                ) {
                    if (diary.displayTag.isNotBlank()) {
                        Text(
                            diary.displayTag,
                            fontSize = 12.sp,
                            fontFamily = Fonts.cn,
                            fontWeight = FontWeight.SemiBold,
                            color = p.primaryDark,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = { fieldValue = TextFieldValue(rendered, selection = it.selection) },
                        readOnly = true,
                        textStyle = TextStyle(
                            color = p.text,
                            fontSize = textSize.sp,
                            lineHeight = (textSize * 1.85f).sp,
                            fontFamily = Fonts.cn,
                        ),
                        cursorBrush = SolidColor(p.primary),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        decorationBox = { inner ->
                            Box {
                                if (content.isBlank()) {
                                    Text("（这篇日记没有文字）", color = p.sub, fontSize = textSize.sp)
                                }
                                inner()
                            }
                        },
                    )
                }

                // 底栏：数量 + 笔记入口
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Dim.page, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (annotations.isEmpty()) "选中正文即可划线" else "${annotations.size} 条划线 · ${annotations.count { it.hasNote }} 条笔记",
                        fontSize = 12.sp,
                        fontFamily = Fonts.cn,
                        color = p.sub,
                        modifier = Modifier.weight(1f),
                    )
                    Pill(
                        text = "本篇笔记",
                        leading = Icons.Default.Notes,
                        onClick = { showNotes = true },
                    )
                }
            }
        }

        // 选中后的浮动操作条
        if (chosen != null && diary != null) {
            Surface(
                shape = RoundedCornerShape(Dim.pill),
                color = p.textDark,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .padding(bottom = 64.dp),
            ) {
                Row(Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(Dim.pill))
                            .clickable {
                                persist(
                                    annotations + Annotation(
                                        diaryUuid = diary.uuid,
                                        start = chosen.start,
                                        end = chosen.end,
                                        quote = content.substring(chosen.start, chosen.end),
                                    )
                                )
                                fieldValue = fieldValue.copy(selection = TextRange.Zero)
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text("划线", color = p.card, fontSize = 13.sp, fontFamily = Fonts.cn)
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(Dim.pill))
                            .background(p.primary)
                            .clickable { noteTarget = chosen; noteDraft = "" }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text("写笔记", color = p.onPrimary, fontSize = 13.sp, fontFamily = Fonts.cn)
                    }
                }
            }
        }
    }

    // 写笔记
    val target = noteTarget
    if (target != null && diary != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { noteTarget = null },
            containerColor = p.card,
            shape = RoundedCornerShape(22.dp),
            title = { Text("写笔记", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textDark) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "「${content.substring(target.start, target.end)}」",
                        color = p.sub,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    AppField(noteDraft, { noteDraft = it }, "写下此刻的想法", singleLine = false, minLines = 3)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    persist(
                        annotations + Annotation(
                            diaryUuid = diary.uuid,
                            start = target.start,
                            end = target.end,
                            quote = content.substring(target.start, target.end),
                            note = noteDraft.trim(),
                        )
                    )
                    noteTarget = null
                    fieldValue = fieldValue.copy(selection = TextRange.Zero)
                }) { Text("保存", fontFamily = Fonts.cn, fontSize = 14.sp, color = p.primaryDark) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { noteTarget = null }) {
                    Text("取消", fontFamily = Fonts.cn, fontSize = 14.sp, color = p.sub)
                }
            },
        )
    }

    // 本篇笔记
    if (showNotes && diary != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showNotes = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                color = p.card,
                modifier = Modifier.fillMaxWidth().padding(top = 80.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(Dim.page)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("本篇笔记", fontSize = 16.sp, fontFamily = Fonts.cn,
                            fontWeight = FontWeight.Bold, color = p.textDark, modifier = Modifier.weight(1f))
                        Text("完成", fontSize = 14.sp, fontFamily = Fonts.cn, color = p.primaryDark,
                            modifier = Modifier.clickable { showNotes = false }.padding(6.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    if (annotations.isEmpty()) {
                        Text("选中正文，划线或写笔记", fontSize = 13.sp, fontFamily = Fonts.cn, color = p.sub)
                    } else {
                        LazyColumn(Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(annotations, key = { it.id }) { a ->
                                AppCard(
                                    onClick = {
                                        fieldValue = fieldValue.copy(selection = TextRange(a.start, a.end))
                                        showNotes = false
                                    },
                                    padding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                                ) {
                                    Text(a.quote, color = p.text, fontSize = 13.sp, lineHeight = 20.sp, maxLines = 3,
                                        overflow = TextOverflow.Ellipsis)
                                    if (a.hasNote) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(a.note, color = p.sub, fontSize = 12.sp, lineHeight = 18.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 换一篇
    if (showPicker) {
        val filtered = remember(entries, pickerQuery) {
            if (pickerQuery.isBlank()) entries else entries.filter { it.matches(pickerQuery) }
        }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showPicker = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = p.card,
                modifier = Modifier.fillMaxWidth(0.92f).height(520.dp),
            ) {
                Column(Modifier.fillMaxSize().padding(Dim.page)) {
                    Text("换一篇", fontSize = 18.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.textDark)
                    Spacer(Modifier.height(10.dp))
                    SearchField(pickerQuery, { pickerQuery = it }, "搜索日记")
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { it.uuid }) { item ->
                            val active = item.uuid == selectedUuid
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(Dim.radiusSm))
                                    .background(if (active) p.primarySoft else Color.Transparent)
                                    .clickable { selectedUuid = item.uuid; showPicker = false }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        Dates.date(item.createTime),
                                        Modifier.weight(1f),
                                        fontSize = 13.sp,
                                        fontFamily = Fonts.cn,
                                        fontWeight = FontWeight.Medium,
                                        color = if (active) p.primaryDark else p.text,
                                    )
                                    if (active) Text("正在读", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.primaryDark)
                                }
                                Text(
                                    item.excerpt(60).ifBlank { "（无文字）" },
                                    fontSize = 12.sp,
                                    fontFamily = Fonts.cn,
                                    color = p.sub,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
