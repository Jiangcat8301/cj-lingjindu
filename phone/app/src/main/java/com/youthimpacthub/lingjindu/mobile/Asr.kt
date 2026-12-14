package com.youthimpacthub.lingjindu.mobile

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * sherpa-onnx + Paraformer 整段识别（中英文混合，中文为主）。
 *
 * **模型不再捆在 APK 里**（2026-12-14 蒋老师要求）：首次启动时从 HuggingFace 下载到
 * `filesDir/paraformer/`，下载完成前 agent 功能不可用。
 * 模型加载用 assetsManager=null + 文件路径（sherpa 支持直接给绝对路径）。
 */
class Asr(context: Context) {

    /** 模型目录：filesDir/paraformer/（下载后的位置，不是 assets） */
    val modelDir: java.io.File = java.io.File(context.filesDir, "paraformer")

    /** 模型是否已就绪（两个文件都在且非空）。 */
    val ready: Boolean
        get() = java.io.File(modelDir, "model.int8.onnx").length() > 0 &&
            java.io.File(modelDir, "tokens.txt").length() > 0

    private val recognizer: OfflineRecognizer? = if (ready) {
        OfflineRecognizer(
            null,
            OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    paraformer = OfflineParaformerModelConfig(
                        model = File(modelDir, "model.int8.onnx").absolutePath,
                    ),
                    tokens = File(modelDir, "tokens.txt").absolutePath,
                    numThreads = 2,
                    provider = "cpu",
                    debug = false,
                ),
                decodingMethod = "greedy_search",
            ),
        )
    } else null

    /** 模型未下载完成时抛这个。 */
    class ModelNotReady : IllegalStateException("模型还没下载完")

    /** 眼镜端给的是 ch0/ch1 双声道 wav，取 ch0 送识别。 */
    fun decode(wav: ByteArray): String {
        val rec = recognizer ?: throw ModelNotReady()
        val (samples, sampleRate) = wavToCh0(wav)
        val stream = rec.createStream()
        try {
            stream.acceptWaveform(samples, sampleRate)
            rec.decode(stream)
            return rec.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    private fun wavToCh0(wav: ByteArray): Pair<FloatArray, Int> {
        require(wav.size > 44 && String(wav, 0, 4) == "RIFF") { "不是 wav" }
        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var channels = 1
        var sampleRate = 16000
        var dataOff = -1
        var dataLen = 0
        while (pos + 8 <= wav.size) {
            val id = String(wav, pos, 4)
            val size = buf.getInt(pos + 4)
            if (id == "fmt ") {
                channels = buf.getShort(pos + 10).toInt().coerceAtLeast(1)
                sampleRate = buf.getInt(pos + 12)
            } else if (id == "data") {
                dataOff = pos + 8
                dataLen = minOf(size, wav.size - dataOff)
            }
            pos += 8 + size + (size and 1)
        }
        require(dataOff > 0 && dataLen > 0) { "wav 没有 data 段" }
        val frames = dataLen / (2 * channels)
        val out = FloatArray(frames)
        for (i in 0 until frames) out[i] = buf.getShort(dataOff + i * 2 * channels) / 32768f
        Log.i(TAG, "wav ch=$channels sr=$sampleRate frames=$frames")
        return out to sampleRate
    }

    companion object {
        private const val TAG = "Asr"
    }
}
