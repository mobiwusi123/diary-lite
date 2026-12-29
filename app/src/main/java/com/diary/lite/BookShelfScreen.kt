package com.diary.lite

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 书架。
 *
 * 旧版是一行一行的列表，每行左边一个 52×72 的色块，封面和标题各占一半，
 * 书多了要一路往下滚。现在改成封面网格，一屏能看到更多本；
 * 删除收进卡片的更多菜单里，不再常驻一个垃圾桶图标。
 */
@Composable
fun BookShelfScreen(
    bookStore: BookStore,
    annotationStore: AnnotationStore,
    onBack: () -> Unit,
    onOpenBook: (Book) -> Unit,
    refreshKey: Int = 0,
    showBack: Boolean = true,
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
            val result = withContext(Dispatchers.IO) { runCatching { bookStore.importFromUri(uri) } }
            importing = false
            result.onSuccess { refresh(); message = "已导入《${it.title}》" }
                .onFailure { message = "导入失败：${it.message ?: "未知错误"}" }
        }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        PageBar(
            title = "书架",
            subtitle = "共 ${books.size} 本 · 支持 TXT / EPUB",
            onBack = if (showBack) onBack else null,
            actions = {
                IconButton(onClick = { picker.launch("*/*") }, enabled = !importing) {
                    if (importing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.primary)
                    else Icon(Icons.Default.Add, "导入书籍", tint = p.textDark)
                }
            },
        )
        message?.let {
            Box(Modifier.fillMaxWidth().padding(horizontal = Dim.page, vertical = 4.dp)) {
                Pill(text = it, onClick = { message = null })
            }
        }

        if (books.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = "奶龙的书架还空着",
                    subtitle = "导入 TXT 或 EPUB 书籍，奶龙读到哪里、划了哪句都会记住",
                    actionLabel = "导入书籍",
                    onAction = { picker.launch("*/*") },
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Dim.page, end = Dim.page, top = 8.dp, bottom = Dim.listBottom),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(books, key = { it.id }) { book ->
                    BookTile(
                        book = book,
                        onClick = { onOpenBook(book) },
                        onDelete = { deleteTarget = book },
                    )
                }
            }
        }
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "删除这本书？",
            text = "会从书架移除《${target.title}》及其划线、笔记和书签，不影响日记。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                target.chapters.indices.forEach { index ->
                    annotationStore.removeDiary(bookAnnotationKey(target.id, index))
                }
                BookmarkStore(context).removeBook(target.id)
                bookStore.delete(target.id)
                refresh()
                message = "已删除《${target.title}》"
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

/** 书架上的一本书：封面 + 书名 + 进度 */
@Composable
private fun BookTile(book: Book, onClick: () -> Unit, onDelete: () -> Unit) {
    val p = palette()
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val coverBitmap = remember(book.id, book.coverFileName) {
        runCatching {
            BookStore(context).coverFile(book.id)?.let { file ->
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = 2 })
                    ?.asImageBitmap()
            }
        }.getOrNull()
    }
    val progress = if (book.chapterCount > 0) {
        ((book.lastReadChapter + 1).toFloat() / book.chapterCount).coerceIn(0f, 1f)
    } else 0f

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Dim.radius))
            .clickable { onClick() },
    ) {
        // 封面：优先显示 EPUB 内嵌封面图，缺失时退回首字渐变色块
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(Dim.radius))
                .background(Brush.linearGradient(listOf(p.primary, p.primaryDark))),
        ) {
            if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    book.title.take(1).ifBlank { "书" },
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = Fonts.cn,
                    color = p.onPrimary.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            if (coverBitmap == null) {
                Text(
                    book.format.name,
                    fontSize = 10.sp,
                    fontFamily = Fonts.num,
                    color = p.onPrimary.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                )
            }
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Default.MoreHoriz, "更多",
                        tint = if (coverBitmap != null) Color.White else p.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("删除", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.danger) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            book.title,
            fontSize = 14.sp,
            fontFamily = Fonts.cn,
            fontWeight = FontWeight.SemiBold,
            color = p.textDark,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (book.author.isNotBlank()) {
            Text(
                book.author,
                fontSize = 11.sp,
                fontFamily = Fonts.cn,
                color = p.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
            color = p.primary,
            trackColor = p.divider,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (book.lastReadChapter <= 0 && book.lastReadOffset <= 0) "未开始"
            else "读到第 ${book.lastReadChapter + 1}/${book.chapterCount} 章",
            fontSize = 11.sp,
            fontFamily = Fonts.cn,
            color = p.sub,
        )
    }
}
