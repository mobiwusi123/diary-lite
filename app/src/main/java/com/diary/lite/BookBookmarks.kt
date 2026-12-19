package com.diary.lite

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * 阅读书签：按「书籍 id + 章节下标 + 章内字符偏移」定位，和阅读进度、划线共用同一套
 * 原文偏移，不往正文里插字符。存 filesDir/book_bookmarks.json。
 * 同章偏移差 24 字以内视为同一条（同 wereadlite 的 Bookmarks 容差）。
 */
data class BookBookmark(
    val bookId: String,
    val chapterIndex: Int,
    val offset: Int,
    val excerpt: String = "",
    val at: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("bookId", bookId)
        put("chapterIndex", chapterIndex)
        put("offset", offset)
        put("excerpt", excerpt)
        put("at", at)
    }

    companion object {
        fun fromJson(o: JSONObject) = BookBookmark(
            bookId = o.optString("bookId"),
            chapterIndex = o.optInt("chapterIndex", 0),
            offset = o.optInt("offset", 0),
            excerpt = o.optString("excerpt"),
            at = o.optLong("at", 0L),
        )
    }
}

class BookmarkStore(private val ctx: Context) {
    private val file: File get() = File(ctx.filesDir, "book_bookmarks.json")

    fun loadAll(): List<BookBookmark> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val root = JSONObject(file.readText())
            val arr = JSONArray(root.optString("bookmarks", "[]"))
            (0 until arr.length()).map { BookBookmark.fromJson(arr.getJSONObject(it)) }
        }.getOrElse { emptyList() }
    }

    fun forBook(bookId: String): List<BookBookmark> =
        loadAll().filter { it.bookId == bookId }
            .sortedWith(compareBy({ it.chapterIndex }, { it.offset }))

    /** 同一章、偏移差 24 字以内视为同一条 */
    fun same(a: BookBookmark, b: BookBookmark): Boolean =
        a.bookId == b.bookId && a.chapterIndex == b.chapterIndex &&
            kotlin.math.abs(a.offset - b.offset) <= 24

    fun save(list: List<BookBookmark>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val root = JSONObject().apply { put("bookmarks", arr.toString()); put("version", 1) }
        val atomic = AtomicFile(file)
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

    /** 当前位置已有书签就删掉返回 false，否则加一条返回 true */
    fun toggle(b: BookBookmark): Boolean {
        val list = loadAll().toMutableList()
        val hit = list.indexOfFirst { same(it, b) }
        if (hit >= 0) {
            list.removeAt(hit)
            save(list)
            return false
        }
        list.add(b)
        save(list)
        return true
    }

    fun remove(b: BookBookmark) {
        save(loadAll().filterNot { same(it, b) })
    }

    fun removeBook(bookId: String) {
        save(loadAll().filterNot { it.bookId == bookId })
    }

    /** 从当前位置往后取一段当摘录，压平换行和空白 */
    fun excerptOf(text: String, offset: Int, len: Int = 42): String {
        if (text.isEmpty()) return ""
        val from = offset.coerceIn(0, text.length)
        val to = (from + len * 2).coerceAtMost(text.length)
        val sb = StringBuilder()
        for (i in from until to) {
            if (sb.length >= len) break
            val c = text[i]
            if (c == '\n' || c == '\r' || c == '\t' || c == ' ') {
                if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
            } else sb.append(c)
        }
        return sb.toString().trim()
    }

    /** 导出全书架书签：{"v":1,"at":时间,"books":{"bookId":[...]}} */
    fun exportJson(): String {
        val byBook = loadAll().groupBy { it.bookId }
        val books = JSONObject()
        byBook.forEach { (bookId, items) ->
            val arr = JSONArray()
            items.forEach { arr.put(it.toJson()) }
            books.put(bookId, arr)
        }
        return JSONObject().apply {
            put("v", 1)
            put("at", System.currentTimeMillis())
            put("books", books)
        }.toString(2)
    }

    /** 导入并合并：同位置去重，不覆盖本地已有书签；返回新增条数 */
    fun importJson(raw: String): Int {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return 0
        val books = root.optJSONObject("books") ?: return 0
        val all = loadAll().toMutableList()
        var added = 0
        val keys = books.keys()
        while (keys.hasNext()) {
            val bookId = keys.next()
            val arr = books.optJSONArray(bookId) ?: continue
            for (i in 0 until arr.length()) {
                val incoming = runCatching { BookBookmark.fromJson(arr.getJSONObject(i)) }.getOrNull() ?: continue
                val b = incoming.copy(bookId = incoming.bookId.ifBlank { bookId })
                if (all.none { same(it, b) }) {
                    all.add(b)
                    added++
                }
            }
        }
        if (added > 0) save(all)
        return added
    }
}
