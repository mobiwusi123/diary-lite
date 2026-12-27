package com.diary.lite

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 支持本地导入的书籍格式。 */
enum class BookFormat { TXT, EPUB }

/** EPUB spine 中的一章；TXT 书籍只有一个“正文”章节。 */
data class BookChapter(
    val title: String,
    val fileName: String,
)

/** EPUB 目录条目：指向某一 spine 章节，level 从 1 起用于缩进。 */
data class BookNavItem(
    val title: String,
    val chapterIndex: Int,
    val level: Int = 1,
)

/** 本地书架条目。正文按章节单独保存，避免每次打开都解析整个 EPUB。 */
data class Book(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val author: String = "",
    val format: BookFormat,
    val originalFileName: String,
    val chapters: List<BookChapter>,
    /** 真实目录（来自 EPUB toc.ncx / nav.xhtml）；为空时阅读器退回章节列表。 */
    val nav: List<BookNavItem> = emptyList(),
    /** 封面图文件名（存于 filesDir/books/），空表示用首字渐变占位。 */
    val coverFileName: String = "",
    val importedAt: Long = System.currentTimeMillis(),
    val lastReadChapter: Int = 0,
    val lastReadOffset: Int = 0,
    /** Timestamp used to merge the latest reading position from multiple devices. */
    val progressUpdatedAt: Long = 0,
) {
    val chapterCount: Int get() = chapters.size

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("author", author)
        put("format", format.name)
        put("originalFileName", originalFileName)
        put("importedAt", importedAt)
        put("lastReadChapter", lastReadChapter)
        put("lastReadOffset", lastReadOffset)
        put("progressUpdatedAt", progressUpdatedAt)
        put("chapters", JSONArray().apply {
            chapters.forEach { chapter ->
                put(JSONObject().apply {
                    put("title", chapter.title)
                    put("fileName", chapter.fileName)
                })
            }
        })
        put("coverFileName", coverFileName)
        put("nav", JSONArray().apply {
            nav.forEach { item ->
                put(JSONObject().apply {
                    put("title", item.title)
                    put("chapterIndex", item.chapterIndex)
                    put("level", item.level)
                })
            }
        })
    }

    companion object {
        fun fromJson(json: JSONObject): Book {
            val chaptersJson = json.optJSONArray("chapters") ?: JSONArray()
            val chapters = (0 until chaptersJson.length()).mapNotNull { i ->
                val chapter = chaptersJson.optJSONObject(i) ?: return@mapNotNull null
                val fileName = chapter.optString("fileName")
                if (fileName.isBlank()) null else BookChapter(
                    title = chapter.optString("title", "正文"),
                    fileName = fileName,
                )
            }
            val navJson = json.optJSONArray("nav") ?: JSONArray()
            val nav = (0 until navJson.length()).mapNotNull { i ->
                val item = navJson.optJSONObject(i) ?: return@mapNotNull null
                val title = item.optString("title")
                val idx = item.optInt("chapterIndex", -1)
                if (title.isBlank() || idx !in chapters.indices) null
                else BookNavItem(title, idx, item.optInt("level", 1).coerceAtLeast(1))
            }
            return Book(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                title = json.optString("title", "未命名书籍"),
                author = json.optString("author"),
                format = runCatching { BookFormat.valueOf(json.optString("format", "TXT")) }
                    .getOrDefault(BookFormat.TXT),
                originalFileName = json.optString("originalFileName"),
                chapters = chapters,
                nav = nav,
                coverFileName = json.optString("coverFileName"),
                importedAt = json.optLong("importedAt", System.currentTimeMillis()),
                lastReadChapter = json.optInt("lastReadChapter", 0).coerceAtLeast(0),
                lastReadOffset = json.optInt("lastReadOffset", 0).coerceAtLeast(0),
                progressUpdatedAt = json.optLong("progressUpdatedAt", 0).coerceAtLeast(0),
            )
        }
    }
}
