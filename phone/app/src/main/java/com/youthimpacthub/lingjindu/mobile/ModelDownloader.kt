package com.youthimpacthub.lingjindu.mobile

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 模型下载器（2026-12-14 蒋老师要求：手机端不再捆绑模型文件，首次启动自动下载）。
 *
 * 两套模型，同一套下载逻辑：
 *  - 识别模型（Paraformer）：首次启动自动下载到 `filesDir/paraformer/`
 *  - 标点模型（offlinePunctuation，可选）：用户在设置页点了才下载到 `filesDir/punct/`
 *
 * 模型源 = **ModelScope 优先**（国内可达），HuggingFace 兜底：
 * HuggingFace 在国内时快时慢、甚至直接连不上；ModelScope 上是同一模型
 * （csukuangfj/sherpa-onnx-paraformer-trilingual-zh-cantonese-en）的国内镜像，
 * `tokens.txt` 与官方那份逐字节一致（实测 118931 字节）。
 *
 * 下载到 `filesDir/<name>/`（App 私有目录，不用外部存储权限）。
 * 断点续传：未下完的存成 `<name>.part`，重试走 HTTP Range 接着下。
 */
object ModelDownloader {

    private const val TAG = "ModelDownloader"

    /** 识别模型文件清单：文件名 → 候选下载 URL（按顺序试，第一个失败换下一个）。 */
    val FILES: List<Pair<String, List<String>>> = listOf(
        "model.int8.onnx" to listOf(
            "https://modelscope.cn/models/pengzhendong/sherpa-onnx-paraformer-trilingual-zh-cantonese-en/resolve/master/model.int8.onnx",
            "https://huggingface.co/csukuangfj/sherpa-onnx-paraformer-trilingual-zh-cantonese-en/resolve/main/model.int8.onnx",
        ),
        "tokens.txt" to listOf(
            "https://modelscope.cn/models/pengzhendong/sherpa-onnx-paraformer-trilingual-zh-cantonese-en/resolve/master/tokens.txt",
            "https://huggingface.co/csukuangfj/sherpa-onnx-paraformer-trilingual-zh-cantonese-en/resolve/main/tokens.txt",
        ),
    )

    /** 标点模型清单：CT-Transformer zh-en int8（约 72MB）。ModelScope 镜像优先（国内可达，与识别模型同一策略） */
    val PUNCT_FILES: List<Pair<String, List<String>>> = listOf(
        "model.int8.onnx" to listOf(
            "https://modelscope.cn/models/ranger810/sherpa-onnx-punct-ct-transformer-zh-en-vocab272727-2024-04-12-int8/resolve/master/model.int8.onnx",
            "https://huggingface.co/ranger810/sherpa-onnx-punct-ct-transformer-zh-en-vocab272727-2024-04-12-int8/resolve/main/model.int8.onnx",
            "https://huggingface.co/lorneluo/sherpa-onnx-punct-ct-transformer-zh-en-vocab272727-2024-04-12-int8/resolve/main/model.int8.onnx",
        ),
    )

    /** 人脸识别模型（GhostFaceNets fp32，16.2MB，MIT）。ModelScope 优先（自建公开库），GitHub ModelZoo 兜底 */
    val FACE_FILES: List<Pair<String, List<String>>> = listOf(
        "ghostface_fp32.onnx" to listOf(
            "https://www.modelscope.cn/models/jiangcat8301/GhostFaceNets-fp32/resolve/master/ghostface_fp32.onnx",
            "https://github.com/andestech/ModelZoo/raw/master/GhostFaceNet/Model/ghostface_fp32.onnx",
        ),
    )

    /** 人脸识别模型显示名。 */
    const val FACE_DISPLAY_NAME = "GhostFaceNets fp32 (ONNX)"

    /** 模型显示名（settings 页展示）。 */
    const val DISPLAY_NAME = "sherpa-onnx Paraformer (trilingual zh/cantonese/en, int8)"

    /** 标点模型显示名。 */
    const val PUNCT_DISPLAY_NAME = "offlinePunctuation (CT-Transformer zh/en, int8)"

    fun dir(ctx: Context): File = File(ctx.filesDir, "paraformer").also { it.mkdirs() }

    /** 标点模型目录：filesDir/punct/ */
    fun punctDir(ctx: Context): File = File(ctx.filesDir, "punct").also { it.mkdirs() }

    /** 人脸识别模型目录：filesDir/face/ */
    fun faceDir(ctx: Context): File = File(ctx.filesDir, "face").also { it.mkdirs() }

    /** 人脸识别模型是否已下载。 */
    fun faceReady(ctx: Context): Boolean = FACE_FILES.all { (name, _) ->
        File(faceDir(ctx), name).length() > 0
    }

    /** 删掉人脸识别模型文件（回到"未下载"状态）。 */
    fun faceDelete(ctx: Context) {
        faceDir(ctx).listFiles()?.forEach { it.delete() }
    }

    /** 模型是否已就绪。 */
    fun ready(ctx: Context): Boolean = FILES.all { (name, _) ->
        File(dir(ctx), name).length() > 0
    }

    /** 标点模型是否已下载（下载了才可能启用）。 */
    fun punctReady(ctx: Context): Boolean = PUNCT_FILES.all { (name, _) ->
        File(punctDir(ctx), name).length() > 0
    }

    /** 删掉标点模型文件（回到"未下载"状态）。 */
    fun punctDelete(ctx: Context) {
        punctDir(ctx).listFiles()?.forEach { it.delete() }
    }

    /**
     * 模型总大小（字节）= **各文件远端 Content-Length 之和**。
     *
     * ⚠ 不能混用"本地已有文件的实际大小"：tokens.txt 先下完时只有 116KB，
     * 混进去会让分母变成 176MB+116KB，百分比提前到 100%、进度条显示 `176.6MB / 116KB`。
     * 统一按远端大小算，分母才是"完整模型多大"。
     */
    suspend fun totalSize(ctx: Context): Long = withContext(Dispatchers.IO) { totalSize(FILES) }

    /** 标点模型总大小（字节）。 */
    suspend fun punctTotalSize(ctx: Context): Long = withContext(Dispatchers.IO) { totalSize(PUNCT_FILES) }

    /** 人脸识别模型总大小（字节）。 */
    suspend fun faceTotalSize(ctx: Context): Long = withContext(Dispatchers.IO) { totalSize(FACE_FILES) }

    private fun totalSize(files: List<Pair<String, List<String>>>): Long {
        var sum = 0L
        for ((_, urls) in files) sum += remoteLength(urls)
        return sum
    }

    /**
     * 挨个候选源问文件总大小。
     *
     * **不能用 HEAD**：ModelScope 的 HEAD 返回 200 但**不带 Content-Length**（实测），
     * 拿到的长度是 0 → 进度条没有分母。
     * 改用 `GET + Range: bytes=0-0`，从响应的 `Content-Range: bytes 0-0/<总长>` 里取总长。
     * （HuggingFace 与 ModelScope 都支持 Range，且都会跟随 302 到 CDN。）
     */
    private fun remoteLength(urls: List<String>): Long {
        for (url in urls) {
            try {
                val c = openFollow(url, "bytes=0-0")
                val code = c.responseCode
                var total = 0L
                if (code == 206) {
                    // Content-Range: bytes 0-0/244684152
                    val cr = c.getHeaderField("Content-Range")
                    total = cr?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: 0L
                }
                if (total <= 0) {
                    // 某些源不给 Range（返回 200 整文件）→ 用 Content-Length
                    total = c.getHeaderFieldLong("Content-Length", -1L)
                }
                c.disconnect()
                if (total > 0) return total
            } catch (t: Throwable) {
                // 试下一个源
            }
        }
        return 0L
    }

    /**
     * 下载识别模型。已下好则直接回调 onDone。
     * onProgress(downloaded, total)：累计字节数。
     */
    suspend fun download(
        ctx: Context,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) = downloadInto(ctx, dir(ctx), FILES, onProgress, onDone, onError)

    /** 下载标点模型（用户点了设置页的下载才调）。 */
    suspend fun punctDownload(
        ctx: Context,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) = downloadInto(ctx, punctDir(ctx), PUNCT_FILES, onProgress, onDone, onError)

    /** 下载人脸识别模型（支持取消：isCancelled 返回 true 时抛 CancellationException，保留 .part 续传）。 */
    suspend fun faceDownload(
        ctx: Context,
        isCancelled: () -> Boolean,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) = downloadInto(ctx, faceDir(ctx), FACE_FILES, onProgress, onDone, onError, isCancelled)

    private suspend fun downloadInto(
        ctx: Context,
        targetDir: File,
        files: List<Pair<String, List<String>>>,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit,
        isCancelled: () -> Boolean = { false },
    ) = withContext(Dispatchers.IO) {
        if (files.all { (name, _) -> File(targetDir, name).length() > 0 }) {
            onDone()
            return@withContext
        }
        val total = totalSize(files)
        var done = 0L
        try {
            for ((name, urls) in files) {
                val target = File(targetDir, name)
                if (target.length() > 0) {
                    // 已下好：按远端大小计入（与 total 同一口径）
                    val remote = remoteLength(urls)
                    done += if (remote > 0) remote else target.length()
                    onProgress(done, total)
                    continue
                }
                // 挨个候选源试；全失败才报错
                var lastErr: Throwable? = null
                var fetched = false
                for (url in urls) {
                    try {
                        if (isCancelled()) throw java.util.concurrent.CancellationException("cancelled")
                        val got = fetchOne(targetDir, name, url, { bytes ->
                            onProgress(done + bytes, total)
                        }, isCancelled)
                        done += got
                        fetched = true
                        break
                    } catch (e: java.util.concurrent.CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "source failed $url: $t")
                        lastErr = t
                    }
                }
                if (!fetched) throw lastErr ?: IllegalStateException("err.model.allSources")
            }
            onDone()
        } catch (e: java.util.concurrent.CancellationException) {
            throw e                      // 用户取消：保留 .part，下次续传
        } catch (t: Throwable) {
            Log.w(TAG, "download failed: $t")
            onError(t.message ?: t.javaClass.simpleName)
        }
    }

    /**
     * 打开连接并**手动跟随重定向**（保留 Range 头）。
     *
     * ModelScope / HuggingFace 都是 302 → CDN 直链。Android 的 HttpURLConnection
     * 自动重定向不保留请求头 → Range 丢失 → 断点续传失效，所以自己跟。
     */
    private fun openFollow(url: String, range: String?): HttpURLConnection {
        var current = url
        var hops = 0
        while (true) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.instanceFollowRedirects = false
            if (range != null) c.setRequestProperty("Range", range)
            val code = c.responseCode
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("err.model.redirectNoLocation")
                current = URL(URL(current), loc).toString()
                hops++
                if (hops > 5) throw IllegalStateException("err.model.tooManyRedirects")
                continue
            }
            return c
        }
    }

    /**
     * 从一个源下单个文件（支持 Range 断点续传）。
     * 返回该文件的总字节数；onProgress 回调传入**该文件已下字节**。
     */
    private fun fetchOne(
        targetDir: File,
        name: String,
        url: String,
        onProgress: (Long) -> Unit,
        isCancelled: () -> Boolean = { false },
    ): Long {
        val target = File(targetDir, name)
        val part = File(targetDir, "$name.part")
        val already = if (part.exists()) part.length() else 0L
        // ⚠ 手动跟随重定向：HttpURLConnection 的自动重定向**不保留自定义 Range 头**
        //   → 续传会失效（每次从头下）。ModelScope/HF 都是 302 到 CDN，必须手动跟。
        val c = openFollow(url, if (already > 0) "bytes=$already-" else null)
        try {
            val code = c.responseCode
            if (code != 200 && code != 206) throw IllegalStateException("HTTP $code")
            // 206 = 断点续传（追加写）；200 = 从头（覆盖写）
            val append = code == 206 && already > 0
            val len = c.contentLengthLong
            var got = if (append) already else 0L
            java.io.FileOutputStream(part, append).use { fos ->
                c.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (isCancelled()) throw java.util.concurrent.CancellationException("cancelled")
                            val n = input.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                            got += n
                            onProgress(got)
                        }
                }
            }
            if (len > 0 && got < len) throw IllegalStateException("err.model.incomplete|$got|$len")
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            return got
        } finally {
            c.disconnect()
        }
    }
}
