package com.diary.lite

import android.content.Context
import org.json.JSONObject

/**
 * 阅读标注同步：把本机的 annotations.json（日记划线）和 wereadlite 里的
 * 书本划线 / 书签合并到云端 reading-marks.json，再把合并结果写回本机。
 *
 * 原生阅读器（Java）在划线、删线、加书签后直接调 kick(this)，所以这里用
 * @JvmStatic 暴露；界面侧改完标注也可以调，不用关心线程。
 */
object MarkSync {
    private val lock = Any()

    /** 同步一次（IO 线程调用），返回是否成功；没配账号时直接返回 true。 */
    @JvmStatic
    fun sync(ctx: Context): Boolean {
        val app = ctx.applicationContext ?: ctx
        val dav = WebDavSync(app)
        if (dav.account.isEmpty()) return true
        synchronized(lock) {
            val store = AnnotationStore(app)
            val local = ReadingMarks.localSnapshot(app, store)
            var remote = dav.pullReadingMarks()
            var merged = if (remote == null) local else ReadingMarks.merge(local, remote)
            if (remote != null) {
                val etag = dav.readingMarksEtag()
                runCatching { dav.pushReadingMarks(merged, etag) }.onFailure { e ->
                    if (e.message?.contains("已被其他设备修改") == true) {
                        remote = dav.pullReadingMarks()
                        merged = ReadingMarks.merge(local, remote ?: JSONObject())
                        dav.pushReadingMarks(merged, dav.readingMarksEtag())
                    } else throw e
                }
            } else {
                dav.pushReadingMarks(merged)
            }
            // 只保留书架里真实存在的书：已删的书、测试残留的 key 不往云端带
            val known = HashSet<String>()
            runCatching { BookStore(app).loadAll().forEach { known.add(it.id) } }
            val booksObj = merged.optJSONObject("books")
            if (booksObj != null) {
                val stale = ArrayList<String>()
                val keys = booksObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k !in known) stale.add(k)
                }
                stale.forEach { booksObj.remove(it) }
            }
            ReadingMarks.applySnapshot(app, merged)
            val books = merged.optJSONObject("books")
            var hl = 0
            if (books != null) {
                val keys = books.keys()
                while (keys.hasNext()) {
                    val b = books.optJSONObject(keys.next())
                    hl += b?.optJSONArray("highlights")?.length() ?: 0
                }
            }
            android.util.Log.i("MarkSync", "标注已同步: 日记划线=" +
                (merged.optJSONArray("annotations")?.length() ?: 0) + " 书本划线=$hl")
            return true
        }
    }

    /** 后台静默同步，不阻塞调用方；失败只记日志。 */
    @JvmStatic
    fun kick(ctx: Context) {
        val app = ctx.applicationContext ?: ctx
        Thread {
            runCatching { sync(app) }.onFailure {
                android.util.Log.w("MarkSync", "标注同步失败: ${it.message}")
            }
        }.start()
    }
}
