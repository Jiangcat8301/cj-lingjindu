package com.youthimpacthub.lingjindu.rokid

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 静默拍照（无预览 UI）：手机发 T_TAKE_PHOTO → 眼镜后台用 CameraX ImageCapture 拍一张
 * → 缩到最长边 1280 / JPEG q80 → 通过 RFCOMM T_PHOTO 回传。
 * 不弹界面、不切页；失败回 null（调用方发空帧让手机提示失败）。回调在主线程。
 *
 * 注意：Rokid 眼镜相机没有上报 LENS_FACING（CameraValidator 验证失败、DEFAULT_BACK_CAMERA
 * 会抛「No available camera」），所以这里用「接受所有相机」的自定义 CameraSelector，
 * 并轮询等相机 OPEN 后再 takePicture（否则 CameraX 报 Camera is not active）。
 */
object SilentPhoto {
    private const val MAX_SIDE = 1280
    private const val MAX_WAIT = 3000L

    /** 自带 RESUMED 状态的 LifecycleOwner：App 在后台也能让 CameraX open 相机。 */
    private class ResumedOwner : LifecycleOwner {
        private val reg = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = reg
        init { reg.currentState = Lifecycle.State.RESUMED }
    }

    fun capture(ctx: Context, onDone: (ByteArray?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        try {
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                try {
                    val provider = future.get()
                    val ic = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setTargetResolution(android.util.Size(MAX_SIDE, MAX_SIDE))
                        .build()
                    val anyCamera = CameraSelector.Builder()
                        .addCameraFilter { infos -> ArrayList(infos) }
                        .build()
                    // 静默拍照可能在 App 退到后台（Activity 只有 CREATED）时被手机触发；CameraX 的
                    // bindToLifecycle 要求 STARTED/RESUMED 才会 open 相机 → 用自带的常驻 RESUMED owner。
                    val captureOwner = ResumedOwner()
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(captureOwner, anyCamera, ic)
                    android.util.Log.i(
                        "SilentPhoto",
                        "bound, lifecycle=" + captureOwner.lifecycle.currentState + " state=" + camera.cameraInfo.cameraState.value,
                    )
                    val tmp = File(ctx.cacheDir, "silent.jpg")
                    var waited = 0L
                    fun shoot() {
                        val state = camera.cameraInfo.cameraState.value
                        if (waited == 0L) android.util.Log.i("SilentPhoto", "poll state=" + state)
                        if (state?.type == CameraState.Type.OPEN) {
                            val opts = ImageCapture.OutputFileOptions.Builder(tmp).build()
                            ic.takePicture(
                                opts, ContextCompat.getMainExecutor(ctx),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        Thread({
                                            val bytes = try { compress(tmp) } catch (t: Throwable) { null }
                                            try { tmp.delete() } catch (_: Throwable) {}
                                            try { provider.unbindAll() } catch (_: Throwable) {}
                                            main.post { onDone(bytes) }
                                        }, "photo-compress").start()
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        android.util.Log.w("SilentPhoto", "onError: " + exception)
                                        try { provider.unbindAll() } catch (_: Throwable) {}
                                        onDone(null)
                                    }
                                },
                            )
                        } else if (waited >= MAX_WAIT) {
                            android.util.Log.w("SilentPhoto", "wait timeout")
                            try { provider.unbindAll() } catch (_: Throwable) {}
                            main.post { onDone(null) }
                        } else {
                            waited += 100
                            main.postDelayed({ shoot() }, 100)
                        }
                    }
                    main.postDelayed({ shoot() }, 100)
                } catch (t: Throwable) {
                    android.util.Log.w("SilentPhoto", "capture", t)
                    onDone(null)
                }
            }, ContextCompat.getMainExecutor(ctx))
        } catch (t: Throwable) {
            android.util.Log.w("SilentPhoto", "outer: " + t)
            onDone(null)
        }
    }

    private fun compress(file: File): ByteArray? {
        val raw = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        // CameraX 把摆正方向写在临时文件的 EXIF 里；decodeFile 不认 EXIF，
        // 直接重编码会把旋转丢掉（真机实测：不读 EXIF 传出去的图顺时针歪 90°）。
        val deg = exifDegrees(file)
        var bmp = raw
        if (deg != 0) {
            val m = android.graphics.Matrix()
            m.postRotate(deg.toFloat())
            val rotated = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (rotated !== bmp) bmp.recycle()
            bmp = rotated
        }
        val s = MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        var out = bmp
        if (s < 1f) {
            val scaled = android.graphics.Bitmap.createScaledBitmap(
                bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true,
            )
            if (scaled !== bmp) bmp.recycle()
            out = scaled
        }
        val baos = ByteArrayOutputStream()
        out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, baos)
        out.recycle()
        return baos.toByteArray()
    }

    /** 临时文件的 EXIF 旋转角（度）；读不到按 0。 */
    private fun exifDegrees(file: File): Int = try {
        when (
            android.media.ExifInterface(file.absolutePath)
                .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)
        ) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Throwable) {
        0
    }
}
