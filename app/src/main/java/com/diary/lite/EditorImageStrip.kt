package com.diary.lite

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 编辑器里的图片条：从相册多选导入、可删除、点开预览。
 * 图片先存本地 filesDir/images，保存日记后由同步上传到 WebDAV。
 */
@Composable
fun EditorImageStrip(
    names: List<String>,
    onAdd: (List<String>) -> Unit,
    onRemove: (String) -> Unit,
    dav: WebDavSync? = null,
    autoUpload: Boolean = true,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<String?>(null) }
    var uploaded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pending by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var importing by remember { mutableStateOf(false) }

    // Android 11 及以下没有系统相册选择器，用 SAF 兜底
    val useSaf = android.os.Build.VERSION.SDK_INT < 30
    val safPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> pending = uris ?: emptyList() }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(9)
    ) { uris -> pending = uris ?: emptyList() }

    // 导入放 IO 线程，避免卡 UI
    LaunchedEffect(pending) {
        if (pending.isEmpty()) return@LaunchedEffect
        val batch = pending
        importing = true
        val added = withContext(Dispatchers.IO) {
            batch.mapNotNull { ImageStore.importFromUri(ctx, it) }
        }
        importing = false
        if (added.isNotEmpty()) onAdd(added)
        pending = emptyList()
        // 新导入的图片：保存日记后自动上云；这里先做后台预上传
        if (autoUpload && dav != null && dav.account.isNotEmpty()) {
            added.forEach { n ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { dav.uploadImageQuiet(n) }
                    if (ok) uploaded = uploaded + n
                }
            }
        }
    }

    Column {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(names, key = { it }) { name ->
                Box {
                    Thumb(name) { preview = name }
                    if (importing) {
                        Box(Modifier.matchParentSize().clip(RoundedCornerShape(10.dp)).background(Color(0x66000000)))
                    }
                    // 上传状态角标：已上云显示勾，未上云显示云上传图标
                    if (dav != null) {
                        val isUp = uploaded.contains(name)
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(3.dp).size(16.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isUp) C_PRIMARY else Color(0x99000000)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (isUp) Icons.Default.CloudDone else Icons.Default.CloudUpload,
                                if (isUp) "已上传" else "待上传",
                                tint = Color.White, modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                    Box(
                        Modifier.align(Alignment.TopEnd).size(20.dp)
                            .clip(RoundedCornerShape(10.dp)).background(Color(0x99000000))
                            .clickable { onRemove(name) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, "删除", tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                }
            }
            item {
                Box(
                    Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                        .background(C_PRIMARY_SOFT)
                        .clickable {
                            if (useSaf) safPicker.launch("image/*")
                            else photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (importing) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = C_PRIMARY)
                        } else {
                            Icon(Icons.Default.AddPhotoAlternate, "添加图片", tint = C_PRIMARY,
                                modifier = Modifier.size(22.dp))
                            Text("图片", fontSize = 9.sp, color = C_PRIMARY_DARK, fontFamily = Fonts.cn)
                        }
                    }
                }
            }
        }
        if (names.isNotEmpty()) {
            Text("${names.size} 张 · 点图片可预览", fontSize = 9.sp, fontFamily = Fonts.cn,
                color = C_SUB, modifier = Modifier.padding(top = 6.dp))
        }
    }

    preview?.let { name ->
        Dialog(onDismissRequest = { preview = null }) {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.Black) {
                val bmp = remember(name) {
                    runCatching {
                        android.graphics.BitmapFactory.decodeFile(ImageStore.localFile(ctx, name).absolutePath)
                    }.getOrNull()
                }
                if (bmp != null) Image(
                    bitmap = bmp.asImageBitmap(), contentDescription = null,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Fit
                )
            }
        }
    }
}

@Composable
private fun Thumb(name: String, onClick: () -> Unit) {
    val ctx = LocalContext.current
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(C_PRIMARY_SOFT)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        val bmp = remember(name) {
            runCatching {
                android.graphics.BitmapFactory.decodeFile(ImageStore.localFile(ctx, name).absolutePath)
            }.getOrNull()
        }
        if (bmp != null) Image(
            bitmap = bmp.asImageBitmap(), contentDescription = null,
            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
        ) else Icon(Icons.Default.BrokenImage, null, tint = C_PRIMARY)
    }
}
