package com.diary.lite

import org.json.JSONObject
import java.util.UUID

/**
 * 阅读标注（划线 / 笔记）—— 属于「阅记」阅读功能的数据层。
 *
 * 一条标注锚定在某篇日记正文的 [start, end) 区间上，记录被划线的原文，
 * 以及可选的读者笔记。独立存 annotations.json，不污染 diary.json 的原版字段，
 * 因此「保留原版日记功能 / 与一本日记数据兼容」不受影响。
 */
data class Annotation(
    val id: String = UUID.randomUUID().toString(),
    val diaryUuid: String = "",                 // 锚定的日记 uuid（Diary.uuid）
    val start: Int = 0,                          // 选中区间起点（content 字符下标，含）
    val end: Int = 0,                            // 选中区间终点（不含）
    val quote: String = "",                      // 划线原文快照，用于文本被编辑后校验锚点
    val note: String = "",                       // 读者笔记，空串表示纯划线
    val color: String = "yellow",               // 划线颜色：yellow / green / blue / pink
    val createTime: Long = System.currentTimeMillis(),
    val updateTime: Long = System.currentTimeMillis()
) {
    val isEmpty: Boolean get() = quote.isBlank()
    val hasNote: Boolean get() = note.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("diaryUuid", diaryUuid)
        put("start", start)
        put("end", end)
        put("quote", quote)
        put("note", note)
        put("color", color)
        put("createTime", createTime)
        put("updateTime", updateTime)
    }

    fun withNote(newNote: String): Annotation =
        copy(note = newNote, updateTime = System.currentTimeMillis())

    fun withColor(newColor: String): Annotation =
        copy(color = newColor, updateTime = System.currentTimeMillis())

    companion object {
        val COLORS = listOf("yellow", "green", "blue", "pink")

        fun fromJson(o: JSONObject): Annotation = Annotation(
            id = o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            diaryUuid = o.optString("diaryUuid"),
            start = o.optInt("start", 0),
            end = o.optInt("end", 0),
            quote = o.optString("quote"),
            note = o.optString("note"),
            color = o.optString("color", "yellow").let { if (it in COLORS) it else "yellow" },
            createTime = o.optLong("createTime", System.currentTimeMillis()),
            updateTime = o.optLong("updateTime", System.currentTimeMillis())
        )
    }
}

/**
 * 文本选中区间（UI 层传进来的原始数据，通常是 Selection 的 start/end）。
 * normalize 会裁剪掉两端空白并按 content 校验边界，避免用户拖选到换行后
 * 产生「看起来划了、实际是空白」的标记。
 */
data class TextSelection(val start: Int, val end: Int) {
    fun normalize(content: String): TextSelection? {
        if (content.isEmpty()) return null
        var s = start.coerceIn(0, content.length)
        var e = end.coerceIn(0, content.length)
        if (e <= s) return null
        while (s < e && content[s].isWhitespace()) s++
        while (e > s && content[e - 1].isWhitespace()) e--
        if (e <= s) return null
        return TextSelection(s, e)
    }
}

/** 一段正文上的全部标注（同日记、同区间可并存不同颜色） */
object Annotations {
    /** 区间相交（半开区间：[a.start, a.end) 与 [b.start, b.end) 有重叠） */
    fun overlaps(a: Annotation, b: Annotation): Boolean =
        a.diaryUuid == b.diaryUuid && a.start < b.end && b.start < a.end

    /** 选择区间是否与已有标注相交 */
    fun overlaps(a: Annotation, s: TextSelection): Boolean =
        s.start < a.end && s.start < s.end && a.start < s.end

    /**
     * 锚点校验：正文被编辑后，原文快照仍在 -> 认为锚点有效；
     * 原文没了 -> 标记为失配（UI 可选择丢弃或保留灰色显示）。
     */
    fun isAnchorValid(a: Annotation, content: String): Boolean {
        if (a.end > content.length || a.start < 0 || a.start >= a.end) return false
        return content.substring(a.start, a.end) == a.quote
    }

    /**
     * 正文在 [from, from + removedLength) 范围被替换为 insertLength 个字符后，
     * 平移编辑区域之后的标注，并丢弃与编辑区域相交的标注。
     */
    fun shiftAfterEdit(
        list: List<Annotation>,
        from: Int,
        removedLength: Int,
        insertLength: Int
    ): List<Annotation> {
        val oldEnd = from + removedLength
        val delta = insertLength - removedLength
        return list.mapNotNull { a ->
            when {
                a.end <= from -> a
                a.start >= oldEnd -> a.copy(start = a.start + delta, end = a.end + delta)
                else -> null
            }
        }
    }

    /** 折叠同日记的相邻/重叠同色区间，减少碎片（按 start 排序后贪心合并） */
    fun mergeAdjacent(list: List<Annotation>, content: String): List<Annotation> {
        val sorted = list.sortedBy { it.start }
        val out = mutableListOf<Annotation>()
        for (a in sorted) {
            val last = out.lastOrNull()
            if (last != null && last.diaryUuid == a.diaryUuid && last.color == a.color &&
                last.note == a.note && last.end >= a.start &&
                content.substring(last.start, last.end) + content.substring(a.start, a.end) == a.quote
            ) {
                val merged = content.substring(last.start, maxOf(last.end, a.end))
                out[out.size - 1] = last.copy(
                    end = maxOf(last.end, a.end),
                    quote = merged,
                    updateTime = maxOf(last.updateTime, a.updateTime)
                )
            } else {
                out.add(a)
            }
        }
        return out
    }
}
