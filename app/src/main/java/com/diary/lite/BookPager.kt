package com.diary.lite

/** 分页计算：整章排版后的行信息 → 每页起始字符偏移（思路同 wereadlite 的 Pager）。 */
object BookPager {
    fun pageStarts(
        lineStart: IntArray,
        lineTop: IntArray,
        lineBottom: IntArray,
        pageHeight: Int,
    ): IntArray {
        val lines = lineStart.size
        if (lines <= 0 || pageHeight <= 0) return intArrayOf(0)
        val page = IntArray(lines + 1)
        var count = 0
        page[count++] = lineStart[0]
        var i = 0
        while (i < lines - 1) {
            val top = lineTop[i]
            var last = i
            while (last + 1 < lines && lineBottom[last + 1] - top <= pageHeight) last++
            if (last + 1 >= lines) break
            i = if (last > i) last + 1 else i + 1
            page[count++] = lineStart[i]
        }
        return page.copyOf(count)
    }

    /** 返回包含该偏移的页下标。 */
    fun pageOf(starts: IntArray, offset: Int): Int {
        var p = 0
        for (i in starts.indices) {
            if (starts[i] <= offset) p = i else break
        }
        return p
    }
}
