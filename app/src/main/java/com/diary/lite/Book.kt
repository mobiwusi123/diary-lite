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

/** 本地书架条目。正文按章节单独保存，避免每次打开都解析整个 EPUB。 */
data class Book(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val author: String = "",
    val format: BookFormat,
    val originalFileName: String,
    val chapters: List<BookChapter>,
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
            return Book(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                title = json.optString("title", "未命名书籍"),
                author = json.optString("author"),
                format = runCatching { BookFormat.valueOf(json.optString("format", "TXT")) }
                    .getOrDefault(BookFormat.TXT),
                originalFileName = json.optString("originalFileName"),
                chapters = chapters,
                importedAt = json.optLong("importedAt", System.currentTimeMillis()),
                lastReadChapter = json.optInt("lastReadChapter", 0).coerceAtLeast(0),
                lastReadOffset = json.optInt("lastReadOffset", 0).coerceAtLeast(0),
                progressUpdatedAt = json.optLong("progressUpdatedAt", 0).coerceAtLeast(0),
            )
        }
    }
}
