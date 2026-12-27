package com.diary.lite

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 写 / 改日记。
 *
 * 旧版正文区被标签、图片条挤在卡片里，键盘一弹就只剩几行；「取消」要点两次才退出。
 * 现在整页就是一张纸：顶栏只有返回和保存，标签收进底部工具条，正文拿到全部高度。
 */
@Composable
fun EditorScreen(
    initial: Diary?,
    dav: WebDavSync,
    onDismiss: () -> Unit,
    onSaved: (Diary, Boolean, String) -> Unit,
) {
    val ctx = LocalContext.current
    val p = palette()
    val scope = rememberCoroutineScope()
    val draft = remember(initial?.uuid) { DraftStore.load(ctx, initial?.uuid) }

    var text by remember { mutableStateOf(draft?.content ?: initial?.content ?: "") }
    var tag by remember { mutableStateOf(draft?.tag ?: initial?.displayTag ?: "") }
    var images by remember {
        mutableStateOf(draft?.images ?: initial?.let { it.localImageNames.ifEmpty { it.remoteImageNames } } ?: emptyList())
    }
    val originalImages = remember(initial) {
        initial?.let { it.localImageNames.ifEmpty { it.remoteImageNames } } ?: emptyList()
    }
    var showTag by remember { mutableStateOf(tag.isNotBlank()) }
    var restored by remember { mutableStateOf(draft != null) }
    var autoSavedAt by remember { mutableStateOf<Long?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var showBg by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    val hasBg = remember { Bg.name(ctx) != null && Bg.editEnabled(ctx) }
    val bgBmp = remember { if (hasBg) Bg.loadBitmap(ctx)?.asImageBitmap() else null }
    val alpha = remember { Bg.alpha(ctx) }
    val dirty = text.isNotBlank() || tag.isNotBlank() || images.isNotEmpty()

    // 自动存草稿：内容变了才写
    LaunchedEffect(text, tag, images) {
        if (!dirty) return@LaunchedEffect
        delay(1200)
        DraftStore.save(ctx, initial?.uuid, text, tag, images)
        autoSavedAt = System.currentTimeMillis()
    }

    val useSaf = android.os.Build.VERSION.SDK_INT < 30
    var pending by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val safPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { pending = it }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(9)
    ) { pending = it }

    LaunchedEffect(pending) {
        if (pending.isEmpty()) return@LaunchedEffect
        val batch = pending
        importing = true
        val added = withContext(Dispatchers.IO) { batch.mapNotNull { ImageStore.importFromUri(ctx, it) } }
        importing = false
        if (added.isNotEmpty()) images = images + added
        pending = emptyList()
        // 顺手在后台预上传，保存后就不用等
        if (dav.account.isNotEmpty()) {
            added.forEach { n -> scope.launch { withContext(Dispatchers.IO) { dav.uploadImageQuiet(n) } } }
        }
    }

    fun discard() {
        DraftStore.clear(ctx)
        onDismiss()
    }

    fun save() {
        if (text.isBlank() && images.isEmpty()) return
        val now = System.currentTimeMillis()
        val base = initial ?: Diary(createTime = now, updateTime = now, device = ThemePrefs.deviceName())
        val origRemote = initial?.images?.split("|")?.filter { it.isNotBlank() } ?: emptyList()
        val origLocal = initial?.localImages?.split("|")?.filter { it.isNotBlank() } ?: emptyList()
        fun nameOf(raw: String): String {
            val b = raw.substringAfterLast('/').substringBefore('?')
            return if (b.endsWith(".jpeg")) b else b.substringBeforeLast('.', b) + ".jpeg"
        }
        val origSet = (origRemote + origLocal).map { nameOf(it) }.toSet()
        val keptRemote = origRemote.filter { nameOf(it) in images }
        val keptLocal = origLocal.filter { nameOf(it) in images }
        val added = images.filter { it !in origSet }
        val result = base.copy(
            content = text.trim(),
            tag = tag.trim(),
            images = (keptRemote + added).joinToString("|"),
            localImages = (keptLocal + added).distinct().joinToString("|"),
            updateTime = now,
        )
        DraftStore.clear(ctx)
        onSaved(result, images.toSet() != originalImages.toSet(), initial?.content ?: "")
    }

    fun requestExit() {
        if (dirty) confirmDiscard = true else discard()
    }

    BackHandler { requestExit() }

    Dialog(
        onDismissRequest = { requestExit() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(Modifier.fillMaxSize().background(p.bg)) {
            if (bgBmp != null) {
                Image(
                    bitmap = bgBmp,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.fillMaxSize().imePadding()) {
                // 顶栏
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { requestExit() }) {
                        Icon(Icons.Default.Close, "取消", tint = p.textDark)
                    }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            if (initial == null) "写日记" else "编辑",
                            fontSize = 17.sp,
                            fontFamily = Fonts.cn,
                            fontWeight = FontWeight.Bold,
                            color = p.textDark,
                        )
                        Text(
                            Dates.full(initial?.createTime ?: System.currentTimeMillis()) +
                                when {
                                    restored -> " · 已恢复草稿"
                                    autoSavedAt != null -> " · 草稿已存"
                                    else -> ""
                                },
                            fontSize = 11.sp,
                            fontFamily = Fonts.cn,
                            color = p.sub,
                        )
                    }
                    PrimaryButton(
                        text = "保存",
                        onClick = { save() },
                        enabled = text.isNotBlank() || images.isNotEmpty(),
                        modifier = Modifier.width(84.dp),
                    )
                }

                // 纸面
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = Dim.page, vertical = 6.dp)
                        .clip(RoundedCornerShape(Dim.radius))
                        .background(p.card.copy(alpha = if (bgBmp != null) alpha else 1f))
                        .border(
                            1.dp,
                            p.border.copy(alpha = if (bgBmp != null) alpha else 1f),
                            RoundedCornerShape(Dim.radius),
                        ),
                ) {
                    if (images.isNotEmpty() || importing) {
                        LazyRow(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(images, key = { it }) { name ->
                                Box {
                                    ThumbImage(name, Modifier.size(76.dp).clip(RoundedCornerShape(Dim.radiusSm)))
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(3.dp)
                                            .size(20.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0x99000000))
                                            .clickable { images = images - name },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Default.Close, "删除", tint = Color.White, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }
                            if (importing) {
                                item {
                                    Box(
                                        Modifier.size(76.dp).clip(RoundedCornerShape(Dim.radiusSm)).background(p.fill),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.primary)
                                    }
                                }
                            }
                        }
                        Hairline(Modifier.padding(horizontal = 14.dp))
                    }

                    if (showTag) {
                        BasicTextField(
                            value = tag,
                            onValueChange = { tag = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 13.sp, color = p.primaryDark, fontFamily = Fonts.cn),
                            cursorBrush = SolidColor(p.primary),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                            decorationBox = { inner ->
                                if (tag.isEmpty()) {
                                    Text("标签，例如：旅行 / 读书", color = p.sub, fontSize = 13.sp, fontFamily = Fonts.cn)
                                }
                                inner()
                            },
                        )
                        Hairline(Modifier.padding(horizontal = 14.dp))
                    }

                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp),
                        cursorBrush = SolidColor(p.primary),
                        textStyle = TextStyle(
                            fontSize = 16.sp,
                            lineHeight = 29.sp,
                            color = p.text,
                            fontFamily = Fonts.cn,
                        ),
                        decorationBox = { inner ->
                            if (text.isEmpty()) {
                                Text("今天发生了什么…", color = p.sub, fontSize = 16.sp, fontFamily = Fonts.cn)
                            }
                            inner()
                        },
                    )
                }

                // 底部工具条
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToolButton(Icons.Default.AddPhotoAlternate, "图片") {
                        if (useSaf) safPicker.launch("image/*")
                        else photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                    ToolButton(Icons.Default.LocalOffer, "标签") { showTag = !showTag }
                    ToolButton(Icons.Default.Wallpaper, "背景") { showBg = true }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${text.length} 字" + if (images.isNotEmpty()) " · ${images.size} 图" else "",
                        fontSize = 11.sp,
                        fontFamily = Fonts.cn,
                        color = p.sub,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
        }
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = "放弃这次编辑？",
            text = "草稿已经自动保存，下次打开这篇还会恢复。",
            confirmLabel = "放弃",
            danger = true,
            onConfirm = { discard() },
            onDismiss = { confirmDiscard = false },
        )
    }
    if (showBg) BgDialog(ctx, onDismiss = { showBg = false })
}

@Composable
private fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val p = palette()
    Row(
        Modifier
            .clip(RoundedCornerShape(Dim.pill))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = p.sub, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub)
    }
}

/** 背景图：内置纸张 / 选择相册 / 清除 / 透明度 */
@Composable
fun BgDialog(ctx: Context, onDismiss: () -> Unit) {
    val p = palette()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(Bg.name(ctx)) }
    var alpha by remember { mutableStateOf(Bg.alpha(ctx)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val n = withContext(Dispatchers.IO) { Bg.import(ctx, uri) }
            if (n != null) { Bg.set(ctx, n, alpha); name = n }
        }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        shape = RoundedCornerShape(22.dp),
        title = { Text("背景图", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textDark) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        name == null -> "整页铺一张纸，文字区做成半透明卡片。"
                        Bg.editEnabled(ctx) && Bg.detailEnabled(ctx) -> "编辑页和详情页都铺底。"
                        Bg.editEnabled(ctx) -> "只在编辑页铺底。"
                        Bg.detailEnabled(ctx) -> "只在详情页铺底。"
                        else -> "背景图已设置，但两个页面都没打开。"
                    },
                    fontFamily = Fonts.cn, fontSize = 12.sp, color = p.sub, lineHeight = 18.sp,
                )
                Text("内置纸张", fontFamily = Fonts.cn, fontSize = 12.sp, color = p.textDark, fontWeight = FontWeight.SemiBold)
                val thumbs = remember { Bg.BUILTINS.associate { it.key to Bg.builtInBitmap(ctx, it.key)?.asImageBitmap() } }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Bg.BUILTINS.forEach { b ->
                        val active = name == "${b.key}.jpg"
                        val bmp = thumbs[b.key]
                        Column(
                            Modifier.weight(1f).clickable {
                                val n = Bg.useBuiltIn(ctx, b.key, alpha)
                                if (n != null) name = n
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(76.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.primarySoft)
                                    .then(
                                        if (active) Modifier.border(2.dp, p.primary, RoundedCornerShape(10.dp))
                                        else Modifier.border(1.dp, p.border, RoundedCornerShape(10.dp))
                                    ),
                            ) {
                                if (bmp != null) {
                                    Image(bmp, null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                b.label,
                                fontFamily = Fonts.cn,
                                fontSize = 10.sp,
                                color = if (active) p.primaryDark else p.sub,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
                Text("卡片不透明度 ${(alpha * 100).toInt()}%", fontFamily = Fonts.cn, fontSize = 12.sp, color = p.text)
                androidx.compose.material3.Slider(
                    value = alpha,
                    onValueChange = { alpha = it; Bg.setAlpha(ctx, it) },
                    valueRange = 0.2f..1f,
                    colors = androidx.compose.material3.SliderDefaults.colors(
                        thumbColor = p.primary,
                        activeTrackColor = p.primary,
                    ),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("完成", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.primaryDark)
            }
        },
        dismissButton = {
            Row {
                if (name != null) {
                    androidx.compose.material3.TextButton(onClick = { Bg.clear(ctx); name = null }) {
                        Text("清除", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.danger)
                    }
                }
                androidx.compose.material3.TextButton(onClick = { picker.launch("image/*") }) {
                    Text("相册图片", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.textDark)
                }
            }
        },
    )
}

// ── 草稿：编辑页自动保存 / 恢复（filesDir/draft.json） ────────
object DraftStore {
    private fun file(ctx: Context) = java.io.File(ctx.filesDir, "draft.json")

    fun save(ctx: Context, initialId: String?, content: String, tag: String, images: List<String>) {
        val o = org.json.JSONObject().apply {
            put("initialId", initialId ?: "")
            put("content", content)
            put("tag", tag)
            put("images", images.joinToString("|"))
            put("ts", System.currentTimeMillis())
        }
        runCatching { file(ctx).writeText(o.toString()) }
    }

    fun load(ctx: Context, initialId: String?): DraftData? {
        val f = file(ctx)
        if (!f.exists()) return null
        return runCatching {
            val o = org.json.JSONObject(f.readText())
            val d = DraftData(
                content = o.optString("content"),
                tag = o.optString("tag"),
                images = o.optString("images").split("|").filter { it.isNotBlank() },
                ts = o.optLong("ts"),
            )
            if (o.optString("initialId") == (initialId ?: "")) d else null
        }.getOrNull()
    }

    fun clear(ctx: Context) {
        runCatching { file(ctx).delete() }
    }
}

data class DraftData(val content: String, val tag: String, val images: List<String>, val ts: Long)

/** 卡片底色选择：预设色板 + 自定义 RGB */
@Composable
fun CardColorDialog(current: String, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val p = palette()
    val presets = listOf(
        "#F8F8F8", "#FFF3E0", "#FFEBEE", "#E8F5E9", "#E3F2FD",
        "#F3E5F5", "#FFFDE7", "#E0F2F1", "#FCE4EC", "#EDE7F6",
        "#FBE9E7", "#E8EAF6", "#F1F8E9", "#FFF8E1", "#E1F5FE",
    )
    val startRgb = remember(current) {
        val v = runCatching {
            android.graphics.Color.parseColor(if (current == Diary.PIN_COLOR) "#F8F8F8" else current)
        }.getOrElse { 0xFFF8F8F8.toInt() }
        Triple((v shr 16) and 255, (v shr 8) and 255, v and 255)
    }
    var r by remember { mutableStateOf(startRgb.first.toFloat()) }
    var g by remember { mutableStateOf(startRgb.second.toFloat()) }
    var b by remember { mutableStateOf(startRgb.third.toFloat()) }
    val cur = Color(android.graphics.Color.rgb(r.toInt(), g.toInt(), b.toInt()))

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        shape = RoundedCornerShape(22.dp),
        title = { Text("卡片底色", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textDark) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(Dim.radiusSm))
                        .background(cur).border(1.dp, p.border, RoundedCornerShape(Dim.radiusSm))
                )
                presets.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { hex ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(Dim.radiusXs))
                                    .background(Color(android.graphics.Color.parseColor(hex)))
                                    .border(1.dp, p.border, RoundedCornerShape(Dim.radiusXs))
                                    .clickable { onPick(android.graphics.Color.parseColor(hex)) }
                            )
                        }
                    }
                }
                Text("自定义", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
                listOf("R" to r, "G" to g, "B" to b).forEachIndexed { i, (label, value) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, fontSize = 11.sp, fontFamily = Fonts.num, color = p.sub, modifier = Modifier.width(16.dp))
                        androidx.compose.material3.Slider(
                            value = value,
                            onValueChange = { when (i) { 0 -> r = it; 1 -> g = it; else -> b = it } },
                            valueRange = 0f..255f,
                            modifier = Modifier.weight(1f),
                            colors = androidx.compose.material3.SliderDefaults.colors(
                                thumbColor = cur,
                                activeTrackColor = cur,
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { onPick(android.graphics.Color.rgb(r.toInt(), g.toInt(), b.toInt())) }
            ) { Text("用这个颜色", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.primaryDark) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("取消", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.sub)
            }
        },
    )
}
