package com.diary.lite

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
            Modifier.fillMaxWidth().padding(start = Dim.page, end = Dim.page, top = 6.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TimelineFilter.entries.forEach { f ->
                FilterChip(text = f.label, selected = f == filter, onClick = { onFilter(f) })
            }
        }
        if (query.isNotBlank() || filter != TimelineFilter.ALL) {
            Text(
                "找到 $total 篇" + if (query.isNotBlank()) " · 关键词「$query」" else "",
                fontSize = 12.sp,
                fontFamily = Fonts.cn,
                color = p.sub,
                modifier = Modifier.padding(start = Dim.page, end = Dim.page, top = 6.dp, bottom = 2.dp),
            )
        }

        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(bottom = 96.dp), contentAlignment = Alignment.Center) {
                if (diaries.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.EditNote,
                        title = "奶龙还没记下第一页",
                        subtitle = "热爱记录的奶龙，从这一页开始吧",
                        actionLabel = "开始写",
                        onAction = onWrite,
                    )
                } else {
                    EmptyState(
                        icon = Icons.Default.EditNote,
                        title = "奶龙没找到这一页",
                        subtitle = if (query.isNotBlank()) "换个关键词，或者清掉筛选条件" else "这个筛选条件下奶龙还没记过",
                        actionLabel = "清掉筛选",
                        onAction = { onQuery(""); onFilter(TimelineFilter.ALL) },
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = Dim.listBottom),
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

/** 筛选药丸：比通用 Pill 大一号，选中是主色底，未选中是 fill 浅底带描边。 */
@Composable
private fun FilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val p = palette()
    Box(
        Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) p.primary else p.fill)
            .then(
                if (selected) Modifier
                else Modifier.border(1.dp, p.border, RoundedCornerShape(999.dp))
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 14.sp,
            fontFamily = Fonts.cn,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) p.onPrimary else p.sub,
            maxLines = 1,
        )
    }
}

/** 卡片上的标签/置顶小药丸：按标签名轮换强调色/粉/绿/奶黄，像效果图彩色小贴纸。 */
@Composable
private fun TagChip(text: String, leading: ImageVector? = null) {
    val p = palette()
    val (bg, fg) = if (leading != null) {
        Color(0xFFFFF0C9) to Color(0xFF9A6A10)
    } else when (kotlin.math.abs(text.hashCode()) % 3) {
        0 -> p.decoAccentSoft to p.decoAccent
        1 -> p.decoPinkSoft to p.decoPink
        else -> p.decoGreenSoft to p.decoGreen
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, null, tint = fg, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text,
            fontSize = 12.sp,
            fontFamily = Fonts.cn,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 月份分组头：吸顶，主色小圆点 + 大号粗标题 + 篇数小药丸。 */
@Composable
private fun MonthHeader(label: String, count: Int, pinned: Boolean) {
    val p = palette()
    Row(
        Modifier
            .fillMaxWidth()
            .background(p.bg)
            .padding(start = Dim.page, end = Dim.page, top = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(p.decoAccent))
        Spacer(Modifier.width(4.dp))
        Box(Modifier.size(6.dp).clip(CircleShape).background(p.decoPink))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 18.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = p.textDark)
        if (pinned) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Default.PushPin, null, tint = p.primary, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(p.divider))
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(p.decoAccentSoft)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                "$count 篇",
                fontSize = 11.sp,
                fontFamily = Fonts.cn,
                fontWeight = FontWeight.Bold,
                color = p.decoAccent,
                maxLines = 1,
            )
        }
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
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(start = Dim.page, end = Dim.page, bottom = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // 左侧日期栏：日期和星期收进同一颗竖胶囊，不再上下脱节
        Column(
            Modifier.width(56.dp).padding(top = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .width(54.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .background(if (selected) p.decoAccentSoft else p.fill)
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    Dates.day(d.createTime),
                    fontSize = 24.sp,
                    fontFamily = Fonts.day,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) p.decoAccent else p.textDark,
                    lineHeight = 26.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    Dates.week(d.createTime),
                    fontSize = 10.sp,
                    fontFamily = Fonts.cn,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) p.decoAccent else p.sub,
                    maxLines = 1,
                )
                if (d.isPinned) {
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.size(6.dp).clip(CircleShape).background(p.primary))
                }
            }
        }
        Spacer(Modifier.width(12.dp))

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = tint ?: p.card,
            border = BorderStroke(
                if (selected) 1.5.dp else 1.dp,
                if (selected) p.primary.copy(alpha = 0.7f) else p.border,
            ),
            shadowElevation = if (selected) 8.dp else 3.dp,
            modifier = Modifier.weight(1f),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                val tag = d.displayTag
                if (tag.isNotBlank() || d.isPinned) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (d.isPinned) {
                            TagChip(text = "置顶", leading = Icons.Default.PushPin)
                            if (tag.isNotBlank()) Spacer(Modifier.width(6.dp))
                        }
                        if (tag.isNotBlank()) {
                            TagChip(text = tag)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = highlight(d.content.ifBlank { "（无内容）" }, query, p.primarySoft, ink),
                        fontSize = 15.sp,
                        fontFamily = Fonts.cn,
                        color = ink,
                        lineHeight = 24.sp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val cover = d.allImageNames.firstOrNull()
                    if (cover != null) {
                        Spacer(Modifier.width(12.dp))
                        ThumbImage(cover, Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)))
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, null, tint = p.sub, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(Dates.time(d.createTime), fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub, maxLines = 1)
                    val imgCount = d.allImageNames.size
                    if (imgCount > 0) {
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Default.Image, null, tint = p.sub, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("$imgCount", fontSize = 11.sp, fontFamily = Fonts.num, color = p.sub, maxLines = 1)
                    }
                    if (d.address.isNotBlank()) {
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Default.LocationOn, null, tint = p.sub, modifier = Modifier.size(13.dp))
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
                    // 卡片小装饰：三颗糖果点，效果图同款
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(p.decoAccent.copy(alpha = 0.7f)))
                        Spacer(Modifier.width(4.dp))
                        Box(Modifier.size(5.dp).clip(CircleShape).background(p.decoPink.copy(alpha = 0.7f)))
                        Spacer(Modifier.width(4.dp))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFFC94D).copy(alpha = 0.85f)))
                    }
                    Spacer(Modifier.width(8.dp))
                    Box {
                        IconButton(
                            onClick = { menu = true },
                            modifier = Modifier.size(28.dp).clip(CircleShape).background(p.fill),
                        ) {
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
