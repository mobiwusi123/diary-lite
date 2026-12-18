package com.diary.lite

/**
 * 多端合并：按 uuid 归并，同 uuid 取 updateTime 最大者；
 * 软删除（isDeleted=true）的条目保留在结果里（带 updateTime 墓碑），
 * 这样删除能在多端之间传播，而不是被另一端的旧副本「复活」。
 */
object Merge {
    fun merge(local: List<Diary>, remote: List<Diary>): List<Diary> {
        val byUuid = HashMap<String, Diary>()
        (local + remote).forEach { d ->
            val old = byUuid[d.uuid]
            if (old == null || d.updateTime > old.updateTime) byUuid[d.uuid] = d
        }
        return byUuid.values.toList()
    }
}
