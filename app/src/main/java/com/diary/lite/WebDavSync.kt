package com.diary.lite

import android.content.Context
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 坚果云 WebDAV —— 纯 Basic Auth，不依赖任何官方服务器
 */
class WebDavSync(private val ctx: Context) {

    private val prefs = ctx.getSharedPreferences("webdav", Context.MODE_PRIVATE)

    var server: String
        get() = prefs.getString("server", "https://dav.jianguoyun.com/dav") ?: ""
        set(v) = prefs.edit().putString("server", v.trim().trimEnd('/')).apply()

    var account: String
        get() = prefs.getString("account", "") ?: ""
        set(v) = prefs.edit().putString("account", v.trim()).apply()

    var password: String
        get() = prefs.getString("password", "") ?: ""
        set(v) = prefs.edit().putString("password", v.trim()).apply()

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    private fun auth() = Credentials.basic(account, password, Charsets.UTF_8)
    private fun dirUrl() = "${server.trimEnd('/')}/diary"
    private fun fileUrl(n: String) = "${dirUrl()}/$n"

    /** 拉取云端日记，云端无则返回 null */
    fun pull(): List<Diary>? {
        val req = Request.Builder().url(fileUrl("diary.json"))
            .header("Authorization", auth()).get().build()
        client.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw Exception("拉取失败 HTTP ${r.code}")
            val body = r.body?.string() ?: return null
            val root = JSONObject(body)
            val arr = JSONArray(root.optString("json", "[]"))
            return (0 until arr.length()).map { Diary.fromJson(arr.getJSONObject(it)) }
                .filter { !it.isDeleted }
        }
    }

    /** 上传日记 */
    fun push(diaries: List<Diary>) {
        ensureDir()
        val arr = JSONArray()
        diaries.forEach { arr.put(it.toJson()) }
        val root = JSONObject().apply {
            put("json", arr.toString()); put("catagory", "[]")
            put("model", "[]"); put("tag", "[]")
        }
        val req = Request.Builder().url(fileUrl("diary.json"))
            .header("Authorization", auth())
            .put(root.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(req).execute().use {
            if (!it.isSuccessful) throw Exception("上传失败 HTTP ${it.code}")
        }
    }

    /** 下载图片到本地缓存，返回本地 File；失败返回 null */
    fun downloadImage(name: String): File? {
        val cache = File(ctx.filesDir, "images").apply { mkdirs() }
        val local = File(cache, name)
        if (local.exists() && local.length() > 0) return local
        return runCatching {
            val req = Request.Builder().url(fileUrl(name))
                .header("Authorization", auth()).get().build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return null
                val bytes = r.body?.bytes() ?: return null
                local.writeBytes(bytes)
                local
            }
        }.getOrNull()
    }

    /** 上传图片 */
    fun uploadImage(name: String, bytes: ByteArray) {
        ensureDir()
        val req = Request.Builder().url(fileUrl(name))
            .header("Authorization", auth())
            .put(bytes.toRequestBody("image/jpeg".toMediaType()))
            .build()
        client.newCall(req).execute().use {
            if (!it.isSuccessful) throw Exception("图片上传失败 HTTP ${it.code}")
        }
    }


    /** 把本地有、云端没有的图片传上去，返回上传张数 */
    fun uploadMissing(list: List<Diary>): Int {
        var n = 0
        list.forEach { d ->
            ImageStore.names(d.images).forEach { name ->
                val f = ImageStore.localFile(ctx, name)
                if (f.exists() && f.length() > 0) {
                    runCatching {
                        uploadImage(name, f.readBytes()); n++
                    }
                }
            }
        }
        return n
    }

    /** 云图片直链（给外部打开用） */
    fun imageUrl(name: String) = fileUrl(name)

    private fun ensureDir() {
        val req = Request.Builder().url(dirUrl() + "/")
            .header("Authorization", auth()).method("MKCOL", null).build()
        runCatching { client.newCall(req).execute().close() }
    }

    fun test(): String {
        val req = Request.Builder().url(server.trimEnd('/') + "/")
            .header("Authorization", auth()).header("Depth", "1")
            .method("PROPFIND", null).build()
        client.newCall(req).execute().use { r ->
            return when (r.code) {
                207 -> "连接成功"
                401 -> "账号或密码错误"
                else -> "HTTP ${r.code}"
            }
        }
    }
}
