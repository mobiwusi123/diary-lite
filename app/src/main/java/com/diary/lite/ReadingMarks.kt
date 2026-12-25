package com.diary.lite

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 阅读标注的统一读写与合并。
 *
 * 数据来自两处：
 *  - filesDir/annotations.json        日记阅读页的划线（Annotation，含 deleted 墓碑）
 *  - SharedPreferences("wereadlite")  原生阅读器的书本划线 hl_<bookId>、书签 bm_<bookId>
 *    删除用墓碑 dl_<bookId> / db_<bookId> 记下来，否则多端同步时旧副本会把删掉的划线复活。
 *
 * 云端的 reading-marks.json 就是 localSnapshot 的结构：
 * {version, annotations:[...], deletedAnnotations:{id:ts}, books:{bookId:{highlights,bookmarks,deletedHighlights,deletedBookmarks}}}
 */
object ReadingMarks {
    const val PREFS = "wereadlite"
    private const val HL = "hl_"
    private const val BM = "bm_"
    private const val DEL_HL = "dl_"
    private const val DEL_BM = "db_"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ── 本地读取 ──
    fun bookIds(ctx: Context): List<String> {
        val out = LinkedHashSet<String>()
        sp(ctx).all.keys.forEach { k ->
            if (k.startsWith(HL)) out.add(k.removePrefix(HL))
            else if (k.startsWith(BM)) out.add(k.removePrefix(BM))
            else if (k.startsWith(DEL_HL)) out.add(k.removePrefix(DEL_HL))
            else if (k.startsWith(DEL_BM)) out.add(k.removePrefix(DEL_BM))
        }
        return out.toList()
    }

    fun highlights(ctx: Context, bookId: String): List<JSONObject> =
        parse(sp(ctx).getString(HL + bookId, null))

    fun bookmarks(ctx: Context, bookId: String): List<JSONObject> =
        parse(sp(ctx).getString(BM + bookId, null))

    fun deletedHighlights(ctx: Context, bookId: String): List<JSONObject> =
        parse(sp(ctx).getString(DEL_HL + bookId, null))

    fun deletedBookmarks(ctx: Context, bookId: String): List<JSONObject> =
        parse(sp(ctx).getString(DEL_BM + bookId, null))

    private fun parse(raw: String?): List<JSONObject> = runCatching {
        val arr = JSONArray(raw ?: "[]")
        (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i) }.getOrNull() }
    }.getOrElse { emptyList() }

    private fun array(list: List<JSONObject>): JSONArray {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr
    }

    private fun list(arr: JSONArray?): List<JSONObject> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { runCatching { arr.getJSONObject(it) }.getOrNull() }
    }

    // ── 唯一键 ──
    private fun hlKey(o: JSONObject) = "${o.optString("u")}|${o.optInt("i")}|${o.optInt("s")}|${o.optInt("e")}"
    private fun bmKey(o: JSONObject) = "${o.optString("u")}|${o.optInt("i")}|${o.optInt("o")}"
    private fun tOf(o: JSONObject) = o.optLong("t", 0L)

    // ── 快照 ──
    fun localSnapshot(ctx: Context, annotationStore: AnnotationStore): JSONObject {
        val books = JSONObject()
        bookIds(ctx).forEach { id ->
            books.put(id, JSONObject().apply {
                put("highlights", array(highlights(ctx, id)))
                put("bookmarks", array(bookmarks(ctx, id)))
                put("deletedHighlights", array(deletedHighlights(ctx, id)))
                put("deletedBookmarks", array(deletedBookmarks(ctx, id)))
            })
        }
        val anns = JSONArray()
        annotationStore.loadAll().forEach { anns.put(it.toJson()) }
        val deletedAnns = JSONObject()
        annotationStore.loadDeleted().forEach { (id, t) -> deletedAnns.put(id, t) }
        return JSONObject().apply {
            put("version", 1)
            put("annotations", anns)
            put("deletedAnnotations", deletedAnns)
            put("books", books)
            put("updatedAt", System.currentTimeMillis())
        }
    }

    fun merge(local: JSONObject, remote: JSONObject): JSONObject {
        val localDeleted = mapOfJson(local.optJSONObject("deletedAnnotations"))
        val remoteDeleted = mapOfJson(remote.optJSONObject("deletedAnnotations"))
        val deleted = HashMap<String, Long>()
        (localDeleted.keys + remoteDeleted.keys).forEach { id ->
            deleted[id] = maxOf(localDeleted[id] ?: 0L, remoteDeleted[id] ?: 0L)
        }
        val anns = mergeAnnotations(
            list(local.optJSONArray("annotations")),
            list(remote.optJSONArray("annotations")),
            deleted,
        )
        val books = JSONObject()
        val lb = local.optJSONObject("books") ?: JSONObject()
        val rb = remote.optJSONObject("books") ?: JSONObject()
        val ids = LinkedHashSet<String>()
        lb.keys().forEach { ids.add(it) }
        rb.keys().forEach { ids.add(it) }
        ids.forEach { id ->
            books.put(id, mergeBook(lb.optJSONObject(id) ?: JSONObject(), rb.optJSONObject(id) ?: JSONObject()))
        }
        return JSONObject().apply {
            put("version", 1)
            put("annotations", array(anns))
            put("deletedAnnotations", JSONObject().apply { deleted.forEach { (k, v) -> put(k, v) } })
            put("books", books)
            put("updatedAt", System.currentTimeMillis())
        }
    }

    private fun mapOfJson(o: JSONObject?): Map<String, Long> {
        val out = HashMap<String, Long>()
        if (o == null) return out
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val t = o.optLong(k, 0L)
            if (t > 0L) out[k] = t
        }
        return out
    }

    private fun mergeAnnotations(
        local: List<JSONObject>, remote: List<JSONObject>, deleted: Map<String, Long>,
    ): List<JSONObject> {
        val map = LinkedHashMap<String, JSONObject>()
        (local + remote).forEach { o ->
            val id = o.optString("id")
            val old = map[id]
            if (old == null || o.optLong("updateTime", 0) > old.optLong("updateTime", 0)) map[id] = o
        }
        return map.values.filter { o ->
            val d = deleted[o.optString("id")]
            d == null || o.optLong("updateTime", 0) > d
        }
    }

    private fun mergeBook(local: JSONObject, remote: JSONObject): JSONObject {
        val h = mergeByKey(list(local.optJSONArray("highlights")), list(remote.optJSONArray("highlights")), ::hlKey, ::tOf)
        val dh = mergeByKey(list(local.optJSONArray("deletedHighlights")), list(remote.optJSONArray("deletedHighlights")), ::hlKey, ::tOf)
        val b = mergeByKey(list(local.optJSONArray("bookmarks")), list(remote.optJSONArray("bookmarks")), ::bmKey, ::tOf)
        val db = mergeByKey(list(local.optJSONArray("deletedBookmarks")), list(remote.optJSONArray("deletedBookmarks")), ::bmKey, ::tOf)
        return JSONObject().apply {
            put("highlights", array(dropTombstoned(h, dh, ::hlKey, ::tOf)))
            put("deletedHighlights", array(dh))
            put("bookmarks", array(dropTombstoned(b, db, ::bmKey, ::tOf)))
            put("deletedBookmarks", array(db))
        }
    }

    private fun mergeByKey(
        a: List<JSONObject>, b: List<JSONObject>,
        key: (JSONObject) -> String, time: (JSONObject) -> Long,
    ): List<JSONObject> {
        val map = LinkedHashMap<String, JSONObject>()
        (a + b).forEach { o ->
            val k = key(o)
            val old = map[k]
            if (old == null || time(o) > time(old)) map[k] = o
        }
        return map.values.toList()
    }

    private fun dropTombstoned(
        items: List<JSONObject>, tombs: List<JSONObject>,
        key: (JSONObject) -> String, time: (JSONObject) -> Long,
    ): List<JSONObject> {
        if (tombs.isEmpty()) return items
        val dead = tombs.associate { key(it) to time(it) }
        return items.filter { o ->
            val t = dead[key(o)]
            t == null || time(o) > t
        }
    }

    // ── 写回本地 ──
    fun applySnapshot(ctx: Context, snapshot: JSONObject) {
        val anns = list(snapshot.optJSONArray("annotations")).mapNotNull {
            runCatching { Annotation.fromJson(it) }.getOrNull()
        }
        val deleted = mapOfJson(snapshot.optJSONObject("deletedAnnotations"))
        runCatching { AnnotationStore(ctx).saveWithDeleted(anns, deleted) }

        val books = snapshot.optJSONObject("books") ?: JSONObject()
        val ed = sp(ctx).edit()
        val present = HashSet<String>()
        books.keys().forEach { id ->
            val b = books.optJSONObject(id) ?: return@forEach
            present.add(id)
            ed.putString(HL + id, array(list(b.optJSONArray("highlights"))).toString())
            ed.putString(BM + id, array(list(b.optJSONArray("bookmarks"))).toString())
            ed.putString(DEL_HL + id, array(list(b.optJSONArray("deletedHighlights"))).toString())
            ed.putString(DEL_BM + id, array(list(b.optJSONArray("deletedBookmarks"))).toString())
        }
        // 快照里没有的书：本地残留的 key 一起清掉，别留孤立的划线
        bookIds(ctx).filter { it !in present }.forEach { id ->
            ed.remove(HL + id).remove(BM + id).remove(DEL_HL + id).remove(DEL_BM + id)
        }
        ed.commit()
    }

    // ── 备份文件：导出 / 导入整份标注（含书本划线、书签、墓碑） ──
    fun exportJson(ctx: Context, store: AnnotationStore): String =
        localSnapshot(ctx, store).toString(2)

    /**
     * 导入备份：新格式（reading-marks 快照）按墓碑合并；
     * 旧格式（annotations.json 的裸数组）走 AnnotationStore 的老逻辑。
     */
    fun importJson(ctx: Context, store: AnnotationStore, text: String): Pair<Int, Int> {
        val t = text.trim()
        if (t.startsWith("[")) return store.importJson(t)
        val incoming = runCatching { JSONObject(t) }.getOrNull() ?: return 0 to 0
        if (!incoming.has("annotations") && !incoming.has("books")) return 0 to 0
        val local = localSnapshot(ctx, store)
        val merged = merge(local, incoming)
        val before = store.loadAll().size + bookAnnotations(ctx).size
        applySnapshot(ctx, merged)
        val after = store.loadAll().size + bookAnnotations(ctx).size
        val added = (after - before).coerceAtLeast(0)
        return added to after
    }

    // ── 汇总页视图：把书本划线转成 Annotation ──
    fun bookAnnotations(ctx: Context): List<Annotation> {
        val out = mutableListOf<Annotation>()
        bookIds(ctx).forEach { id ->
            highlights(ctx, id).forEach { h ->
                out.add(Annotation(
                    id = "hl:$id:${h.optString("u")}:${h.optInt("s")}:${h.optInt("e")}",
                    diaryUuid = "book:$id:chapter:${h.optInt("i")}",
                    start = h.optInt("s"),
                    end = h.optInt("e"),
                    quote = h.optString("x"),
                    note = "",
                    color = "yellow",
                    createTime = h.optLong("t"),
                    updateTime = h.optLong("t"),
                ))
            }
        }
        return out
    }

    /** 删除一条书本划线：从 hl_ 移除，并写墓碑。 */
    @JvmStatic
    fun removeHighlight(ctx: Context, bookId: String, chapter: Int, start: Int, end: Int) {
        val now = System.currentTimeMillis()
        val h = highlights(ctx, bookId)
        val hit = h.firstOrNull { it.optInt("i") == chapter && it.optInt("s") == start && it.optInt("e") == end }
        val uid = hit?.optString("u") ?: ""
        val keep = h.filterNot { it.optInt("i") == chapter && it.optInt("s") == start && it.optInt("e") == end }
        val tombs = deletedHighlights(ctx, bookId).filterNot {
            it.optInt("i") == chapter && it.optInt("s") == start && it.optInt("e") == end
        } + JSONObject().apply {
            put("u", uid); put("i", chapter); put("s", start); put("e", end); put("t", now)
        }
        sp(ctx).edit()
            .putString(HL + bookId, array(keep).toString())
            .putString(DEL_HL + bookId, array(tombs).toString())
            .commit()
    }

    /** 删除一条书本书签：从 bm_ 移除，并写墓碑。 */
    @JvmStatic
    fun removeBookmark(ctx: Context, bookId: String, uid: String, chapter: Int, offset: Int) {
        val now = System.currentTimeMillis()
        val b = bookmarks(ctx, bookId)
        val keep = b.filterNot { it.optInt("i") == chapter && kotlin.math.abs(it.optInt("o") - offset) <= 24 }
        val tombs = deletedBookmarks(ctx, bookId).filterNot {
            it.optInt("i") == chapter && kotlin.math.abs(it.optInt("o") - offset) <= 24
        } + JSONObject().apply {
            put("u", uid); put("i", chapter); put("o", offset); put("t", now)
        }
        sp(ctx).edit()
            .putString(BM + bookId, array(keep).toString())
            .putString(DEL_BM + bookId, array(tombs).toString())
            .commit()
    }
}
