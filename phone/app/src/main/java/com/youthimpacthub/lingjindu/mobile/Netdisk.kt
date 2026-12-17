package com.youthimpacthub.lingjindu.mobile

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/**
 * 飞书云盘暂存中转（tenant_access_token 应用身份）。
 * 所有函数都是阻塞 IO，调用方必须在后台线程跑。
 * 目录约定：应用云空间根目录下的 cj-lingjindu-temp/。
 */
object Netdisk {
    private const val BASE = "https://open.feishu.cn/open-apis"
    const val TEMP_DIR = "cj-lingjindu-temp"

    private class R(val json: JSONObject, val bytes: ByteArray? = null)

    private fun open(method: String, path: String, token: String?, body: ByteArray?, ct: String?): HttpURLConnection {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 60000
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (ct != null) c.setRequestProperty("Content-Type", ct)
        if (body != null) {
            c.doOutput = true
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        }
        return c
    }

    private fun read(c: HttpURLConnection): R {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: c.inputStream)
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        c.disconnect()
        val j = try { JSONObject(String(bytes, Charsets.UTF_8)) } catch (_: Throwable) { JSONObject() }
        if (code !in 200..299 || (j.has("code") && j.optInt("code") != 0)) {
            throw IllegalStateException(j.optString("msg", "HTTP $code").ifBlank { "HTTP $code" })
        }
        return R(j, bytes)
    }

    private fun getJson(token: String, path: String): JSONObject = read(open("GET", path, token, null, null)).json

    private fun postJson(token: String, path: String, body: JSONObject): JSONObject =
        read(open("POST", path, token, body.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8")).json

    /** tenant_access_token */
    fun token(appId: String, appSecret: String): String {
        val body = JSONObject().put("app_id", appId).put("app_secret", appSecret)
        val j = read(open("POST", "/auth/v3/tenant_access_token/internal", null,
            body.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8")).json
        val t = j.optString("tenant_access_token")
        if (t.isBlank()) throw IllegalStateException(j.optString("msg", "token failed"))
        return t
    }

    /** 授权码验证：能拿到 token 且能读根目录即算成功。 */
    fun verify(appId: String, appSecret: String): String {
        val t = token(appId, appSecret)
        getJson(t, "/drive/explorer/v2/root_folder/meta")
        return t
    }

    /** 根目录 → 找到/创建 cj-lingjindu-temp，返回目录 token。 */
    fun ensureFolder(token: String, cached: String): String {
        if (cached.isNotBlank()) return cached
        val root = getJson(token, "/drive/explorer/v2/root_folder/meta")
            .optJSONObject("data")?.optString("token").orEmpty()
        if (root.isBlank()) throw IllegalStateException("no root folder")
        val q = URLEncoder.encode(root, "UTF-8")
        val list = getJson(token, "/drive/v1/files?folder_token=$q&page_size=50")
        val arr = list.optJSONObject("data")?.optJSONArray("files")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("name") == TEMP_DIR && o.optString("type") == "folder") {
                    return o.optString("token")
                }
            }
        }
        val created = postJson(token, "/drive/v1/files/create_folder",
            JSONObject().put("name", TEMP_DIR).put("folder_token", root))
        return created.optJSONObject("data")?.optString("token").orEmpty()
            .ifBlank { throw IllegalStateException("create folder failed") }
    }

    /** 上传一个文件进目录（upload_all，multipart），返回 file_token。>20MB 走分片。 */
    fun upload(token: String, folder: String, name: String, bytes: ByteArray): String {
        val limit = 20 * 1024 * 1024
        if (bytes.size > limit) return uploadChunked(token, folder, name, bytes)
        val boundary = "----lj" + UUID.randomUUID().toString().replace("-", "")
        val out = ByteArrayOutputStream()
        fun field(k: String, v: String) {
            out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n").toByteArray())
        }
        field("file_name", name)
        field("parent_type", "explorer")
        field("parent_node", folder)
        field("size", bytes.size.toString())
        out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\n" +
            "Content-Type: application/octet-stream\r\n\r\n").toByteArray())
        out.write(bytes)
        out.write("\r\n--$boundary--\r\n".toByteArray())
        val j = read(open("POST", "/drive/v1/files/upload_all", token, out.toByteArray(),
            "multipart/form-data; boundary=$boundary")).json
        return j.optJSONObject("data")?.optString("file_token").orEmpty()
            .ifBlank { throw IllegalStateException("upload failed") }
    }

    private fun uploadChunked(token: String, folder: String, name: String, bytes: ByteArray): String {
        val prep = postJson(token, "/drive/v1/files/upload_prepare",
            JSONObject().put("file_name", name).put("parent_type", "explorer")
                .put("parent_node", folder).put("size", bytes.size))
        val data = prep.optJSONObject("data") ?: throw IllegalStateException("prepare failed")
        val uploadId = data.optString("upload_id")
        val blockSize = data.optInt("block_size", 4 * 1024 * 1024).coerceAtLeast(1)
        val blockNum = (bytes.size + blockSize - 1) / blockSize
        for (seq in 0 until blockNum) {
            val s = seq * blockSize
            val e = minOf(bytes.size, s + blockSize)
            val chunk = bytes.copyOfRange(s, e)
            val boundary = "----ljp" + UUID.randomUUID().toString().replace("-", "")
            val out = ByteArrayOutputStream()
            fun field(k: String, v: String) {
                out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n").toByteArray())
            }
            field("upload_id", uploadId)
            field("seq", seq.toString())
            field("size", chunk.size.toString())
            out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n").toByteArray())
            out.write(chunk)
            out.write("\r\n--$boundary--\r\n".toByteArray())
            read(open("POST", "/drive/v1/files/upload_part", token, out.toByteArray(),
                "multipart/form-data; boundary=$boundary"))
        }
        val fin = postJson(token, "/drive/v1/files/upload_finish",
            JSONObject().put("upload_id", uploadId).put("block_num", blockNum))
        return fin.optJSONObject("data")?.optString("file_token").orEmpty()
            .ifBlank { throw IllegalStateException("upload finish failed") }
    }

    fun download(token: String, fileToken: String): ByteArray {
        val c = open("GET", "/drive/v1/files/$fileToken/download", token, null, null)
        val code = c.responseCode
        if (code !in 200..299) {
            val msg = try { (c.errorStream ?: c.inputStream).use { String(it.readBytes()) } } catch (_: Throwable) { "" }
            c.disconnect()
            throw IllegalStateException("download HTTP $code $msg")
        }
        return c.inputStream.use { it.readBytes() }
    }

    fun deleteFile(token: String, fileToken: String) {
        val c = open("DELETE", "/drive/v1/files/$fileToken?type=file", token, null, null)
        val code = c.responseCode
        c.disconnect()
        if (code !in 200..299) throw IllegalStateException("delete HTTP $code")
    }
}
