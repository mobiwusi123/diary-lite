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
    }


    /** 图片名列表（去掉路径前缀，只留 <uuid>.jpeg） */
    val imageNames: List<String>
        get() = images.split("|").filter { it.isNotBlank() }.map { it.substringAfterLast('/') }

    fun withImageNames(names: List<String>): Diary =
        copy(images = names.joinToString("|"))

    companion object {
        fun fromJson(o: JSONObject): Diary = Diary(
            content = o.optString("content"),
            createTime = o.optLong("createTime"),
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
            uuid = o.optString("uuid").ifEmpty { UUID.randomUUID().toString() }
        )
    }
}
