package com.diary.lite

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 阅读标注的本地存储 —— filesDir/annotations.json。
 *
 * 与 diary.json 分离，保证原版日记数据格式不被改动；
 * 读、写、增删改都在这里做原子替换，避免同步/后台写入时读到半截文件。
 */
class AnnotationStore(private val ctx: Context) {

    private val file: File get() = File(ctx.filesDir, "annotations.json")
    private val tmp: File get() = File(ctx.filesDir, "annotations.json.tmp")

    fun loadAll(): List<Annotation> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val root = JSONObject(file.readText())
            val arr = JSONArray(root.optString("annotations", "[]"))
            (0 until arr.length()).map { Annotation.fromJson(arr.getJSONObject(it)) }
        }.getOrElse { emptyList() }
    }

    fun forDiary(diaryUuid: String): List<Annotation> =
        loadAll().filter { it.diaryUuid == diaryUuid }.sortedBy { it.start }

    /** 整份覆盖写（原子：先写 tmp 再 rename） */
    fun save(list: List<Annotation>) {
        val arr = JSONArray()
        list.sortedBy { it.start }.forEach { arr.put(it.toJson()) }
        val root = JSONObject().apply {
            put("annotations", arr.toString())
            put("version", 1)
        }
        tmp.writeText(root.toString())
        if (file.exists()) file.delete()
        tmp.renameTo(file)
    }

    /** 新增一条划线/笔记，返回新增后的对象（带生成好的 id） */
    fun add(a: Annotation): Annotation {
        save(loadAll() + a)
        return a
    }

    /** 按 id 更新（改笔记 / 改颜色 / 平移锚点），找不到时原样返回 */
    fun update(a: Annotation): Annotation {
        val list = loadAll().toMutableList()
        val idx = list.indexOfFirst { it.id == a.id }
        if (idx >= 0) list[idx] = a
        save(list)
        return a
    }

    /** 按 id 删除单条标注 */
    fun remove(id: String) {
        save(loadAll().filterNot { it.id == id })
    }

    /** 删除某篇日记的全部标注（日记被删时调用） */
    fun removeDiary(diaryUuid: String) {
        save(loadAll().filterNot { it.diaryUuid == diaryUuid })
    }

    /** 某篇正文被编辑后：平移锚点 + 丢弃原文快照已对不上的标注 */
    fun onContentEdited(diaryUuid: String, newContent: String, from: Int, inserted: Int) {
        val list = loadAll().map { a ->
            if (a.diaryUuid == diaryUuid) {
                val shifted = Annotations.shiftAfterEdit(listOf(a), from, inserted).first()
                if (Annotations.isAnchorValid(shifted, newContent)) shifted else null
            } else a
        }.filterNotNull()
        save(list)
    }

    /** 导出为可备份/合并的 JSON 字符串 */
    fun exportJson(): String {
        val arr = JSONArray()
        loadAll().forEach { arr.put(it.toJson()) }
        return arr.toString()
    }

    /** 从导出的 JSON 合并回来：按 id 取 updateTime 最大者 */
    fun importJson(json: String): Pair<Int, Int> {
        val arr = runCatching { JSONArray(json) }.getOrElse { return 0 to 0 }
        val incoming = (0 until arr.length()).mapNotNull { i ->
            runCatching { Annotation.fromJson(arr.getJSONObject(i)) }.getOrNull()
        }
        if (incoming.isEmpty()) return 0 to 0
        val byId = HashMap<String, Annotation>()
        (loadAll() + incoming).forEach { a ->
            val old = byId[a.id]
            if (old == null || a.updateTime > old.updateTime) byId[a.id] = a
        }
        val before = loadAll().size
        save(byId.values.toList())
        return (byId.size - before) to incoming.size
    }

    fun rawFile(): File = file
}
