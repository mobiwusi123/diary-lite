package com.diary.lite

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
 * 日记详情。
 *
 * 旧版详情页把删除按钮放在顶栏，又在菜单里放一遍；「阅读」入口夹在中间像个次要功能。
 * 现在顶栏只留编辑 / 阅读 / 更多，删除只在菜单里，长按图片可单独看。
 */
@Composable
fun DetailPane(
    d: Diary,
    dav: WebDavSync,
    onClose: (() -> Unit)?,
    onEdit: (Diary) -> Unit,
    onDelete: (Diary) -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onColor: () -> Unit,
    onPin: () -> Unit,
    onRead: (Diary) -> Unit,
    onNotice: (String, Tone) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val p = palette()
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var cloud by remember(d.uuid, d.images) { mutableStateOf<CloudState>(CloudState.Unknown) }
    var preview by remember { mutableStateOf<String?>(null) }

    val tint = d.cardTint(p)
    val ink = onTintColor(tint)

    val hasBg = remember { Bg.name(ctx) != null && Bg.detailEnabled(ctx) }
    val bgBmp = remember { if (hasBg) Bg.loadBitmap(ctx)?.asImageBitmap() else null }
    val bgAlpha = remember { Bg.alpha(ctx) }

    LaunchedEffect(d.uuid, d.images) {
        if (dav.account.isEmpty() || d.allImageNames.isEmpty()) { cloud = CloudState.Unknown; return@LaunchedEffect }
        val missing = withContext(Dispatchers.IO) { runCatching { dav.missingLocalImages(d) }.getOrNull() }
        cloud = when {
            missing == null -> CloudState.Unknown
            missing > 0 -> CloudState.Pending(missing)
            else -> CloudState.Uploaded
        }
    }

    Box(modifier.fillMaxSize().background(p.bg)) {
    if (bgBmp != null) {
        Image(
            bitmap = bgBmp,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (bgBmp != null) p.card.copy(alpha = 0.86f) else Color.Transparent)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    Dates.date(d.createTime),
                    fontSize = 19.sp,
                    fontFamily = Fonts.cn,
                    fontWeight = FontWeight.Bold,
                    color = p.textDark,
                )
                Text(
                    "${Dates.week(d.createTime)} ${Dates.time(d.createTime)} · ${d.content.length} 字",
                    fontSize = 11.sp,
                    fontFamily = Fonts.cn,
                    color = p.sub,
                )
            }
            IconButton(onClick = { onEdit(d) }) { Icon(Icons.Default.Edit, "编辑", tint = p.textDark) }
            IconButton(onClick = { onRead(d) }) { Icon(Icons.Default.MenuBook, "阅读", tint = p.textDark) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreHoriz, "更多", tint = p.textDark) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (d.isPinned) "取消置顶" else "置顶", fontFamily = Fonts.cn, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.PushPin, null, tint = p.sub, modifier = Modifier.size(17.dp)) },
                        onClick = { menu = false; onPin() },
                    )
                    DropdownMenuItem(
                        text = { Text("分享", fontFamily = Fonts.cn, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Share, null, tint = p.sub, modifier = Modifier.size(17.dp)) },
                        onClick = { menu = false; onShare() },
                    )
                    DropdownMenuItem(
                        text = { Text("复制文字", fontFamily = Fonts.cn, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = p.sub, modifier = Modifier.size(17.dp)) },
                        onClick = { menu = false; onCopy() },
                    )
                    DropdownMenuItem(
                        text = { Text("卡片底色", fontFamily = Fonts.cn, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Palette, null, tint = p.sub, modifier = Modifier.size(17.dp)) },
                        onClick = { menu = false; onColor() },
                    )
                    DropdownMenuItem(
                        text = { Text("删除", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.danger) },
                        leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = p.danger, modifier = Modifier.size(17.dp)) },
                        onClick = { menu = false; confirmDelete = true },
                    )
                }
            }
            if (onClose != null) {
                TextButton(onClick = onClose) { Text("关闭", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.sub) }
            }
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = Dim.page, vertical = 8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(Dim.radius),
                color = (tint ?: p.card).copy(alpha = if (bgBmp != null) bgAlpha else 1f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    p.border.copy(alpha = if (bgBmp != null) bgAlpha else 1f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
                    val tag = d.displayTag
                    if (tag.isNotBlank() || d.isPinned) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (d.isPinned) {
                                Pill(text = "置顶", selected = true, leading = Icons.Default.PushPin)
                                if (tag.isNotBlank()) Spacer(Modifier.width(8.dp))
                            }
                            if (tag.isNotBlank()) {
                                Text(
                                    tag,
                                    fontSize = 13.sp,
                                    fontFamily = Fonts.cn,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (tint == null) p.primaryDark else ink,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    Text(
                        d.content.ifBlank { "（无内容）" },
                        fontSize = 16.sp,
                        lineHeight = 29.sp,
                        fontFamily = Fonts.cn,
                        color = ink,
                    )

                    if (d.allImageNames.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        ImagesSection(d, dav, onPreview = { preview = it })
                    }
                }
            }

            // 元信息：地点 / 天气 / 设备
            val meta = buildList {
                if (d.address.isNotBlank()) add(Triple(Icons.Default.LocationOn, "地点", d.address))
                if (d.weather.isNotBlank() || d.temperature.isNotBlank()) {
                    add(Triple(Icons.Default.WbSunny, "天气", "${d.weather} ${d.temperature}".trim()))
                }
                if (d.device.isNotBlank()) add(Triple(Icons.Default.Edit, "设备", d.device))
            }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                AppCard(padding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
                    meta.forEachIndexed { i, (icon, label, value) ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = Dim.pad, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(icon, null, tint = p.sub, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(label, fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub, modifier = Modifier.width(40.dp))
                            Text(value, fontSize = 13.sp, fontFamily = Fonts.cn, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (i < meta.lastIndex) Hairline(Modifier.padding(horizontal = Dim.pad))
                    }
                }
            }

            // 图片上云状态
            val cs = cloud
            if (cs != CloudState.Unknown) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(Dim.radiusSm),
                    color = p.primarySoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (cs == CloudState.Uploaded) Icons.Default.CloudDone else Icons.Default.CloudUpload,
                            null,
                            tint = p.primaryDark,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (cs) {
                                is CloudState.Pending -> "有 ${cs.count} 张图片还没上云"
                                else -> "图片已在云端"
                            },
                            Modifier.weight(1f),
                            fontSize = 12.sp,
                            fontFamily = Fonts.cn,
                            color = p.text,
                        )
                        if (cs is CloudState.Pending) {
                            var working by remember { mutableStateOf(false) }
                            TextButton(
                                enabled = !working,
                                onClick = {
                                    working = true
                                    scope.launch {
                                        val n = withContext(Dispatchers.IO) {
                                            runCatching { dav.uploadMissing(listOf(d), force = false) }.getOrDefault(0)
                                        }
                                        working = false
                                        cloud = if (n > 0) CloudState.Uploaded else CloudState.Pending(cs.count)
                                        onNotice(if (n > 0) "已上传 $n 张图片" else "云端已是最新", Tone.GOOD)
                                    }
                                },
                            ) {
                                if (working) {
                                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp, color = p.primaryDark)
                                } else {
                                    Text("立即上传", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.primaryDark)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "删除这篇日记？",
            text = "本地移除，并在多端同步时一并删除。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = { onDelete(d) },
            onDismiss = { confirmDelete = false },
        )
    }

    preview?.let { name ->
        ImagePreviewDialog(name, onDismiss = { preview = null })
    }
}

sealed interface CloudState {
    data object Unknown : CloudState
    data object Uploaded : CloudState
    data class Pending(val count: Int) : CloudState
}

/** 图片区：本地有就直读，没有就从 WebDAV 下载 */
@Composable
fun ImagesSection(d: Diary, dav: WebDavSync, onPreview: (String) -> Unit = {}) {
    val ctx = LocalContext.current
    val p = palette()
    val remoteUrls = remember(d.images) {
        d.images.split("|").filter { it.startsWith("http") }.associateBy { it.substringAfterLast('/') }
    }
    var items by remember(d.uuid, d.images) { mutableStateOf<List<Pair<String, android.graphics.Bitmap>>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(d.uuid, d.images) {
        loading = true
        err = null
        val out = withContext(Dispatchers.IO) {
            val list = mutableListOf<Pair<String, android.graphics.Bitmap>>()
            d.allImageNames.forEach { n ->
                val local = ImageStore.localFile(ctx, n)
                var f: java.io.File? = if (local.exists() && local.length() > 0) local else dav.downloadImage(n)
                if (f == null) {
                    // 原版远程直链（不在 /diary/ 下）
                    val url = remoteUrls[n] ?: return@forEach
                    val dest = java.io.File(ImageStore.dir(ctx), n)
                    val ok = runCatching {
                        val req = okhttp3.Request.Builder().url(url).get().build()
                        okhttp3.OkHttpClient().newCall(req).execute().use { r ->
                            if (!r.isSuccessful) false
                            else { dest.writeBytes(r.body?.bytes() ?: ByteArray(0)); true }
                        }
                    }.getOrDefault(false)
                    if (ok) f = dest
                }
                if (f == null) { err = "下载失败：$n"; return@forEach }
                val bmp = dav.decodeFile(f, 1400)
                    ?: runCatching { android.graphics.BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
                if (bmp == null) err = "解码失败：$n" else list.add(n to bmp)
            }
            list
        }
        items = out
        loading = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { (name, bmp) ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dim.radiusSm))
                    .clickable { onPreview(name) },
                contentScale = ContentScale.FillWidth,
            )
        }
        if (items.isEmpty() && d.allImageNames.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (loading) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = p.primary)
                Spacer(Modifier.width(8.dp))
                Text(err ?: "图片加载中…", fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
            }
        }
    }
}

/** 单图预览 */
@Composable
fun ImagePreviewDialog(name: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val p = palette()
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier.fillMaxSize().background(Color(0xE6000000)).clickable { onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = remember(name) {
                runCatching {
                    android.graphics.BitmapFactory.decodeFile(ImageStore.localFile(ctx, name).absolutePath)
                }.getOrNull()
            }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text("这张图片在本地找不到", color = Color.White, fontFamily = Fonts.cn, fontSize = 14.sp)
            }
            Text(
                "点击任意处关闭",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp,
                fontFamily = Fonts.cn,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
            )
        }
    }
}
