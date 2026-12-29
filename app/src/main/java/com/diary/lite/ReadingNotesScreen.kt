package com.diary.lite

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class NoteItem(val a: Annotation, val book: Book?, val chapter: Int, val diary: Diary?)

/**
 * 阅读标注汇总。
 *
 * 旧版把书本划线和日记划线混成一条平铺列表，来源只靠一行小字区分；
 * 这里按来源分组（每本书一组 + 日记一组），划线用左侧色条标出颜色，有笔记的排在前面。
 */
@Composable
fun ReadingNotesScreen(
    annotationStore: AnnotationStore,
    diaries: List<Diary>,
    books: List<Book>,
    onBack: () -> Unit,
    onOpenBook: (Book) -> Unit,
    onOpenDiary: (Diary) -> Unit,
    refreshKey: Int = 0,
    onMarksChanged: () -> Unit = {},
) {
    val p = palette()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var annotations by remember(refreshKey) {
        mutableStateOf(annotationStore.loadAll() + ReadingMarks.bookAnnotations(ctx))
    }
    var onlyNotes by remember { mutableStateOf(false) }

    val items = remember(annotations, diaries, books, onlyNotes) {
        annotations
            .filter { !onlyNotes || it.hasNote }
            .sortedByDescending { it.createTime }
            .map { a ->
                val key = a.diaryUuid
                if (key.startsWith("book:")) {
                    val parts = key.removePrefix("book:").split(":chapter:")
                    val bookId = parts.getOrNull(0)
                    val chapter = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    NoteItem(a, books.firstOrNull { it.id == bookId }, chapter, null)
                } else {
                    NoteItem(a, null, -1, diaries.firstOrNull { it.uuid == key })
                }
            }
    }
    val groups = remember(items) {
        items.groupBy { item ->
            when {
                item.book != null -> "《${item.book.title}》"
                item.diary != null -> "日记 · ${Dates.date(item.diary.createTime)}"
                else -> "其他"
            }
        }.toList()
    }

    BackHandler { onBack() }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        PageBar(
            title = "阅读标注",
            subtitle = "共 ${annotations.size} 条 · ${annotations.count { it.hasNote }} 条带笔记",
            onBack = onBack,
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Dim.page, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Pill(text = "全部", selected = !onlyNotes, onClick = { onlyNotes = false })
            Pill(text = "只看带笔记的", selected = onlyNotes, onClick = { onlyNotes = true })
        }

        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Default.Bookmarks,
                    title = if (onlyNotes) "奶龙还没写笔记" else "奶龙还没划线",
                    subtitle = "读书或看日记时选中文字，奶龙就能划线、写笔记",
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = Dim.listBottom),
            ) {
                groups.forEach { (label, list) ->
                    item(key = "g_$label") {
                        SectionHeader(
                            text = label,
                            trailing = {
                                Text("${list.size} 条", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
                            },
                        )
                    }
                    items(list, key = { it.a.id }) { item ->
                        NoteCard(
                            a = item.a,
                            sub = when {
                                item.book != null -> "第 ${item.chapter + 1} 章"
                                item.diary != null -> Dates.time(item.diary.createTime)
                                else -> ""
                            },
                            onClick = {
                                val b = item.book
                                val d = item.diary
                                if (b != null) onOpenBook(b) else if (d != null) onOpenDiary(d)
                            },
                            onDelete = {
                                val a = item.a
                                if (a.id.startsWith("hl:")) {
                                    // 书本划线：原生阅读器那边存的，按书+章+起止删
                                    val bookId = a.diaryUuid.removePrefix("book:").substringBefore(":chapter:")
                                    val chapter = a.diaryUuid.substringAfterLast(":chapter:").toIntOrNull() ?: 0
                                    ReadingMarks.removeHighlight(ctx, bookId, chapter, a.start, a.end)
                                } else {
                                    annotationStore.remove(a.id)
                                }
                                annotations = annotations.filterNot { it.id == a.id }
                                onMarksChanged()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteCard(a: Annotation, sub: String, onClick: () -> Unit, onDelete: () -> Unit) {
    val p = palette()
    val bar = when (a.color) {
        "green" -> Color(0xFF3ECF8E)
        "blue" -> Color(0xFF5EA7F5)
        "pink" -> Color(0xFFF080A8)
        else -> Color(0xFFF4D35E)
    }
    AppCard(
        onClick = onClick,
        padding = PaddingValues(14.dp),
        modifier = Modifier.padding(horizontal = Dim.page, vertical = 5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(bar))
            Spacer(Modifier.width(8.dp))
            Icon(
                if (a.hasNote) Icons.Default.Notes else Icons.Default.MenuBook,
                null,
                tint = p.sub,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                sub,
                fontSize = 11.sp,
                fontFamily = Fonts.cn,
                color = p.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(Dates.monthDay(a.createTime), fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
            IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.DeleteOutline, "删除", tint = p.sub, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            a.quote.ifBlank { "（无摘录）" },
            fontSize = 14.sp,
            fontFamily = Fonts.cn,
            color = p.text,
            lineHeight = 22.sp,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        if (a.hasNote) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dim.radiusSm))
                    .background(p.primarySoft)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(a.note, fontSize = 13.sp, fontFamily = Fonts.cn, color = p.text, lineHeight = 20.sp)
            }
        }
    }
}
