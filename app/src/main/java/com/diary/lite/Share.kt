package com.diary.lite

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 单篇 / 合集文本格式化 + 系统分享（文本或文件） */
object Share {
    private val dateFmt = SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA)

    fun one(d: Diary): String = buildString {
        append(dateFmt.format(Date(d.createTime)))
        if (d.address.isNotBlank()) append(" · ${d.address}")
        if (d.weather.isNotBlank()) append(" · ${d.weather} ${d.temperature}".trimEnd())
        append("\n\n")
        append(d.content)
        if (d.tag.isNotBlank() && d.tag != Diary.PIN_TAG) append("\n\n#${d.tag}")
    }

    fun many(list: List<Diary>): String {
        val sorted = list.sortedBy { it.createTime }
        return buildString {
            append("# 日记\n\n")
            sorted.forEachIndexed { i, d ->
                if (i > 0) append("\n\n---\n\n")
                append(one(d))
            }
        }
    }

    fun csv(list: List<Diary>): String {
        fun esc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        return buildString {
            append("\uFEFF")
            append("日期,标签,地点,天气,图片数,字数,内容\n")
            list.sortedBy { it.createTime }.forEach { d ->
                append(listOf(
                    fmt.format(Date(d.createTime)), d.tag, d.address,
                    (d.weather + " " + d.temperature).trim(), d.imageNames.size.toString(),
                    d.content.length.toString(), d.content
                ).joinToString(",") { esc(it) })
                append("\n")
            }
        }
    }

    fun json(list: List<Diary>): String {
        val arr = org.json.JSONArray()
        list.sortedBy { it.createTime }.forEach { arr.put(it.toJson()) }
        return org.json.JSONObject().apply {
            put("json", arr.toString()); put("catagory", "[]"); put("model", "[]"); put("tag", "[]")
        }.toString()
    }

    /** 把起止日期（含）之间的日记挑出来 */
    fun inRange(list: List<Diary>, startMs: Long, endMs: Long): List<Diary> =
        list.filter { it.createTime in startMs until endMs }

    fun dayStart(c: Calendar): Long =
        (c.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    /**
     * 从「一本日记」导出的 diary.json 文本里解析日记。
     * 支持外层 {"json":"[...]"} 和直接是数组两种；返回 null 表示格式不对。
     */
    fun parseDiaryJson(text: String): List<Diary>? = runCatching {
        val t = text.trim()
        val arr = if (t.startsWith("[")) org.json.JSONArray(t)
        else org.json.JSONObject(t).optString("json", "[]").let { org.json.JSONArray(it) }
        (0 until arr.length()).map { Diary.fromJson(arr.getJSONObject(it)) }
    }.getOrNull()

    /** 合并导入：按 uuid 取 updateTime 更大者，返回 (合并后列表, 新增篇数, 更新篇数) */
    fun importInto(local: List<Diary>, incoming: List<Diary>): Triple<List<Diary>, Int, Int> {
        val map = local.associateBy { it.uuid }.toMutableMap()
        var added = 0; var updated = 0
        incoming.forEach { d ->
            val old = map[d.uuid]
            if (old == null) { map[d.uuid] = d; added++ }
            else if (d.updateTime > old.updateTime) { map[d.uuid] = d; updated++ }
        }
        return Triple(map.values.toList(), added, updated)
    }

    fun shareText(ctx: Context, title: String, text: String) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(Intent.createChooser(i, ctx.getString(R.string.app_name)))
    }

    /** 文本 + 图片一起分享（图片走 FileProvider，最多 10 张） */
    fun shareWithImages(ctx: Context, title: String, text: String, list: List<Diary>) {
        val files = list.flatMap { it.allImageNames }.distinct()
            .mapNotNull { n -> ImageStore.localFile(ctx, n).takeIf { it.exists() && it.length() > 0 } }
            .take(10)
        if (files.isEmpty()) { shareText(ctx, title, text); return }
        val uris = ArrayList<android.net.Uri>()
        files.forEach { f ->
            runCatching {
                val d = File(ctx.cacheDir, "share_imgs").apply { mkdirs() }
                val copy = File(d, f.name)
                if (!copy.exists()) f.copyTo(copy, overwrite = true)
                uris.add(FileProvider.getUriForFile(ctx, "com.diary.lite.fileprovider", copy))
            }
        }
        val i = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, ctx.getString(R.string.app_name)))
    }

    fun copyText(ctx: Context, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("日记", text))
    }

    /** 把生成的文件分享出去（用 app 自己的 FileProvider） */
    fun shareFile(ctx: Context, fileName: String, content: String) {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, fileName)
        f.writeText(content)
        val uri = FileProvider.getUriForFile(ctx, "com.diary.lite.fileprovider", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = when {
                fileName.endsWith(".csv") -> "text/csv"
                fileName.endsWith(".json") -> "application/json"
                else -> "text/plain"
            }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, ctx.getString(R.string.app_name)))
    }
}
