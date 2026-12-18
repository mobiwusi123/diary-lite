package com.diary.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * 图片本地缓存与压缩。
 *
 * 方案：
 *  1. 从相册/相机拿到的 Uri 解码成 Bitmap
 *  2. 长边压到 MAX_EDGE 以内，JPEG 质量 86 重新编码
 *  3. 存到 filesDir/images/<uuid>.jpeg
 *  4. 立即写日记（本地先可见），同步时再上传到 WebDAV
 */
object ImageStore {

    const val MAX_EDGE = 1600
    private const val QUALITY = 86

    fun dir(ctx: Context): File = File(ctx.filesDir, "images").apply { mkdirs() }

    /** 从相册 Uri 导入，返回本地文件名（<uuid>.jpeg） */
    fun importFromUri(ctx: Context, uri: Uri): String? = runCatching {
        val resolver = ctx.contentResolver
        // 先读尺寸做采样，避免大图 OOM
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > MAX_EDGE * 2 && bounds.outHeight / sample > MAX_EDGE * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null

        val scaled = scaleDown(raw)
        val name = "${UUID.randomUUID()}.jpeg"
        val out = File(dir(ctx), name)
        out.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        if (scaled !== raw) scaled.recycle()
        raw.recycle()
        name
    }.getOrNull()

    /** 长边缩到 MAX_EDGE 以内，短边按比例 */
    private fun scaleDown(bmp: Bitmap): Bitmap {
        val w = bmp.width
        val h = bmp.height
        val longEdge = maxOf(w, h)
        if (longEdge <= MAX_EDGE) return bmp
        val ratio = MAX_EDGE.toFloat() / longEdge
        return Bitmap.createScaledBitmap(bmp, (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1), true)
    }

    fun localFile(ctx: Context, name: String): File = File(dir(ctx), name)

    fun exists(ctx: Context, name: String): Boolean =
        localFile(ctx, name).let { it.exists() && it.length() > 0 }

    /** 删除本地图片（删日记时清理） */
    fun delete(ctx: Context, name: String) {
        runCatching { localFile(ctx, name).delete() }
    }

    /**
     * 解析一条日记的图片：先找本地（同名 <uuid>.jpeg），没有就按 URL 或 WebDAV 下载。
     * 返回每个文件名对应的本地文件（可能为 null），用于详情页展示。
     */
    fun resolveNames(ctx: Context, d: Diary, dav: WebDavSync?): List<Pair<String, File?>> =
        d.allImageNames.map { n ->
            val local = localFile(ctx, n)
            val f = if (local.exists() && local.length() > 0) local else dav?.downloadImage(n)
            n to f
        }

    /** 从 images 字段拆出图片名列表 */
    fun names(images: String): List<String> =
        images.split("|").filter { it.isNotBlank() }
            .map { it.substringAfterLast('/') }
            .filter { it.endsWith(".jpeg") || it.endsWith(".jpg") || it.endsWith(".png") }
}
