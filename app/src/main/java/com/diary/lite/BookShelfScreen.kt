package com.diary.lite

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 书架 —— 微信读书式书城入口：导入 TXT/EPUB 书籍，按书架卡片展示，
 * 点书打开 BookReaderScreen 阅读，可删除书籍。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookShelfScreen(
    bookStore: BookStore,
    annotationStore: AnnotationStore,
    onBack: () -> Unit,
    onOpenBook: (Book) -> Unit,
    refreshKey: Int = 0,
) {
    val p = palette()
    val context = LocalContext.current
    var books by remember(refreshKey) { mutableStateOf(bookStore.loadAll()) }
    var importing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<Book?>(null) }
    val scope = rememberCoroutineScope()

    fun refresh() { books = bookStore.loadAll() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            importing = true
            val result = withContext(Dispatchers.IO) {
                runCatching { bookStore.importFromUri(uri) }
            }
            importing = false
            result.onSuccess {
                refresh()
                message = "已导入《${it.title}》"
            }.onFailure {
                message = "导入失败：${it.message ?: "未知错误"}"
            }
        }
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("书架", fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Fonts.cn, color = Color.White)
                        Text("共 ${books.size} 本书 · 支持 TXT / EPUB", fontSize = 10.sp, fontFamily = Fonts.cn,
                            color = Color.White.copy(0.72f))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = { picker.launch("*/*") }, enabled = !importing) {
                        if (importing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        else Icon(Icons.Default.Add, "导入书籍", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = p.primary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            message?.let {
                Surface(color = p.primarySoft) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(it, Modifier.weight(1f), fontSize = 12.sp, fontFamily = Fonts.cn, color = p.text)
                        Text("知道了", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.primaryDark,
                            modifier = Modifier.clickable { message = null }.padding(4.dp))
                    }
                }
            }
            if (books.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.MenuBook, null, tint = p.sub, modifier = Modifier.size(52.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("书架还空着", fontSize = 15.sp, fontFamily = Fonts.cn, color = p.text)
                        Spacer(Modifier.height(6.dp))
                        Text("点右上角「+」导入 TXT 或 EPUB 书籍", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { picker.launch("*/*") },
                            colors = ButtonDefaults.buttonColors(containerColor = p.primary, contentColor = p.onPrimary),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("导入书籍", fontFamily = Fonts.cn, fontSize = 13.sp) }
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(books, key = { it.id }) { book ->
                        BookCard(
                            book = book,
                            onClick = { onOpenBook(book) },
                            onDelete = { deleteTarget = book }
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除这本书？", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text) },
            text = { Text("将从书架移除《${target.title}》及其划线、笔记和书签，不影响日记。", fontFamily = Fonts.cn, fontSize = 12.sp, color = p.sub, lineHeight = 18.sp) },
            confirmButton = {
                TextButton(onClick = {
                    target.chapters.indices.forEach { index ->
                        annotationStore.removeDiary(bookAnnotationKey(target.id, index))
                    }
                    BookmarkStore(context).removeBook(target.id)
                    bookStore.delete(target.id)
                    deleteTarget = null
                    refresh()
                    message = "已删除《${target.title}》"
                }) { Text("删除", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.text) }
            }
        )
    }
}

@Composable
private fun BookCard(book: Book, onClick: () -> Unit, onDelete: () -> Unit) {
    val p = palette()
    val progress = if (book.chapterCount > 0) {
        ((book.lastReadChapter + 1).toFloat() / book.chapterCount).coerceIn(0f, 1f)
    } else 0f
    Surface(
        shape = RoundedCornerShape(CARD_RADIUS),
        color = p.card,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            // 封面占位：按书名首字
            Box(
                Modifier.width(52.dp).height(72.dp).background(p.primarySoft, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    book.title.take(1).ifBlank { "书" },
                    fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = Fonts.cn, color = p.primaryDark
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(book.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Fonts.cn,
                    color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (book.author.isNotBlank()) {
                    Text(book.author, fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                Text("${book.chapterCount} 章 · ${book.format.name}", fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub)
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = p.primary,
                    trackColor = p.divider
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (book.lastReadChapter <= 0 && book.lastReadOffset <= 0) "未开始阅读"
                    else "读到第 ${book.lastReadChapter + 1} 章",
                    fontSize = 10.sp, fontFamily = Fonts.cn, color = p.primaryDark
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.DeleteOutline, "删除", tint = p.sub, modifier = Modifier.size(18.dp))
            }
        }
    }
}
