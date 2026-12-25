package com.diary.lite

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image

/**
 * 时间线列表：搜索框 + 筛选 + 按月分组的时间线。
 *
 * 旧版把搜索做成「顶栏标题变成输入框」的模式切换，返回键才能退出；
 * 这里搜索框常驻在列表上方，筛选和搜索一起用，滚到哪儿都在。
 */
enum class TimelineFilter(val label: String) {
    ALL("全部"), IMAGES("有图"), TAGGED("有标签"), PINNED("置顶")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimelinePane(
    diaries: List<Diary>,
    query: String,
    onQuery: (String) -> Unit,
    filter: TimelineFilter,
    onFilter: (TimelineFilter) -> Unit,
    selectedUuid: String?,
    onSelect: (Diary) -> Unit,
    onEdit: (Diary) -> Unit,
    onPin: (Diary) -> Unit,
    onShare: (Diary) -> Unit,
    onCopy: (Diary) -> Unit,
    onColor: (Diary) -> Unit,
    onDelete: (Diary) -> Unit,
    onWrite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = palette()
    val shown = remember(diaries, query, filter) {
        diaries.filter { d ->
            d.matches(query) && when (filter) {
                TimelineFilter.ALL -> true
                TimelineFilter.IMAGES -> d.allImageNames.isNotEmpty()
                TimelineFilter.TAGGED -> d.displayTag.isNotBlank()
                TimelineFilter.PINNED -> d.isPinned
            }
        }.groupForTimeline()
    }
    val total = remember(diaries, query, filter) {
        diaries.count { d ->
            d.matches(query) && when (filter) {
                TimelineFilter.ALL -> true
                TimelineFilter.IMAGES -> d.allImageNames.isNotEmpty()
                TimelineFilter.TAGGED -> d.displayTag.isNotBlank()
                TimelineFilter.PINNED -> d.isPinned
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = onQuery,
            placeholder = "搜索正文、地点、标签",
            modifier = Modifier.padding(horizontal = Dim.page, vertical = 4.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(start = Dim.page, end = Dim.page, top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TimelineFilter.entries.forEach { f ->
                Pill(text = f.label, selected = f == filter, onClick = { onFilter(f) })
            }
        }
        if (query.isNotBlank() || filter != TimelineFilter.ALL) {
            Text(
                "找到 $total 篇" + if (query.isNotBlank()) " · 关键词「$query」" else "",
                fontSize = 11.sp,
                fontFamily = Fonts.cn,
                color = p.sub,
                modifier = Modifier.padding(start = Dim.page, top = 6.dp),
            )
        }

        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (diaries.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.EditNote,
                        title = "写下第一篇日记",
                        subtitle = "记录此刻，之后每一篇都会留在这里",
                        actionLabel = "开始写",
                        onAction = onWrite,
                    )
                } else {
                    EmptyState(
                        icon = Icons.Default.EditNote,
                        title = "没有匹配的日记",
                        subtitle = if (query.isNotBlank()) "换个关键词，或者清掉筛选条件" else "这个筛选条件下还没有日记",
                        actionLabel = "清掉筛选",
                        onAction = { onQuery(""); onFilter(TimelineFilter.ALL) },
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = Dim.listBottom),
            ) {
                shown.forEach { group ->
                    stickyHeader(key = "h_${group.label}") {
                        MonthHeader(group.label, group.items.size, group.pinned)
                    }
                    items(group.items, key = { it.uuid }) { d ->
                        DiaryCard(
                            d = d,
                            query = query,
                            selected = d.uuid == selectedUuid,
                            onClick = { onSelect(d) },
                            onPin = { onPin(d) },
                            onEdit = { onEdit(d) },
                            onShare = { onShare(d) },
                            onCopy = { onCopy(d) },
                            onColor = { onColor(d) },
                            onDelete = { onDelete(d) },
                        )
                    }
                }
            }
        }
    }
}

/** 月份分组头：吸顶 */
@Composable
private fun MonthHeader(label: String, count: Int, pinned: Boolean) {
    val p = palette()
    Row(
        Modifier
            .fillMaxWidth()
            .background(p.bg)
            .padding(start = Dim.page, end = Dim.page, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pinned) {
            Icon(Icons.Default.PushPin, null, tint = p.primary, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, fontSize = 13.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.textDark)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(1.dp).background(p.divider))
        Spacer(Modifier.width(8.dp))
        Text("$count 篇", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
    }
}

/** 时间线上的一张日记卡片 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DiaryCard(
    d: Diary,
    query: String,
    selected: Boolean,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onColor: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = palette()
    var menu by remember { mutableStateOf(false) }
    val tint = d.cardTint(p)
    val ink = onTintColor(tint)

    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) p.primarySoft.copy(alpha = 0.55f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(start = Dim.page, end = Dim.page, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // 左侧日期栏
        Column(
            Modifier.width(52.dp).padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                Dates.day(d.createTime),
                fontSize = 26.sp,
                fontFamily = Fonts.day,
                color = if (selected) p.primaryDark else p.textDark,
                lineHeight = 28.sp,
            )
            Text(
                Dates.week(d.createTime),
                fontSize = 10.sp,
                fontFamily = Fonts.cn,
                color = p.sub,
                modifier = Modifier.padding(top = 1.dp),
            )
            if (d.isPinned) {
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(5.dp).clip(CircleShape).background(p.primary))
            }
        }
        Spacer(Modifier.width(10.dp))

        Surface(
            shape = RoundedCornerShape(Dim.radius),
            color = tint ?: p.card,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (selected) p.primary.copy(alpha = 0.55f) else p.border,
            ),
            modifier = Modifier.weight(1f),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                val tag = d.displayTag
                if (tag.isNotBlank() || d.isPinned) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (d.isPinned) {
                            Pill(text = "置顶", selected = true, leading = Icons.Default.PushPin)
                            if (tag.isNotBlank()) Spacer(Modifier.width(6.dp))
                        }
                        if (tag.isNotBlank()) {
                            Text(
                                tag,
                                fontSize = 12.sp,
                                fontFamily = Fonts.cn,
                                fontWeight = FontWeight.SemiBold,
                                color = if (tint == null) p.primaryDark else ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = highlight(d.content.ifBlank { "（无内容）" }, query, p.primarySoft, ink),
                        fontSize = 15.sp,
                        fontFamily = Fonts.cn,
                        color = ink,
                        lineHeight = 23.sp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val cover = d.allImageNames.firstOrNull()
                    if (cover != null) {
                        Spacer(Modifier.width(10.dp))
                        ThumbImage(cover, Modifier.size(64.dp).clip(RoundedCornerShape(Dim.radiusXs)))
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, null, tint = p.sub, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(Dates.time(d.createTime), fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
                    val imgCount = d.allImageNames.size
                    if (imgCount > 0) {
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Default.Image, null, tint = p.sub, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("$imgCount", fontSize = 11.sp, fontFamily = Fonts.num, color = p.sub)
                    }
                    if (d.address.isNotBlank()) {
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Default.LocationOn, null, tint = p.sub, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(2.dp))
                        Text(
                            d.address,
                            fontSize = 11.sp,
                            fontFamily = Fonts.cn,
                            color = p.sub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.MoreHoriz, "更多", tint = p.sub, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            MenuItem(if (d.isPinned) "取消置顶" else "置顶", Icons.Default.PushPin) { menu = false; onPin() }
                            MenuItem("编辑", Icons.Default.Edit) { menu = false; onEdit() }
                            MenuItem("分享", Icons.Default.Share) { menu = false; onShare() }
                            MenuItem("复制文字", Icons.Default.ContentCopy) { menu = false; onCopy() }
                            MenuItem("卡片底色", Icons.Default.Palette) { menu = false; onColor() }
                            MenuItem("删除", Icons.Default.DeleteOutline, danger = true) { menu = false; onDelete() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, icon: ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    val p = palette()
    DropdownMenuItem(
        text = { Text(text, fontFamily = Fonts.cn, fontSize = 13.sp, color = if (danger) p.danger else p.text) },
        leadingIcon = {
            Icon(icon, null, tint = if (danger) p.danger else p.sub, modifier = Modifier.size(17.dp))
        },
        onClick = onClick,
    )
}

/** 关键词高亮：命中的片段铺一层浅底 */
@Composable
private fun highlight(text: String, query: String, bg: Color, ink: Color) = buildAnnotatedString {
    append(text)
    if (query.isBlank()) return@buildAnnotatedString
    var i = text.indexOf(query, ignoreCase = true)
    var guard = 0
    while (i >= 0 && guard++ < 40) {
        addStyle(SpanStyle(background = bg, color = ink), i, i + query.length)
        i = text.indexOf(query, startIndex = i + query.length, ignoreCase = true)
    }
}

/** 本地图片缩略图；解码失败显示占位 */
@Composable
fun ThumbImage(name: String, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val p = palette()
    val bmp = remember(name) {
        runCatching {
            val f = ImageStore.localFile(ctx, name)
            if (!f.exists()) null else {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(f.absolutePath, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 320) sample *= 2
                android.graphics.BitmapFactory.decodeFile(
                    f.absolutePath,
                    android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
                )
            }
        }.getOrNull()
    }
    Box(modifier.background(p.fill), contentAlignment = Alignment.Center) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else {
            Icon(Icons.Default.Image, null, tint = p.sub, modifier = Modifier.size(18.dp))
        }
    }
}
