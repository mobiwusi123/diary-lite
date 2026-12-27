package com.diary.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * 后台页背景图：编辑页和详情页整页铺一张图，文字区域用半透明卡片。
 * 图片存在 filesDir/bg/，元数据存 SharedPreferences("bg")。
 */
object Bg {
    private const val PREFS = "bg"
    private const val KEY_FILE = "file"
    private const val KEY_ALPHA = "alpha" // 0..100，卡片不透明度
    private const val KEY_EDIT = "edit_on"
    private const val KEY_DETAIL = "detail_on"
    private const val ASSET_DIR = "backgrounds"

    /** 内置纸张素材：key 同时作为落到 filesDir/bg/ 的文件名 */
    data class BuiltIn(val key: String, val label: String)

    val BUILTINS = listOf(
        BuiltIn("paper_warm", "宣纸"),
        BuiltIn("paper_celadon", "青瓷"),
        BuiltIn("paper_night", "夜读"),
        BuiltIn("paper_lines", "信纸"),
        BuiltIn("paper_grid", "方格"),
        BuiltIn("paper_sunset", "落日"),
    )

    private fun assetPath(key: String) = "$ASSET_DIR/$key.jpg"

    /** 直接读 assets 里的缩略图，降采样避免预览占内存 */
    fun builtInBitmap(ctx: Context, key: String): Bitmap? = runCatching {
        ctx.assets.open(assetPath(key)).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 8 })
        }
    }.getOrNull()

    /** 选内置纸张：复制到 filesDir/bg/ 后走和自定义背景完全一致的链路 */
    fun useBuiltIn(ctx: Context, key: String, alpha: Float): String? {
        if (BUILTINS.none { it.key == key }) return null
        val dir = File(ctx.filesDir, "bg").apply { mkdirs() }
        val out = File(dir, "$key.jpg")
        runCatching {
            ctx.assets.open(assetPath(key)).use { input -> out.outputStream().use { input.copyTo(it) } }
        }.onFailure { return null }
        set(ctx, out.name, alpha)
        return out.name
    }

    fun file(ctx: Context, name: String?): File? =
        if (name.isNullOrBlank()) null else File(ctx.filesDir, "bg/$name").takeIf { it.exists() }

    fun name(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_FILE, null)

    fun alpha(ctx: Context): Float =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_ALPHA, 60) / 100f

    fun setAlpha(ctx: Context, v: Float) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_ALPHA, (v.coerceIn(0f, 1f) * 100).toInt()).apply()
    }

    /** 从相册 Uri 导入并压缩（长边 1600），返回文件名 */
    fun import(ctx: Context, uri: Uri): String? = runCatching {
        val dir = File(ctx.filesDir, "bg").apply { mkdirs() }
        val resolver = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 3200 && bounds.outHeight / sample > 3200) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val longEdge = maxOf(bmp.width, bmp.height)
        val out = if (longEdge > 1600) {
            val r = 1600f / longEdge
            Bitmap.createScaledBitmap(bmp, (bmp.width * r).toInt().coerceAtLeast(1),
                (bmp.height * r).toInt().coerceAtLeast(1), true)
        } else bmp
        val name = "${UUID.randomUUID()}.jpeg"
        File(dir, name).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 86, it) }
        if (out !== bmp) out.recycle()
        bmp.recycle()
        name
    }.getOrNull()

    fun set(ctx: Context, name: String?, alpha: Float) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putString(KEY_FILE, name).putInt(KEY_ALPHA, (alpha * 100).toInt()).apply()
    }

    fun clear(ctx: Context) {
        val old = name(ctx)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_FILE).apply()
        if (old != null) runCatching { File(ctx.filesDir, "bg/$old").delete() }
    }

    fun editEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_EDIT, true)

    fun detailEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DETAIL, true)

    fun setEnabled(ctx: Context, edit: Boolean, detail: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_EDIT, edit).putBoolean(KEY_DETAIL, detail).apply()
    }

    fun loadBitmap(ctx: Context): Bitmap? =
        name(ctx)?.let { n -> file(ctx, n)?.let { f ->
            runCatching {
                val o = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(f.absolutePath, o)
            }.getOrNull()
        } }
}
