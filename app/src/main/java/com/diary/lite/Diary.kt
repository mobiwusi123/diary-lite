package com.diary.lite

import org.json.JSONObject
import java.util.UUID

/**
 * 日记数据模型 —— 字段与「一本日记」的 diary.json 完全兼容
 */
data class Diary(
    val id: String = UUID.randomUUID().toString(),
    val content: String = "",
    val createTime: Long = System.currentTimeMillis(),
    val updateTime: Long = System.currentTimeMillis(),
    val images: String = "",      // 云端 URL，| 分隔
    val localImages: String = "", // 本地路径，| 分隔
    val city: String = "",
    val address: String = "",
    val temperature: String = "",
    val weather: String = "",
    val color: String = "#F8F8F8",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val device: String = "",
    val tag: String = "",
    val uuid: String = UUID.randomUUID().toString(),
    val isDeleted: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("content", content)
        put("createTime", createTime)
        put("updateTime", updateTime)
        put("images", images)
        put("localImages", localImages)
        put("city", city)
        put("address", address)
        put("temperature", temperature)
        put("weather", weather)
        put("color", color)
        put("latitude", latitude)
        put("longitude", longitude)
        put("device", device)
        put("tag", tag)
        put("uuid", uuid)
        put("isDeleted", isDeleted)
        // 兼容「一本日记」的 recordTime 字段
        put("recordTime", createTime)
    }


    /** 图片名列表（去掉路径前缀，只留 <uuid>.jpeg） */
    val imageNames: List<String>
        get() = images.split("|").filter { it.isNotBlank() }.map { it.substringAfterLast('/') }

    fun withImageNames(names: List<String>): Diary =
        copy(images = names.joinToString("|"))

    fun softDelete(now: Long = System.currentTimeMillis()): Diary =
        copy(isDeleted = true, updateTime = now)

    private fun uuids(field: String): List<String> =
        field.split("|").filter { it.isNotBlank() }.map { it.substringAfterLast('/') }

    /** 统一成本地存储名：<uuid>.jpeg（去查询串、后缀换 .jpeg） */
    private fun normalizeName(raw: String): String {
        val base = raw.substringAfterLast('/').substringBefore('?')
        return if (base.endsWith(".jpeg")) base else base.substringBeforeLast('.', base) + ".jpeg"
    }

    /** images 字段里所有图片（URL 或文件名），统一映射成 <uuid>.jpeg 本地名 */
    val remoteImageNames: List<String> get() =
        uuids(images).filter { it.endsWith(".jpeg") || it.endsWith(".jpg") || it.endsWith(".png") }
            .map { normalizeName(it) }

    /** localImages 字段里所有图片，统一映射成 <uuid>.jpeg 本地名 */
    val localImageNames: List<String> get() =
        uuids(localImages).filter { it.endsWith(".jpeg") || it.endsWith(".jpg") || it.endsWith(".png") }
            .map { normalizeName(it) }

    /** 本条日记引用的全部图片（云端 + 本地，去重） */
    val allImageNames: List<String>
        get() = (remoteImageNames + localImageNames).distinct()

    /** 置顶标记：存在 color 字段里（旧版曾用 tag="pin"，两种都认） */
    val isPinned: Boolean get() = color == PIN_COLOR || tag == PIN_TAG

    fun withPinned(p: Boolean): Diary =
        copy(color = if (p) PIN_COLOR else "#F8F8F8", updateTime = System.currentTimeMillis())

    companion object {
        /** 卡片底色字段（color）的保留值：该值表示这篇日记被置顶，随 diary.json 一起同步 */
        const val PIN_COLOR = "#PIN"
        const val PIN_TAG = "pin"

        fun fromJson(o: JSONObject): Diary = Diary(
            content = o.optString("content"),
            createTime = o.optLong("createTime", o.optLong("recordTime")),
            updateTime = o.optLong("updateTime", o.optLong("createTime")),
            images = o.optString("images"),
            localImages = o.optString("localImages"),
            city = o.optString("city"),
            address = o.optString("address"),
            temperature = o.optString("temperature"),
            weather = o.optString("weather"),
            color = o.optString("color", "#F8F8F8"),
            latitude = o.optDouble("latitude", 0.0),
            longitude = o.optDouble("longitude", 0.0),
            device = o.optString("device"),
            tag = o.optString("tag"),
            uuid = o.optString("uuid").ifEmpty { UUID.randomUUID().toString() },
            isDeleted = o.optBoolean("isDeleted", false)
        )
    }
}
