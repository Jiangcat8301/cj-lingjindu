package com.youthimpacthub.lingjindu.mobile

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 人脸识别（手机端，GhostFaceNets fp32，NHWC RGB (x-127.5)/128，512 维）。
 *
 * 管线与 face-bench 实测基线一致：ML Kit 检测（最大脸、5 点关键点）→ 5 点相似变换对齐 112×112
 * → ONNX Runtime 求 embedding。识别结果（是否命中手机本地人脸库）由调用方用 embedding 查库决定；
 * key 为空 = 算出了 embedding，否则是 face.noface / face.error|原因。
 *
 * 图片文件：filesDir/face_img/m<msgId>.jpg（存图，最长边 ≤1600）与 t<msgId>.png
 * （给眼镜的小图：白底 + alpha=亮度，高 ≤100px，眼镜单绿屏按 alpha 当亮度显示）。
 */
object FaceRecognizer {

    private const val TAG = "FaceRecognizer"
    private const val TEMPLATE = ""

    // ArcFace 112x112 五点模板（同 face-bench / desktop_bench.py）
    private val TEMPLATE_PTS = arrayOf(
        floatArrayOf(38.2946f, 51.6963f),
        floatArrayOf(73.5318f, 51.5014f),
        floatArrayOf(56.0252f, 71.7366f),
        floatArrayOf(41.5493f, 92.3655f),
        floatArrayOf(70.7299f, 92.2041f),
    )

    @Volatile private var env: OrtEnvironment? = null
    @Volatile private var session: OrtSession? = null
    @Volatile private var detector: FaceDetector? = null

    fun imgDir(ctx: Context): File = File(ctx.filesDir, "face_img").also { it.mkdirs() }
    fun imgFile(ctx: Context, msgId: Long): File = File(imgDir(ctx), "m$msgId.jpg")
    fun thumbFile(ctx: Context, msgId: Long): File = File(imgDir(ctx), "t$msgId.png")

    /** 删掉某条消息的图片与小图（清空/删会话/删 agent 时用）。 */
    fun deleteFiles(ctx: Context, msgIds: List<Long>) {
        msgIds.forEach {
            try { imgFile(ctx, it).delete() } catch (_: Throwable) {}
            try { thumbFile(ctx, it).delete() } catch (_: Throwable) {}
            try {
                imgDir(ctx).listFiles()?.filter { f -> f.name.startsWith("v$it.") }?.forEach { it.delete() }
            } catch (_: Throwable) {}
            try {
                imgDir(ctx).listFiles()?.filter { f -> f.name.startsWith("a${it}_") }?.forEach { it.delete() }
            } catch (_: Throwable) {}
        }
    }

    /** 模型被删除/重下时释放 native 会话。 */
    @Synchronized
    fun release() {
        try { session?.close() } catch (_: Throwable) {}
        session = null
    }

    @Synchronized
    private fun getSession(ctx: Context): OrtSession? {
        session?.let { return it }
        val f = File(ModelDownloader.faceDir(ctx), "ghostface_fp32.onnx")
        if (!f.exists()) return null
        return try {
            val e = env ?: OrtEnvironment.getEnvironment().also { env = it }
            val opts = OrtSession.SessionOptions()
            opts.setIntraOpNumThreads(4)
            opts.addConfigEntry("session.intra_op.allow_spinning", "0")
            e.createSession(f.absolutePath, opts).also { session = it }
        } catch (t: Throwable) {
            Log.w(TAG, "session: $t")
            null
        }
    }

    @Synchronized
    private fun getDetector(): FaceDetector =
        detector ?: FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setMinFaceSize(0.1f)
                .build(),
        ).also { detector = it }

    private fun openStream(ctx: Context, uri: Uri?, file: File?): InputStream =
        if (uri != null) ctx.contentResolver.openInputStream(uri) ?: throw IllegalStateException("open uri")
        else (file ?: throw IllegalStateException("no source")).inputStream()

    /** 解码（按 EXIF 摆正、最长边缩到 maxSide 以内）。 */
    fun decodeScaled(ctx: Context, uri: Uri? = null, file: File? = null, maxSide: Int = 1600): Bitmap? {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(ctx, uri, file).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2

            var orientation = ExifInterface.ORIENTATION_NORMAL
            try {
                openStream(ctx, uri, file).use {
                    orientation = ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL,
                    )
                }
            } catch (_: Throwable) {}

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = openStream(ctx, uri, file).use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            val m = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            }
            val s = maxSide.toFloat() / max(raw.width, raw.height)
            if (s < 1f) m.postScale(s, s)
            if (m.isIdentity) return raw
            val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
            if (out !== raw) raw.recycle()
            return out
        } catch (t: Throwable) {
            Log.w(TAG, "decode: $t")
            return null
        }
    }

    /** 存 JPEG（q85）。返回文件字节数。 */
    fun saveJpeg(bmp: Bitmap, out: File, quality: Int = 85): Long {
        FileOutputStream(out).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, fos)
        }
        return out.length()
    }

    /**
     * 给眼镜的小图：高 ≤100px、白底 + alpha = 亮度（白 0xFFFFFF 配 alpha），PNG。
     * 眼镜端 `Image(colorFilter = ColorFilter.tint(Green))` 后 alpha 当亮度 → 单绿灰度图。
     */
    fun makeGlassesThumb(bmp: Bitmap, out: File, maxH: Int = 100): ByteArray {
        val h = maxH.coerceAtMost(bmp.height)
        val w = (bmp.width.toFloat() * h / bmp.height).toInt().coerceAtLeast(1)
        val scaled = if (bmp.height == h) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
        val px = IntArray(w * h)
        scaled.getPixels(px, 0, w, 0, 0, w, h)
        val outPx = IntArray(w * h)
        for (i in px.indices) {
            val p = px[i]
            val r = (p shr 16) and 0xff; val g = (p shr 8) and 0xff; val b = p and 0xff
            val luma = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
            outPx[i] = (luma shl 24) or 0x00FFFFFF
        }
        val argb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        argb.setPixels(outPx, 0, w, 0, 0, w, h)
        val baos = ByteArrayOutputStream()
        argb.compress(Bitmap.CompressFormat.PNG, 100, baos)
        val bytes = baos.toByteArray()
        out.writeBytes(bytes)
        if (scaled !== bmp) scaled.recycle()
        argb.recycle()
        return bytes
    }

    /** 识别结果：key 非空 = 出错 / 没检测到人脸（tf 的 key）；key 空 = 成功，embedding 是 512 维 L2 归一化向量。
     *  box = 最大那张脸的框，归一化 [l,t,r,b]（0..1，相对 analyze 解码后的图）；没人脸/出错为 null。 */
    class Recog(val key: String, val embedding: FloatArray? = null, val box: FloatArray? = null)

    /** 分析一张图片：检测（最大脸）→ 对齐 → embedding。查库 / 入库由调用方拿 embedding 后做。 */
    suspend fun analyze(ctx: Context, file: File): Recog = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        try {
            val bmp = decodeScaled(ctx, file = file, maxSide = 1280) ?: return@withContext Recog("face.error|decode")
            val faces = Tasks.await(getDetector().process(InputImage.fromBitmap(bmp, 0)))
            val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                ?: return@withContext Recog("face.noface")
            val bb = face.boundingBox
            val bw = bmp.width.toFloat(); val bh = bmp.height.toFloat()
            val box = floatArrayOf(
                (bb.left / bw).coerceIn(0f, 1f), (bb.top / bh).coerceIn(0f, 1f),
                (bb.right / bw).coerceIn(0f, 1f), (bb.bottom / bh).coerceIn(0f, 1f),
            )
            val crop = align(bmp, face) ?: return@withContext Recog("face.noface")
            val s = getSession(ctx) ?: return@withContext Recog("face.error|model")
            Recog("", embed(s, crop), box)
        } catch (t: Throwable) {
            Log.w(TAG, "analyze: $t")
            Recog("face.error|" + (t.message ?: t.javaClass.simpleName))
        }
    }

    /** 5 点相似变换（Umeyama）→ 112×112 RGB。 */
    private fun align(bmp: Bitmap, face: Face): Bitmap? {
        val le = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: return null
        val re = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: return null
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position ?: return null
        val ml = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position ?: return null
        val mr = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position ?: return null
        val eyeL = if (le.x <= re.x) le else re
        val eyeR = if (le.x <= re.x) re else le
        val mL = if (ml.x <= mr.x) ml else mr
        val mR = if (ml.x <= mr.x) mr else ml
        val src = arrayOf(
            floatArrayOf(eyeL.x, eyeL.y), floatArrayOf(eyeR.x, eyeR.y), floatArrayOf(nose.x, nose.y),
            floatArrayOf(mL.x, mL.y), floatArrayOf(mR.x, mR.y),
        )
        var sx = 0f; var sy = 0f; var dx = 0f; var dy = 0f
        for (k in 0 until 5) {
            sx += src[k][0]; sy += src[k][1]
            dx += TEMPLATE_PTS[k][0]; dy += TEMPLATE_PTS[k][1]
        }
        sx /= 5; sy /= 5; dx /= 5; dy /= 5
        var a = 0f; var b = 0f; var norm = 0f
        for (k in 0 until 5) {
            val px = src[k][0] - sx; val py = src[k][1] - sy
            val qx = TEMPLATE_PTS[k][0] - dx; val qy = TEMPLATE_PTS[k][1] - dy
            a += px * qx + py * qy
            b += px * qy - py * qx
            norm += px * px + py * py
        }
        val theta = atan2(b, a)
        val scale = sqrt(a * a + b * b) / norm
        val c = cos(theta) * scale; val s = sin(theta) * scale
        val tx = dx - (c * sx - s * sy)
        val ty = dy - (s * sx + c * sy)
        val m = Matrix()
        m.setValues(floatArrayOf(c, -s, tx, s, c, ty, 0f, 0f, 1f))
        val out = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint().apply { isFilterBitmap = true; isAntiAlias = true }
        canvas.drawBitmap(bmp, m, paint)
        return out
    }

    /** GhostFaceNets: NHWC RGB (x-127.5)/128 → 512 维 L2 归一化 embedding（当前不落库）。 */
    private fun embed(s: OrtSession, bmp: Bitmap): FloatArray {
        val buf = FloatArray(3 * 112 * 112)
        val px = IntArray(112 * 112)
        bmp.getPixels(px, 0, 112, 0, 0, 112, 112)
        for (k in 0 until 112 * 112) {
            val p = px[k]
            val r = (p shr 16) and 0xff; val g = (p shr 8) and 0xff; val b = p and 0xff
            buf[k * 3] = (r - 127.5f) / 128f
            buf[k * 3 + 1] = (g - 127.5f) / 128f
            buf[k * 3 + 2] = (b - 127.5f) / 128f
        }
        val e = env ?: throw IllegalStateException("no ort env")
        val tensor = OnnxTensor.createTensor(e, FloatBuffer.wrap(buf), longArrayOf(1, 112, 112, 3))
        val res = s.run(mapOf(s.inputNames.first() to tensor))
        val out = (res[0] as OnnxTensor).floatBuffer
        val v = FloatArray(512)
        out.get(v)
        res.close(); tensor.close()
        var sum = 0f
        for (x in v) sum += x * x
        val inv = 1f / sqrt(sum)
        for (k in v.indices) v[k] *= inv
        return v
    }

    /** 主键生成：face task id。 */
    fun newTaskId(): String = java.util.UUID.randomUUID().toString()
}
