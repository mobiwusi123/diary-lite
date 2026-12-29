package com.diary.lite

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置页。
 *
 * 旧版是一个 0.92 宽的弹窗，四段内容挤在一条滚动里，
 * 背景图选项和开关混在别处，账号保存和测试连接也分不清哪个生效。
 * 现在改成整页：同步 / 外观 / 备份 / 关于四组，每组一张卡，账号改完立即生效。
 */
@Composable
fun SettingsScreen(
    dav: WebDavSync,
    themeMode: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    accent: Accent,
    onAccent: (Accent) -> Unit,
    annotationStore: AnnotationStore,
    onImport: (String) -> Unit,
    onNotice: (String, Tone) -> Unit,
    onBack: () -> Unit,
    versionName: String,
) {
    val ctx = LocalContext.current
    val p = palette()
    val scope = rememberCoroutineScope()

    var server by remember { mutableStateOf(dav.server) }
    var account by remember { mutableStateOf(dav.account) }
    var password by remember { mutableStateOf(dav.password) }
    var showPwd by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    var bgName by remember { mutableStateOf(Bg.name(ctx)) }
    var bgAlpha by remember { mutableStateOf(Bg.alpha(ctx)) }
    var bgEdit by remember { mutableStateOf(Bg.editEnabled(ctx)) }
    var bgDetail by remember { mutableStateOf(Bg.detailEnabled(ctx)) }

    fun saveAccount() {
        dav.server = server
        dav.account = account
        dav.password = password
        onNotice("账号已保存", Tone.GOOD)
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                }.getOrDefault("")
            }
            onImport(text)
        }
    }
    val annotationPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                    val (added, total) = ReadingMarks.importJson(ctx, annotationStore, text)
                    if (total == 0) "导入失败：不是有效的标注文件" to false
                    else "导入完成：新增 $added 条，共 $total 条" to true
                }.getOrElse { "导入失败：${it.message}" to false }
            }
            onNotice(msg.first, if (msg.second) Tone.GOOD else Tone.BAD)
        }
    }
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val n = withContext(Dispatchers.IO) { Bg.import(ctx, uri) }
            if (n != null) { Bg.set(ctx, n, bgAlpha); bgName = n }
        }
    }

    BackHandler { onBack() }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        PageBar(title = "设置", onBack = onBack)

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // ── 同步 ──
            SectionHeader("同步 · 坚果云 WebDAV")
            AppCard(padding = PaddingValues(Dim.pad)) {
                AppField(server, { server = it }, "服务器地址")
                Spacer(Modifier.height(10.dp))
                AppField(account, { account = it }, "账号（邮箱）")
                Spacer(Modifier.height(10.dp))
                AppField(
                    password, { password = it }, "应用密码",
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    trailing = {
                        IconButton(onClick = { showPwd = !showPwd }, modifier = Modifier.size(28.dp)) {
                            Icon(
                                if (showPwd) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                "显示密码", tint = p.sub, modifier = Modifier.size(17.dp),
                            )
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "在坚果云「账户信息 → 安全选项 → 添加应用密码」生成，不要用登录密码。密码用 Android Keystore 加密保存。",
                    fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub, lineHeight = 16.sp,
                )
                dav.passwordError()?.let {
                    Spacer(Modifier.height(6.dp))
                    Text("密码解密失败：$it", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.danger)
                }
                testResult?.let { (text, ok) ->
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
                            null, tint = if (ok) p.success else p.danger, modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(text, fontSize = 12.sp, fontFamily = Fonts.cn, color = p.text)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(
                        text = if (testing) "测试中…" else "测试连接",
                        enabled = !testing,
                        onClick = {
                            saveAccount()
                            scope.launch {
                                testing = true
                                testResult = null
                                val r = withContext(Dispatchers.IO) {
                                    runCatching { dav.test() }.getOrElse { "错误：${it.message}" }
                                }
                                testResult = r to r.startsWith("连接成功")
                                testing = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryButton(text = "保存", onClick = { saveAccount() }, modifier = Modifier.weight(1f))
                }
            }

            // ── 外观 ──
            SectionHeader("外观")
            AppCard(padding = PaddingValues(vertical = 4.dp)) {
                SettingRow(title = "主题", subtitle = "跟随系统 / 浅色 / 深色", icon = Icons.Default.ColorLens) {}
                Segmented(
                    options = listOf(
                        ThemeMode.SYSTEM to "跟随系统",
                        ThemeMode.LIGHT to "浅色",
                        ThemeMode.DARK to "深色",
                    ),
                    selected = themeMode,
                    onSelect = onTheme,
                    modifier = Modifier.padding(horizontal = Dim.pad, vertical = 6.dp),
                )
                Hairline(Modifier.padding(horizontal = Dim.pad))
                SettingRow(title = "强调色", subtitle = accent.label, icon = Icons.Default.Palette) {}
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Dim.pad, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Accent.entries.forEach { a ->
                        val on = a == accent
                        val swatch = if (p.isDark) a.darkPrimary else a.lightPrimary
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .then(
                                        if (on) Modifier.border(2.dp, p.textDark, CircleShape)
                                        else Modifier.border(1.dp, p.border, CircleShape)
                                    )
                                    .clickable { onAccent(a) }
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                a.label,
                                fontSize = 11.sp,
                                fontFamily = Fonts.cn,
                                color = if (on) p.textDark else p.sub,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
                Hairline(Modifier.padding(horizontal = Dim.pad))
                SettingRow(
                    title = "背景图",
                    subtitle = if (bgName == null) "未设置，编辑页和详情页可以铺一张图" else "已设置",
                    icon = Icons.Default.Wallpaper,
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GhostButton(
                                text = if (bgName == null) "选择" else "更换",
                                onClick = { bgPicker.launch("image/*") },
                                modifier = Modifier.width(72.dp),
                            )
                            if (bgName != null) {
                                Spacer(Modifier.width(8.dp))
                                GhostButton(
                                    text = "清除",
                                    danger = true,
                                    onClick = { Bg.clear(ctx); bgName = null },
                                    modifier = Modifier.width(72.dp),
                                )
                            }
                        }
                    },
                )
                if (bgName != null) {
                    Text(
                        "卡片不透明度 ${(bgAlpha * 100).toInt()}%",
                        fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub,
                        modifier = Modifier.padding(horizontal = Dim.pad, vertical = 4.dp),
                    )
                    androidx.compose.material3.Slider(
                        value = bgAlpha,
                        onValueChange = { bgAlpha = it; Bg.setAlpha(ctx, it) },
                        valueRange = 0.2f..1f,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = p.primary, activeTrackColor = p.primary,
                        ),
                        modifier = Modifier.padding(horizontal = Dim.pad),
                    )
                    SwitchRow(
                        title = "编辑页铺底",
                        subtitle = "写日记时显示背景图",
                        checked = bgEdit,
                        onChange = { bgEdit = it; Bg.setEnabled(ctx, bgEdit, bgDetail) },
                    )
                    SwitchRow(
                        title = "详情页铺底",
                        subtitle = "看日记时显示背景图",
                        checked = bgDetail,
                        onChange = { bgDetail = it; Bg.setEnabled(ctx, bgEdit, bgDetail) },
                    )
                }
            }

            // ── 备份 ──
            SectionHeader("导入 / 备份")
            AppCard(padding = PaddingValues(vertical = 4.dp)) {
                SettingRow(
                    title = "导入 diary.json",
                    subtitle = "按 uuid 合并，不覆盖本地较新的日记",
                    icon = Icons.Default.Backup,
                    onClick = { importPicker.launch("*/*") },
                )
                Hairline(Modifier.padding(horizontal = Dim.pad))
                SettingRow(
                    title = "导出阅读标注",
                    subtitle = "日记划线和书本划线，存成 annotations.json",
                    icon = Icons.Default.Bookmarks,
                    onClick = {
                        val json = ReadingMarks.exportJson(ctx, annotationStore)
                        val total = annotationStore.loadAll().size + ReadingMarks.bookAnnotations(ctx).size
                        if (total == 0) onNotice("还没有划线或笔记可导出", Tone.WARN)
                        else Share.shareFile(ctx, "annotations.json", json)
                    },
                )
                Hairline(Modifier.padding(horizontal = Dim.pad))
                SettingRow(
                    title = "导入阅读标注",
                    subtitle = "按 id 合并，取较新的一条",
                    icon = Icons.Default.Cloud,
                    onClick = { annotationPicker.launch("*/*") },
                )
            }

            // ── 关于 ──
            SectionHeader("关于")
            NailongProfileCard()
            Spacer(Modifier.height(12.dp))
            AppCard(padding = PaddingValues(Dim.pad)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MascotArt(Mascot.FROG, size = 48.dp, bob = false, zoom = 1.2f)
                    Spacer(Modifier.width(8.dp))
                    Text("阅记 $versionName", fontSize = 14.sp, fontFamily = Fonts.cn,
                        fontWeight = FontWeight.SemiBold, color = p.textDark)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "这里住着一只热爱记录与阅读的奶龙。本地优先，只同步到你自己的 WebDAV。删除是软删除，多端同步时能正确传播。" +
                        "日记导出在时间线右上角。",
                    fontSize = 12.sp, fontFamily = Fonts.cn, color = p.sub, lineHeight = 18.sp,
                )
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** 旧名保留：导出对话框独立放这里，列表页右上角调用 */
@Composable
fun ExportDialog(diaries: List<Diary>, onDismiss: () -> Unit, onMsg: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = palette()
    var from by remember { mutableStateOf(Dates.iso(diaries.minOfOrNull { it.createTime } ?: System.currentTimeMillis())) }
    var to by remember { mutableStateOf(Dates.iso(System.currentTimeMillis())) }
    var useRange by remember { mutableStateOf(false) }
    var rangeInvalid by remember { mutableStateOf(false) }

    fun getList(): List<Diary> {
        if (!useRange) return diaries
        val f = Dates.parseIso(from)
        val t = Dates.parseIso(to)
        if (f == null || t == null || f > t) { rangeInvalid = true; return emptyList() }
        rangeInvalid = false
        return Share.inRange(diaries, f, t + 24L * 3600 * 1000)
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card,
        shape = RoundedCornerShape(22.dp),
        title = { Text("导出 / 分享", fontFamily = Fonts.cn, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textDark) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwitchRow(
                    title = "按日期范围",
                    subtitle = "含起止日",
                    checked = useRange,
                    onChange = { useRange = it },
                )
                if (useRange) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppField(from, { from = it }, "起 2026-01-01", modifier = Modifier.weight(1f))
                        AppField(to, { to = it }, "止 2026-12-31", modifier = Modifier.weight(1f))
                    }
                }
                if (rangeInvalid) {
                    Text("日期格式不对，或起始晚于结束", fontSize = 11.sp, fontFamily = Fonts.cn, color = p.danger)
                }
                listOf(
                    Triple("Markdown", "md", "纯文本，适合归档"),
                    Triple("JSON", "json", "与 diary.json 同结构"),
                    Triple("CSV", "csv", "表格，Excel 可开"),
                ).forEach { (label, kind, hint) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Dim.radiusSm)).clickable {
                            val list = getList()
                            if (list.isEmpty() && useRange) { onMsg("所选范围没有日记"); return@clickable }
                            val name = "diary_${Dates.iso(System.currentTimeMillis())}.$kind"
                            val text = when (kind) {
                                "json" -> Share.json(list)
                                "csv" -> Share.csv(list)
                                else -> Share.many(list)
                            }
                            runCatching { Share.shareFile(ctx, name, text) }
                                .onFailure { onMsg("导出失败：${it.message}") }
                            onMsg("已生成 $name（${list.size} 篇）")
                        }.padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 14.sp, fontFamily = Fonts.cn, color = p.textDark)
                            Text(hint, fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub)
                        }
                        Text("导出 ›", fontSize = 13.sp, fontFamily = Fonts.cn, color = p.primaryDark)
                    }
                }
                GhostButton(
                    text = "连图片一起分享",
                    onClick = {
                        val list = getList()
                        if (list.isEmpty() && useRange) { onMsg("所选范围没有日记"); return@GhostButton }
                        Share.shareWithImages(ctx, "我的日记", Share.many(list), list)
                        onDismiss()
                    },
                )
                Text(
                    "导出走系统分享面板。JSON 可以直接导入「一本日记」或另一台设备。",
                    fontSize = 11.sp, fontFamily = Fonts.cn, color = p.sub, lineHeight = 16.sp,
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("关闭", fontFamily = Fonts.cn, fontSize = 13.sp, color = p.primaryDark)
            }
        },
    )
}
