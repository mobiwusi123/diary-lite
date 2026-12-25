package com.diary.lite

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 应用状态层。
 *
 * 旧版把「读文件 / 改列表 / 推云端 / 弹提示」全塞在 MainActivity 的 Composable 里，
 * 同一段「带 ETag 推送，412 就重新拉取合并」复制了五遍，漏改一处就不同步。
 * 这里统一成一个持有者：界面只读状态、调方法，不直接碰 IO 和 WebDAV。
 */
class AppState(
    val store: DiaryStore,
    val dav: WebDavSync,
    val annotationStore: AnnotationStore,
    val bookStore: BookStore,
    private val scope: CoroutineScope,
) {
    var diaries by mutableStateOf(emptyList<Diary>())
        private set
    var syncing by mutableStateOf(false)
        private set
    var message by mutableStateOf<UiMessage?>(null)
        private set
    /** 书架 / 标注相关界面用它触发重读 */
    var shelfVersion by mutableIntStateOf(0)
        private set
    var annotationVersion by mutableIntStateOf(0)
        private set
    /** 最近一次同步时间戳，0 = 从没成功过 */
    var lastSyncAt by mutableStateOf(0L)
        private set

    val hasAccount: Boolean get() = dav.account.isNotEmpty()

    private var messageSeq = 0

    fun notify(text: String, tone: Tone = Tone.INFO) {
        val seq = ++messageSeq
        message = UiMessage(text, tone)
        scope.launch {
            delay(3200)
            if (seq == messageSeq) message = null
        }
    }

    fun clearMessage() { message = null }

    /** 书架数据变了（打开过书、删过书），让书架页重读 */
    fun bumpShelf() { shelfVersion++ }

    /** 标注数据变了（划了线、删了线），让汇总页重读 */
    fun bumpAnnotations() { annotationVersion++ }

    fun refresh() {
        diaries = store.load().sortedByDescending { it.createTime }
    }

    fun find(uuid: String): Diary? = diaries.firstOrNull { it.uuid == uuid }

    // ── 推送：带 ETag 乐观锁，云端被别人改过（412）就重拉合并再推 ──
    private fun pushWithRetry(snapshot: List<Diary>): Boolean = runCatching {
        val etag = dav.etag()
        runCatching { dav.push(snapshot, etag) }.onFailure { e ->
            if (e.message?.contains("已被其他设备修改") == true) {
                val merged = Merge.merge(store.loadAll(), dav.pull() ?: emptyList())
                store.save(merged)
                dav.push(merged, dav.etag())
            } else throw e
        }
    }.isSuccess

    /** 静默推一次，失败只留提示，不打断当前操作 */
    private fun pushQuiet(snapshot: List<Diary>, okText: String, failText: String) {
        if (!hasAccount) { notify(okText, Tone.GOOD); return }
        scope.launch {
            val ok = withContext(Dispatchers.IO) { pushWithRetry(snapshot) }
            if (ok) {
                lastSyncAt = System.currentTimeMillis()
                notify(okText, Tone.GOOD)
            } else {
                notify(failText, Tone.WARN)
            }
        }
    }

    // ── 新建 / 编辑保存 ──
    fun save(d: Diary, imagesChanged: Boolean, oldContent: String) {
        scope.launch {
            val list = withContext(Dispatchers.IO) {
                // 正文改过之后按实际替换区间平移划线锚点；与改动相交的标注丢弃
                annotationStore.onContentEdited(d.uuid, oldContent, d.content)
                val all = store.loadAll().toMutableList()
                val i = all.indexOfFirst { it.uuid == d.uuid }
                if (i >= 0) all[i] = d else all.add(d)
                store.save(all)
                all
            }
            refresh()
            annotationVersion++
            if (!hasAccount) { notify("已保存", Tone.GOOD); return@launch }
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    dav.ensureDir()
                    val up = dav.uploadMissing(listOf(d), force = imagesChanged)
                    pushWithRetry(list) to up
                }
            }
            r.onSuccess { (ok, up) ->
                if (ok) {
                    lastSyncAt = System.currentTimeMillis()
                    notify(if (up > 0) "已保存，图片 $up 张已上云" else "已保存并同步", Tone.GOOD)
                } else {
                    notify("已保存，云端同步失败，稍后手动同步", Tone.WARN)
                }
            }.onFailure {
                notify("已保存，云端同步失败，稍后手动同步", Tone.WARN)
            }
        }
    }

    fun delete(target: Diary) {
        scope.launch {
            val all = withContext(Dispatchers.IO) {
                val list = store.loadAll().map { if (it.uuid == target.uuid) it.softDelete() else it }
                store.save(list)
                annotationStore.removeDiary(target.uuid)
                // 云端图片留着无妨，软删除标记会传播到其他设备
                target.allImageNames.forEach { ImageStore.delete(context, it) }
                list
            }
            refresh()
            annotationVersion++
            pushQuiet(all, "已删除", "已删除，云端稍后同步")
        }
    }

    fun togglePin(target: Diary) {
        val all = store.loadAll().map { if (it.uuid == target.uuid) it.withPinned(!it.isPinned) else it }
        store.save(all)
        refresh()
        pushQuiet(
            all,
            if (target.isPinned) "已取消置顶" else "已置顶",
            "已置顶，云端稍后同步",
        )
    }

    fun setColor(target: Diary, argb: Int) {
        val hex = String.format("#%06X", 0xFFFFFF and argb)
        val all = store.loadAll().map {
            if (it.uuid == target.uuid) it.copy(color = hex, updateTime = System.currentTimeMillis()) else it
        }
        store.save(all)
        refresh()
        pushQuiet(all, "底色已改", "底色已改，云端稍后同步")
    }

    // ── 阅读标注（annotations.json + 书本划线/书签） ──
    private val appCtx: Context = store.ctxForImages()

    /** 划完线 / 删完线后静默推一次，不打断当前操作 */
    fun syncMarksQuiet() {
        if (!hasAccount) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { MarkSync.sync(appCtx) }.isSuccess }
            if (ok) lastSyncAt = System.currentTimeMillis()
        }
    }

    // ── 同步 ──
    fun sync(silent: Boolean = false) {
        if (!hasAccount) {
            if (!silent) notify("先在设置里填好坚果云账号", Tone.WARN)
            return
        }
        scope.launch {
            if (!silent) syncing = true
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val local = store.loadAll()
                    var remote = dav.pull()
                    var merged = if (remote == null) local else Merge.merge(local, remote)
                    if (remote != null) {
                        val etag = dav.etag()
                        runCatching { dav.push(merged, etag) }.onFailure { e ->
                            if (e.message?.contains("已被其他设备修改") == true) {
                                remote = dav.pull()
                                merged = Merge.merge(local, remote ?: emptyList())
                                dav.push(merged, dav.etag())
                            } else throw e
                        }
                    } else {
                        dav.push(merged)
                    }
                    val up = dav.uploadMissing(merged)
                    store.save(merged)
                    val books = runCatching { dav.syncBooks(bookStore) }
                    val marks = runCatching { MarkSync.sync(appCtx) }
                    val alive = merged.count { !it.isDeleted }
                    val text = buildString {
                        append("同步完成，共 $alive 篇")
                        if (up > 0) append("，上传图片 $up 张")
                        books.onSuccess { b ->
                            if (b.uploaded > 0) append("，上传书籍 ${b.uploaded} 本")
                            if (b.downloaded > 0) append("，下载书籍 ${b.downloaded} 本")
                            if (b.removed > 0) append("，清理书籍 ${b.removed} 本")
                        }.onFailure { append("；书籍同步失败：${it.message ?: "未知错误"}") }
                        marks.onFailure { append("；标注同步失败：${it.message ?: "未知错误"}") }
                    }
                    text to (books.isSuccess && marks.isSuccess)
                }
            }
            refresh()
            shelfVersion++
            annotationVersion++
            if (!silent) syncing = false
            outcome.onSuccess { (text, booksOk) ->
                lastSyncAt = System.currentTimeMillis()
                if (!silent) notify(text, if (booksOk) Tone.GOOD else Tone.WARN)
                else if (!booksOk) notify(text, Tone.WARN)
            }.onFailure {
                notify("同步失败：${it.message ?: "网络异常"}", Tone.BAD)
            }
        }
    }

    /** 导入「一本日记」的 diary.json，按 uuid 合并，不覆盖较新的本地条目 */
    fun importJson(text: String) {
        scope.launch {
            val incoming = withContext(Dispatchers.IO) { Share.parseDiaryJson(text) }
            if (incoming == null) { notify("导入失败：不是有效的 diary.json", Tone.BAD); return@launch }
            val merged = withContext(Dispatchers.IO) {
                val (list, added, updated) = Share.importInto(store.loadAll(), incoming)
                store.save(list)
                Triple(list, added, updated)
            }
            refresh()
            notify("导入完成：新增 ${merged.second} 篇，更新 ${merged.third} 篇", Tone.GOOD)
        }
    }

    private var context: Context = store.ctxForImages()

    companion object {
        fun create(ctx: Context, scope: CoroutineScope) = AppState(
            store = DiaryStore(ctx),
            dav = WebDavSync(ctx),
            annotationStore = AnnotationStore(ctx),
            bookStore = BookStore(ctx),
            scope = scope,
        )
    }
}
