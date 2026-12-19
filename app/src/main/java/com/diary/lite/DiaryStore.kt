package com.diary.lite

import android.content.Context
import org.json.JSONArray
import java.io.File

/**
 * 本地存储 —— 纯 JSON 文件，格式与「一本日记」的 diary.json 一致：
 * {"json":"[ ...日记数组... ]","catagory":"[]","model":"[]","tag":"[]"}
 */
class DiaryStore(private val ctx: Context) {

    /** 供图片清理等操作复用同一个 Context */
    fun ctxForImages(): Context = ctx


    private val file: File get() = File(ctx.filesDir, "diary.json")

    /** 含已删除条目（软删除标记保留，供多端合并用） */
    fun loadAll(): List<Diary> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val root = org.json.JSONObject(file.readText())
            val arr = JSONArray(root.optString("json", "[]"))
            (0 until arr.length()).map { Diary.fromJson(arr.getJSONObject(it)) }
        }.getOrElse { emptyList() }
    }

    /** 只返回未删除的日记 */
    fun load(): List<Diary> = loadAll().filter { !it.isDeleted }

    fun save(list: List<Diary>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val root = org.json.JSONObject().apply {
            put("json", arr.toString())
            put("catagory", "[]")
            put("model", "[]")
            put("tag", "[]")
        }
        file.writeText(root.toString())
    }

    fun rawFile(): File = file

    companion object {
        /**
         * 阅读器「写想法」专用：把想法直接存成一条本地日记，不走微信读书云端。
         * 供 Java 的 ReaderActivity 调用（@JvmStatic）。
         *
         * @param quote    摘录的原文（可能为空）
         * @param thought  用户写的想法
         * @param source   来源，例如《书名》·章节名
         * @return 新建日记的 uuid
         */
        @JvmStatic
        fun addThoughtFromReader(
            ctx: Context,
            quote: String,
            thought: String,
            source: String
        ): String {
            val store = DiaryStore(ctx)
            val now = System.currentTimeMillis()
            val body = StringBuilder()
            if (quote.isNotBlank()) {
                body.append("「").append(quote.trim()).append("」\n\n")
            }
            body.append(thought.trim())
            if (source.isNotBlank()) {
                body.append("\n\n—— 来自 ").append(source)
            }
            val diary = Diary(
                content = body.toString(),
                createTime = now,
                updateTime = now,
                device = ThemePrefs.deviceName(),
                tag = "阅读想法"
            )
            val list = store.loadAll().toMutableList()
            list.add(0, diary)
            store.save(list)
            return diary.uuid
        }
    }
}
