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
}
