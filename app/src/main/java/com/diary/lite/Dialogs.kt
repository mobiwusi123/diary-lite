package com.diary.lite

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设置页：坚果云 WebDAV + 外观（主题 / 背景图）+ 导出 + 关于 */
@Composable
fun SettingsDialog(
    dav: WebDavSync, onDismiss: () -> Unit,
    themeMode: ThemeMode, onTheme: (ThemeMode) -> Unit,
    onImport: (String) -> String = { "" },
    annotationStore: AnnotationStore? = null,
    onMsg: (String) -> Unit = {},
) {
    val ctx = LocalContext.current
    val p = palette()
    var server by remember { mutableStateOf(dav.server) }
    var account by remember { mutableStateOf(dav.account) }
    var password by remember { mutableStateOf(dav.password) }
    var showPwd by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var bgName by remember { mutableStateOf(Bg.name(ctx)) }
    var bgAlpha by remember { mutableStateOf(Bg.alpha(ctx)) }
    var bgEdit by remember { mutableStateOf(Bg.editEnabled(ctx)) }
    var bgDetail by remember { mutableStateOf(Bg.detailEnabled(ctx)) }
    val scope = rememberCoroutineScope()

    var importResult by remember { mutableStateOf<String?>(null) }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            importResult = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                    onImport(text)
                }.getOrElse { "导入失败：${it.message}" }
            }
        }
    }
    var annotationResult by remember { mutableStateOf<String?>(null) }
    val annotationPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && annotationStore != null) scope.launch {
            annotationResult = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                    val (added, total) = annotationStore.importJson(text)
                    if (total == 0) "导入失败：不是有效的标注文件"
                    else "导入完成：新增 $added 条，共 $total 条标注"
                }.getOrElse { "导入失败：${it.message}" }
            }
        }
    }
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val n = withContext(Dispatchers.IO) { Bg.import(ctx, uri) }
            if (n != null) {
                Bg.set(ctx, n, bgAlpha)
                bgName = n
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(0.92f).fillMaxHeight(0.86f),
            shape = RoundedCornerShape(20.dp), color = palette().card, shadowElevation = 6.dp
        ) {
            Column {
                Box(
                    Modifier.fillMaxWidth()
                        .background(Brush.horizontalGradient(listOf(palette().primary, palette().primaryDark)))
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Settings, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("设置", fontSize = 17.sp, fontFamily = Fonts.cn,
                                fontWeight = FontWeight.Bold, color = Color.White)
                            Text("坚果云 WebDAV · 外观 · 导出", fontSize = 10.sp,
                                fontFamily = Fonts.cn, color = Color.White.copy(0.75f))
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "关闭", tint = Color.White) }
                    }
                }
                Column(
                    Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionTitle("坚果云同步")
                    OutlinedTextField(
                        server, { server = it }, label = { Text("服务器", fontFamily = Fonts.cn, fontSize = 12.sp) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, fontFamily = Fonts.cn)
                    )
                    OutlinedTextField(
                        account, { account = it }, label = { Text("账号（邮箱）", fontFamily = Fonts.cn, fontSize = 12.sp) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, fontFamily = Fonts.cn)
                    )
                    OutlinedTextField(
                        password, { password = it }, label = { Text("应用密码", fontFamily = Fonts.cn, fontSize = 12.sp) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = if (showPwd) androidx.compose.ui.text.input.VisualTransformation.None
                        else PasswordVisualTransformation(),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, fontFamily = Fonts.cn),
                        trailingIcon = {
                            IconButton(onClick = { showPwd = !showPwd }) {
                                Icon(if (showPwd) Icons.Default.VisibilityOff else Icons.Default.Visibility, null,
                                    tint = palette().sub, modifier = Modifier.size(18.dp))
                            }
                        }
                    )
                    Text("在坚果云「账户信息 → 安全选项 → 添加应用密码」生成，不要用登录密码。密码用 Android Keystore 加密保存。",
                        fontSize = 10.sp, fontFamily = Fonts.cn, color = palette().sub, lineHeight = 15.sp)

                    result?.let {
                        val ok = it.startsWith("连接成功") || it.contains("成功")
                        Surface(shape = RoundedCornerShape(10.dp),
                            color = if (ok) palette().primarySoft else Color(0x33D9534F)) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    null, tint = if (ok) palette().primaryDark else palette().danger,
                                    modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(it, fontSize = 11.sp, fontFamily = Fonts.cn, color = palette().text)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                dav.server = server; dav.account = account; dav.password = password
                                scope.launch {
                                    testing = true; result = null
                                    result = withContext(Dispatchers.IO) {
                                        runCatching { dav.test() }.getOrElse { "错误：${it.message}" }
                                    }
                                    testing = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) {
                            if (testing) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = palette().primary)
                            else Text("测试连接", fontFamily = Fonts.cn, fontSize = 13.sp)
                        }
                        Button(
                            onClick = {
                                dav.server = server; dav.account = account; dav.password = password
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette().primary, contentColor = palette().onPrimary),
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text("保存", fontFamily = Fonts.cn, fontSize = 13.sp) }
                    }

                    Spacer(Modifier.height(4.dp))
                    SectionTitle("导入 / 导出")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { importPicker.launch("*/*") },
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text("导入 diary.json", fontFamily = Fonts.cn, fontSize = 12.sp) }
                    }
                    importResult?.let {
                        Text(it, fontSize = 10.sp, fontFamily = Fonts.cn, color = p.primaryDark)
                    }
                    Text("选择「一本日记」导出的 diary.json，按 uuid 合并，不会覆盖本地较新的日记。导出入口在首页右上角「更多」里。",
                        fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub, lineHeight = 15.sp)

                    if (annotationStore != null) {
                        Spacer(Modifier.height(2.dp))
                        SectionTitle("阅读标注备份")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    val json = annotationStore.exportJson()
                                    if (json == "[]") onMsg("还没有划线或笔记可导出")
                                    else Share.shareFile(ctx, "annotations.json", json)
                                },
                                shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                            ) { Text("导出标注", fontFamily = Fonts.cn, fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { annotationPicker.launch("*/*") },
                                shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                            ) { Text("导入标注", fontFamily = Fonts.cn, fontSize = 12.sp) }
                        }
                        annotationResult?.let {
                            Text(it, fontSize = 10.sp, fontFamily = Fonts.cn, color = p.primaryDark)
                        }
                        Text("划线和笔记独立存 annotations.json，不随 WebDAV 同步。换机前导出、到新机导入即可保留标注。",
                            fontSize = 10.sp, fontFamily = Fonts.cn, color = p.sub, lineHeight = 15.sp)
                    }

                    Spacer(Modifier.height(4.dp))
                    SectionTitle("外观")
                    Text("主题", fontSize = 12.sp, fontFamily = Fonts.cn, color = palette().sub)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ThemeMode.SYSTEM to "跟随系统", ThemeMode.LIGHT to "浅色", ThemeMode.DARK to "深色").forEach { (m, label) ->
                            val sel = themeMode == m
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) palette().primary else palette().primarySoft,
                                modifier = Modifier.weight(1f).clickable { onTheme(m) }
                            ) {
                                Text(label, Modifier.padding(vertical = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    fontSize = 12.sp, fontFamily = Fonts.cn,
                                    color = if (sel) palette().onPrimary else palette().primaryDark)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("背景图", fontSize = 12.sp, fontFamily = Fonts.cn, color = palette().text)
                            Text(if (bgName == null) "未设置（编辑页、详情页铺底）" else "已设置，长按可更换",
                                fontSize = 10.sp, fontFamily = Fonts.cn, color = palette().sub)
                        }
                        OutlinedButton(onClick = { bgPicker.launch("image/*") }, shape = RoundedCornerShape(10.dp)) {
                            Text(if (bgName == null) "选择" else "更换", fontFamily = Fonts.cn, fontSize = 12.sp)
                        }
                        if (bgName != null) {
                            Spacer(Modifier.width(6.dp))
                            TextButton(onClick = { Bg.clear(ctx); bgName = null }) {
                                Text("清除", fontFamily = Fonts.cn, fontSize = 12.sp, color = palette().danger)
                            }
                        }
                    }
                    if (bgName != null) {
                        Text("卡片不透明度 ${(bgAlpha * 100).toInt()}%", fontSize = 10.sp, fontFamily = Fonts.cn, color = palette().sub)
                        Slider(
                            value = bgAlpha, onValueChange = {
                                bgAlpha = it
                                Bg.setAlpha(ctx, it)
                            }, valueRange = 0.2f..1f, colors = SliderDefaults.colors(
                                thumbColor = palette().primary, activeTrackColor = palette().primary
                            )
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(bgEdit, { bgEdit = it; Bg.setEnabled(ctx, bgEdit, bgDetail) })
                            Text("编辑页使用背景图", fontSize = 12.sp, fontFamily = Fonts.cn, color = palette().text)
                            Spacer(Modifier.width(12.dp))
                            Checkbox(bgDetail, { bgDetail = it; Bg.setEnabled(ctx, bgEdit, bgDetail) })
                            Text("详情页使用背景图", fontSize = 12.sp, fontFamily = Fonts.cn, color = palette().text)
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    SectionTitle("关于")
                    Text("阅记 Lite 1.9 · 本地优先，只同步到你自己的 WebDAV。\n删除是软删除，多端同步时能正确传播。",
                        fontSize = 10.sp, fontFamily = Fonts.cn, color = palette().sub, lineHeight = 16.sp)
                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("关闭", fontFamily = Fonts.cn, fontSize = 12.sp, color = palette().sub)
                    }
                }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(palette().primary, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 13.sp, fontFamily = Fonts.cn, fontWeight = FontWeight.Bold, color = palette().textDark)
    }
}
