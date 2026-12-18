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
 * 坚果云 WebDAV —— 纯 Basic Auth，不依赖任何官方服务器。
 * 密码用 Android Keystore AES-GCM 加密后存 SharedPreferences。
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
        get() = CryptoPrefs.getDecrypted(prefs, "password")
        set(v) { CryptoPrefs.putEncrypted(prefs, "password", v.trim()) }

    /** 加密读取可能失败（如 Keystore 异常），这里给 UI 一个可展示的错误 */
    fun passwordError(): String? = CryptoPrefs.lastError

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    private fun auth() = Credentials.basic(account, password, Charsets.UTF_8)
    private fun dirUrl() = "${server.trimEnd('/')}/diary"
    private fun fileUrl(n: String) = "${dirUrl()}/$n"

    /** 拉取云端日记（含 isDeleted 软删除条目），云端无则返回 null */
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
        }
    }

    /** 云端 diary.json 的 ETag（GET 返回头；404 返回 null） */
    fun etag(): String? {
        val req = Request.Builder().url(fileUrl("diary.json"))
            .header("Authorization", auth()).head().build()
        return runCatching {
            client.newCall(req).execute().use { r ->
                if (r.code == 404) null else r.header("ETag")
            }
        }.getOrNull()
    }

    /** 上传日记（整份 diary.json，含软删除标记）。带 ifMatch 做乐观锁，云端被改过则抛异常 */
    fun push(diaries: List<Diary>, ifMatch: String? = null) {
        ensureDir()
        val arr = JSONArray()
        diaries.forEach { arr.put(it.toJson()) }
        val root = JSONObject().apply {
            put("json", arr.toString()); put("catagory", "[]")
            put("model", "[]"); put("tag", "[]")
        }
        val builder = Request.Builder().url(fileUrl("diary.json"))
            .header("Authorization", auth())
            .put(root.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        if (ifMatch != null) builder.header("If-Match", ifMatch)
        client.newCall(builder.build()).execute().use {
            if (it.code == 412) throw Exception("云端已被其他设备修改，请重试同步")
            if (!it.isSuccessful) throw Exception("上传失败 HTTP ${it.code}")
        }
    }

    /**
     * 获取图片到本地缓存，返回本地 File；失败返回 null。已有且非空直接返回。
     * name 也可以是完整 URL（从原版数据导入的云存储直链会走这里，按 URL 拉取并落到本地，
     * 之后就能随同步上传到自己的 /diary/ 目录）。
     */
    fun downloadImage(name: String, force: Boolean = false): File? {
        val cache = ImageStore.dir(ctx)
        val isUrl = name.startsWith("http://") || name.startsWith("https://")
        // 本地统一存成 <uuid>.jpeg：名字里的后缀（.jpg/.png）换成 .jpeg 以便原版 App 也认
        val raw = if (isUrl) name.substringAfterLast('/').substringBefore('?') else name
        val localName = if (raw.endsWith(".jpeg")) raw else raw.substringBeforeLast('.', raw) + ".jpeg"
        val local = File(cache, localName)
        if (!force && local.exists() && local.length() > 0) return local
        return runCatching {
            val builder = if (isUrl) Request.Builder().url(name)
            else Request.Builder().url(fileUrl(name)).header("Authorization", auth())
            val req = builder.get().build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return null
                val bytes = r.body?.bytes() ?: return null
                val tmp = File(cache, "$localName.tmp")
                tmp.writeBytes(bytes)
                if (local.exists()) local.delete()
                if (!tmp.renameTo(local)) { tmp.delete(); return null }
                // 传的是 URL 时，只有能从远端数据判断出文件名才需要改名，这里保持原名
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

    /** 云端是否已有某张图片（HEAD，不下载内容） */
    fun existsRemote(name: String): Boolean {
        val req = Request.Builder().url(fileUrl(name))
            .header("Authorization", auth()).head().build()
        return runCatching {
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * 把本地有、云端没有的图片传上去。
     * 先 HEAD 探测避免重复上传；force=true 时先传后探测（用于刚保存的日记）。
     * 返回实际上传张数。
     */
    fun uploadMissing(list: List<Diary>, force: Boolean = false): Int {
        var n = 0
        val done = HashSet<String>()
        list.forEach { d ->
            d.allImageNames.forEach { name ->
                if (!done.add(name)) return@forEach
                val f = ImageStore.localFile(ctx, name)
                if (f.exists() && f.length() > 0) {
                    if (!force && existsRemote(name)) return@forEach
                    runCatching {
                        uploadImage(name, f.readBytes()); n++
                    }
                }
            }
        }
        return n
    }

    /** 某条日记的本地图片还没上云的张数（HEAD 探测） */
    fun missingLocalImages(d: Diary): Int =
        d.allImageNames.count { name ->
            ImageStore.localFile(ctx, name).let { it.exists() && it.length() > 0 } &&
                !existsRemote(name)
        }

    /** 上传一张图片（不抛异常，返回是否成功） */
    fun uploadImageQuiet(name: String): Boolean = runCatching {
        val f = ImageStore.localFile(ctx, name)
        if (!f.exists() || f.length() == 0L) return false
        uploadImage(name, f.readBytes()); true
    }.getOrDefault(false)

    /** 云图片直链（给外部打开用） */
    fun imageUrl(name: String) = fileUrl(name)

    /** 确保 /diary/ 目录存在（MKCOL，目录已存在会返回 405，忽略） */
    fun ensureDir() {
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

    /** 解码本地图片文件，按 longEdge 缩放（长边不超过 longEdge，inSampleSize 采样） */
    fun decodeFile(f: File, longEdge: Int = 1400): android.graphics.Bitmap? = runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val edge = maxOf(bounds.outWidth, bounds.outHeight)
        while (edge / sample > longEdge * 2) sample *= 2
        val bmp = android.graphics.BitmapFactory.decodeFile(f.absolutePath,
            android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val e = maxOf(bmp.width, bmp.height)
        if (e <= longEdge) bmp else {
            val r = longEdge.toFloat() / e
            android.graphics.Bitmap.createScaledBitmap(bmp,
                (bmp.width * r).toInt().coerceAtLeast(1), (bmp.height * r).toInt().coerceAtLeast(1), true)
                .also { if (it !== bmp) bmp.recycle() }
        }
    }.getOrNull()
}
