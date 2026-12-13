package com.diary.lite

import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EditorDialog(
    initial: Diary?,
    onDismiss: () -> Unit,
    onSave: (Diary) -> Unit
) {
    var text by remember { mutableStateOf(initial?.content ?: "") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(onClick = {
                        val now = System.currentTimeMillis()
                        val d = initial?.copy(content = text, updateTime = now)
                            ?: Diary(content = text, createTime = now, updateTime = now)
                        onSave(d)
                    }) { Text("保存") }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxSize().padding(top = 8.dp),
                    placeholder = { Text("写点什么…") },
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp)
                )
            }
        }
    }
}

@Composable
fun SettingsDialog(dav: WebDavSync, onDismiss: () -> Unit) {
    var server by remember { mutableStateOf(dav.server) }
    var account by remember { mutableStateOf(dav.account) }
    var password by remember { mutableStateOf(dav.password) }
    var showPwd by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = C_CARD, shadowElevation = 6.dp) {
            Column(Modifier.padding(0.dp)) {
                // 渐变标题头
                Box(
                    Modifier.fillMaxWidth()
                        .background(Brush.horizontalGradient(listOf(C_PRIMARY, C_PRIMARY_DARK)))
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Cloud, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("坚果云同步", fontSize = 17.sp, fontFamily = Fonts.cn,
                                fontWeight = FontWeight.Bold, color = Color.White)
                            Text("用自己的 WebDAV，不需要账号登录", fontSize = 10.sp,
                                fontFamily = Fonts.cn, color = Color.White.copy(0.75f))
                        }
                    }
                }
                Column(
                    Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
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
                                    tint = C_SUB, modifier = androidx.compose.ui.Modifier.size(18.dp))
                            }
                        }
                    )
                    Text("在坚果云「账户信息 → 安全选项 → 添加应用密码」生成，不要用登录密码。",
                        fontSize = 10.sp, fontFamily = Fonts.cn, color = C_SUB, lineHeight = 15.sp)

                    result?.let {
                        Surface(shape = RoundedCornerShape(10.dp),
                            color = if (it.startsWith("成功") || it.contains("200")) C_PRIMARY_SOFT else Color(0xFFFFF0F0)) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (it.startsWith("成功") || it.contains("200")) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    null, tint = if (it.startsWith("成功") || it.contains("200")) C_PRIMARY_DARK else Color(0xFFD9534F),
                                    modifier = androidx.compose.ui.Modifier.size(14.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(it, fontSize = 11.sp, fontFamily = Fonts.cn, color = C_TEXT)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp)) {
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
                            if (testing) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = C_PRIMARY)
                            else Text("测试连接", fontFamily = Fonts.cn, fontSize = 13.sp)
                        }
                        Button(
                            onClick = {
                                dav.server = server; dav.account = account; dav.password = password
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = C_PRIMARY),
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                        ) { Text("保存", fontFamily = Fonts.cn, fontSize = 13.sp) }
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("取消", fontFamily = Fonts.cn, fontSize = 12.sp, color = C_SUB)
                    }
                }
            }
        }
    }
}
