package com.youthimpacthub.lingjindu.rokid

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.ByteArrayOutputStream
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 8 通道 AudioRecord（实测参数）→ 边录边 VAD → 停时产出 ch0/ch1 双声道 16bit WAV。
 *
 * VAD 三个坑都规避了：
 *  ① 阈值不写死：前 200ms 量噪底，阈值 = 噪底 + 12dB（街头噪底比室内高 30dB，写死必失效）
 *  ② 连续有声 ≥200ms 才算开口，开口前不计静音时长（否则还没张嘴就被超时掐掉）
 *  ③ 开口后才启动 2s 静音倒计时（咳嗽/关门声不会被当成"说完了"）
 */
class Recorder(
    private val context: android.content.Context,
    private val onState: (String) -> Unit,
    private val onDone: (ByteArray?) -> Unit,
    /** 自动停录：true = 2 秒静音自动停；false = 一直录到用户手动停。每次开录时读一次（设置可改） */
    private val autoStop: () -> Boolean = { true },
) {
    private val main = Handler(Looper.getMainLooper())
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    var recording = false
        private set

    fun start() {
        if (recording) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onState("缺少录音权限")
            return
        }
        // getMinBufferSize = 10240（8ch 实测）；再用 100ms 的字节数兜底 = 25600
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_MASK, AudioFormat.ENCODING_PCM_16BIT)
        val bufSize = maxOf(if (minBuf <= 0) 0 else minBuf * 2, FRAME_BYTES * 5)
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(CHANNEL_MASK)
            .build()
        val rec = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufSize)
                .build()
        } catch (t: Throwable) {
            Log.e(TAG, "AudioRecord 建不起来 bufSize=$bufSize", t)
            onState("录音初始化失败：${t.message}")
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            onState("录音初始化失败 state=${rec.state}")
            return
        }
        recorder = rec
        running = true
        recording = true
        rec.startRecording()
        val auto = autoStop()
        worker = Thread({ pump(rec, auto) }, "rec").also { it.start() }
    }

    /** 用户再次单击镜腿 → 请求停止；收尾在录音线程里做。 */
    fun stop() {
        running = false
    }

    private fun pump(rec: AudioRecord, autoStop: Boolean) {
        val data = ByteArrayOutputStream()
        val buf = ByteArray(FRAME_BYTES)
        var calibSum = 0.0
        var calibFrames = 0
        var threshold = Double.MAX_VALUE
        var voicedRun = 0
        var silenceFrames = 0
        var spoke = false
        var frames = 0
        var reason = "用户停止"
        // 关闭自动停录时上限放宽：用户说"一直录音不自动停"，
        // 但仍留一个防内存爆的兜底（shortcut: 10 分钟，需要更久再调）
        val maxMs = if (autoStop) MAX_MS else MAX_MS_MANUAL

        try {
            while (running) {
                var read = 0
                while (read < FRAME_BYTES) {
                    val n = rec.read(buf, read, FRAME_BYTES - read)
                    if (n <= 0) break
                    read += n
                }
                if (read < FRAME_BYTES) continue

                // 每 16 字节一帧 8ch，取 ch0(L)+ch1(R) 存成双声道
                for (i in 0 until FRAME_SAMPLES) {
                    val base = i * 16
                    data.write(buf[base].toInt()); data.write(buf[base + 1].toInt())
                    data.write(buf[base + 2].toInt()); data.write(buf[base + 3].toInt())
                }

                val db = frameDb(buf)
                frames++
                val ms = frames * FRAME_MS

                if (frames <= CALIB_FRAMES) {
                    calibSum += db
                    calibFrames++
                    main.post { onState("测噪底 ${ms}ms") }
                    continue
                }
                if (threshold == Double.MAX_VALUE) {
                    val floor = calibSum / calibFrames
                    threshold = floor + 12.0
                    Log.i(TAG, "noise floor=${"%.1f".format(floor)}dB threshold=${"%.1f".format(threshold)}dB")
                }

                if (db > threshold) {
                    voicedRun++
                    silenceFrames = 0
                    if (voicedRun >= SPEECH_RUN_FRAMES) spoke = true
                } else {
                    voicedRun = 0
                    if (spoke) silenceFrames++
                }

                main.post { onState(if (spoke) "录音中 ${ms / 1000.0}s" else "等说话 ${ms}ms") }

                if (spoke && autoStop && silenceFrames * FRAME_MS >= SILENCE_STOP_MS) {
                    reason = "静音 ${SILENCE_STOP_MS}ms 自动停"; break
                }
                if (ms >= maxMs) { reason = "到达 ${maxMs / 1000}s 上限"; break }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "录音线程异常", t)
            main.post { onState("录音异常：${t.message}") }
        } finally {
            recording = false
            try { rec.stop() } catch (_: Throwable) {}
            rec.release()
            recorder = null
        }

        if (!spoke) {
            main.post {
                onState("没检测到语音（${frames * FRAME_MS}ms）")
                onDone(null)
            }
            return
        }
        val pcm = data.toByteArray()
        val wav = wavHeader(pcm.size, 2) + pcm
        Log.i(TAG, "done: $reason, ${wav.size / 1024}KB")
        main.post {
            onState("录音结束 · $reason")
            onDone(wav)
        }
    }

    private fun frameDb(buf: ByteArray): Double {
        var sum = 0.0
        for (i in 0 until FRAME_SAMPLES) {
            val b = i * 16
            val s = ((buf[b].toInt() and 0xFF) or (buf[b + 1].toInt() shl 8)).toShort().toInt()
            sum += s.toDouble() * s
        }
        val rms = sqrt(sum / FRAME_SAMPLES)
        return 20 * log10(rms / 32768.0 + 1e-9)
    }

    /** 标准 44 字节 PCM WAV 头 */
    private fun wavHeader(dataLen: Int, channels: Int): ByteArray {
        val h = ByteArray(44)
        fun tag(off: Int, s: String) = s.forEachIndexed { i, c -> h[off + i] = c.code.toByte() }
        fun i32(off: Int, v: Int) {
            h[off] = v.toByte(); h[off + 1] = (v shr 8).toByte()
            h[off + 2] = (v shr 16).toByte(); h[off + 3] = (v shr 24).toByte()
        }
        fun i16(off: Int, v: Int) { h[off] = v.toByte(); h[off + 1] = (v shr 8).toByte() }
        tag(0, "RIFF"); i32(4, dataLen + 36); tag(8, "WAVE")
        tag(12, "fmt "); i32(16, 16); i16(20, 1); i16(22, channels)
        i32(24, SAMPLE_RATE); i32(28, SAMPLE_RATE * channels * 2); i16(32, channels * 2); i16(34, 16)
        tag(36, "data"); i32(40, dataLen)
        return h
    }

    companion object {
        private const val TAG = "Recorder"
        private const val SAMPLE_RATE = 16000
        private const val CHANNELS = 8
        private const val CHANNEL_MASK = 0x6000FC           // 8 通道（实测可用）
        private const val FRAME_MS = 20
        private const val FRAME_SAMPLES = SAMPLE_RATE / 50    // 20ms
        private const val FRAME_BYTES = FRAME_SAMPLES * CHANNELS * 2
        private const val CALIB_FRAMES = 10                 // 前 200ms 测环境噪音
        private const val SPEECH_RUN_FRAMES = 10            // 连续 200ms 有声才算开口
        private const val SILENCE_STOP_MS = 2000
        private const val MAX_MS = 60000                    // shortcut: 单段上限，需要长录音再调大
        private const val MAX_MS_MANUAL = 600000           // 关闭自动停录时的兜底上限（10 分钟）
    }
}
