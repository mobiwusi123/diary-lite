package com.diary.lite

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.medium) {
            Column(
                Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("坚果云同步", fontSize = 17.sp)
                OutlinedTextField(server, { server = it }, label = { Text("服务器") }, singleLine = true)
                OutlinedTextField(account, { account = it }, label = { Text("账号（邮箱）") }, singleLine = true)
                OutlinedTextField(password, { password = it }, label = { Text("应用密码") }, singleLine = true)

                result?.let { Text(it, fontSize = 13.sp) }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        dav.server = server
                        dav.account = account
                        dav.password = password
                        scope.launch {
                            result = withContext(Dispatchers.IO) {
                                runCatching { dav.test() }.getOrElse { "错误：${it.message}" }
                            }
                        }
                    }) { Text("测试连接") }

                    TextButton(onClick = {
                        dav.server = server
                        dav.account = account
                        dav.password = password
                        onDismiss()
                    }) { Text("保存") }
                }
            }
        }
    }
}
