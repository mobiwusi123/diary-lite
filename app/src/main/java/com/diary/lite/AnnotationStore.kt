package com.diary.lite

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * 阅读标注的本地存储 —— filesDir/annotations.json。
 *
 * 与 diary.json 分离，保证原版日记数据格式不被改动；
 * 读、写、增删改都在这里做原子替换，避免同步/后台写入时读到半截文件。
 */
class AnnotationStore(private val ctx: Context) {

    private val file: File get() = File(ctx.filesDir, "annotations.json")
    private val atomicFile: AtomicFile get() = AtomicFile(file)

    fun loadAll(): List<Annotation> {
        return runCatching {
            val text = atomicFile.openRead().bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            val arr = JSONArray(root.optString("annotations", "[]"))
            (0 until arr.length()).map { Annotation.fromJson(arr.getJSONObject(it)) }
        }.getOrElse { emptyList() }
    }

    fun forDiary(diaryUuid: String): List<Annotation> =
        loadAll().filter { it.diaryUuid == diaryUuid }.sortedBy { it.start }

    /** 整份覆盖写，交给 AtomicFile 处理崩溃恢复和原子替换。 */
    fun save(list: List<Annotation>) {
        val arr = JSONArray()
        list.sortedBy { it.start }.forEach { arr.put(it.toJson()) }
        val root = JSONObject().apply {
            put("annotations", arr.toString())
            put("version", 1)
        }
        val atomic = atomicFile
        var stream: FileOutputStream? = null
        try {
            stream = atomic.startWrite()
            stream.write(root.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            stream?.let(atomic::failWrite)
            throw e
        }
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

    /** 某篇正文被编辑后：保留编辑区之前的标注，平移之后的锚点并丢弃相交标注。 */
    fun onContentEdited(diaryUuid: String, oldContent: String, newContent: String) {
        if (oldContent == newContent) return

        var from = 0
        while (from < minOf(oldContent.length, newContent.length) && oldContent[from] == newContent[from]) from++
        var oldEnd = oldContent.length
        var newEnd = newContent.length
        while (oldEnd > from && newEnd > from && oldContent[oldEnd - 1] == newContent[newEnd - 1]) {
            oldEnd--
            newEnd--
        }

        val removedLength = oldEnd - from
        val insertLength = newEnd - from
        val existing = loadAll()
        val edited = existing.filter { it.diaryUuid == diaryUuid }
        val shifted = Annotations.shiftAfterEdit(edited, from, removedLength, insertLength)
            .filter { Annotations.isAnchorValid(it, newContent) }
        save(existing.filterNot { it.diaryUuid == diaryUuid } + shifted)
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
