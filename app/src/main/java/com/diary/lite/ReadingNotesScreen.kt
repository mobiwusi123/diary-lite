package com.diary.lite

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class NoteItem(val a: Annotation, val book: Book?, val chapter: Int)

/**
 * 阅读划线笔记汇总面板 —— 从日记页「标注」入口打开。
 * 把书本章节划线（key=book:<id>:chapter:<n>）和日记划线（key=日记 uuid）都列出来，
 * 按来源分组，点击条目可跳到对应书籍阅读或提示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingNotesScreen(
    annotationStore: AnnotationStore,
    diaries: List<Diary>,
    books: List<Book>,
    onBack: () -> Unit,
    onOpenBook: (Book) -> Unit,
    onOpenDiary: (Diary) -> Unit,
    refreshKey: Int = 0,
) {
    val p = palette()
    var annotations by remember(refreshKey) { mutableStateOf(annotationStore.loadAll()) }
    val items = remember(annotations, diaries, books) {
        annotations.sortedByDescending { it.createTime }.map { a ->
            val key = a.diaryUuid
            val book: Book?
            val chapter: Int
            if (key.startsWith("book:")) {
                val parts = key.removePrefix("book:").split(":chapter:")
                val bookId = parts.getOrNull(0)
                chapter = parts.getOrNull(1)?.toIntOrNull() ?: 0
                book = books.firstOrNull { it.id == bookId }
            } else {
                book = null
                chapter = -1
            }
            NoteItem(a, book, chapter)
        }
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("阅读标注", fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Fonts.cn, color = Color.White)
                        Text("共 ${annotations.size} 条划线 / 笔记", fontSize = 10.sp, fontFamily = Fonts.cn, color = Color.White.copy(0.72f))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.primary)
            )
        }
    ) { pad ->
        if (annotations.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.EditNote, null, tint = p.sub, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("还没有划线或笔记", fontSize = 15.sp, fontFamily = Fonts.cn, color = p.text)
                    Spacer(Modifier.height(6.dp))
                    Text("读书或看日记时，选中文字即可划线、写笔记", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.a.id }) { item ->
                    val a = item.a
                    NoteCard(a, item.book, item.chapter, diaries, onClick = {
                        val b = item.book
                        val d = diaries.firstOrNull { it.uuid == a.diaryUuid }
                        if (b != null) onOpenBook(b) else if (d != null) onOpenDiary(d)
                    }, onDelete = {
                        annotationStore.remove(a.id)
                        annotations = annotations.filterNot { it.id == a.id }
                    })
                }
            }
        }
    }
}

@Composable
private fun NoteCard(
    a: Annotation,
    book: Book?,
    chapter: Int,
    diaries: List<Diary>,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = palette()
    val sourceLabel = if (book != null) {
        "《${book.title}》" + if (chapter >= 0) " · 第 ${chapter + 1} 章" else ""
    } else {
        val d = diaries.firstOrNull { it.uuid == a.diaryUuid }
        if (d != null) "日记 · ${java.text.SimpleDateFormat("M月d日", java.util.Locale.CHINA).format(java.util.Date(d.createTime))}" else "日记"
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = p.card,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(3.dp).height(12.dp).background(p.primary, RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(7.dp))
                Text(sourceLabel, fontSize = 11.sp, fontFamily = Fonts.cn, color = p.primaryDark,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.DeleteOutline, "删除", tint = p.sub, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(a.quote, fontSize = 14.sp, fontFamily = Fonts.cn, color = p.text, lineHeight = 22.sp,
                maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (a.hasNote) {
                Spacer(Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(10.dp), color = p.primarySoft) {
                    Text(a.note, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        fontSize = 12.sp, fontFamily = Fonts.cn, color = p.text, lineHeight = 18.sp)
                }
            }
        }
    }
}
