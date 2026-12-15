package com.youthimpacthub.lingjindu.mobile

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream

/**
 * 长按期间一直录，松手才停（不做 VAD）。16k / 16bit / 单声道，直接出 wav 字节。
 * 手机自采只有一个麦克风，所以没有眼镜那套 ch0/ch1 选择问题。
 */
class WavRecorder {

    private var rec: AudioRecord? = null
    private var thread: Thread? = null
    private val pcm = ByteArrayOutputStream()

    @Volatile
    private var running = false
    /** 本次录音是否还在（从 start 到 stop 之间）；到 5 分钟上限线程自己退但数据仍可取 */
    private var active = false

    private val rate = 16000

    @SuppressLint("MissingPermission")   // 调用方在开始前已确认 RECORD_AUDIO
    fun start() {
        if (active) return
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val bufSize = if (minBuf > 0) minBuf.coerceAtLeast(rate / 5 * 2) else rate / 5 * 2
        val r = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, bufSize)
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            return
        }
        pcm.reset()
        rec = r
        active = true
        running = true
        r.startRecording()
        thread = Thread {
            val buf = ByteArray(bufSize)
            var total = 0
            // 单次录音最多 5 分钟（16k 单声道 16bit → 32KB/s × 300s = 9.6MB）
            while (running && total < MAX_BYTES) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) {
                    synchronized(pcm) { pcm.write(buf, 0, n) }
                    total += n
                }
            }
            running = false
        }.also { it.start() }
    }

    /** 停录并返回 wav；没录到东西返回 null。 */
    fun stop(): ByteArray? {
        if (!active) return null
        active = false
        running = false
        thread?.join(500)
        thread = null
        val r = rec
        rec = null
        if (r != null) {
            try {
                r.stop()
            } catch (_: Throwable) {
            }
            r.release()
        }
        val data = synchronized(pcm) { pcm.toByteArray() }
        if (data.size < rate / 2) return null      // 不足 0.25 秒当误触
        return wrapWav(data)
    }

    companion object {
        private const val MAX_BYTES = 16000 * 2 * 300    // 5 分钟上限
    }

    private fun wrapWav(pcmData: ByteArray): ByteArray {
        val header = ByteArray(44)
        fun putInt(off: Int, v: Int) {
            header[off] = (v and 0xFF).toByte()
            header[off + 1] = ((v shr 8) and 0xFF).toByte()
            header[off + 2] = ((v shr 16) and 0xFF).toByte()
            header[off + 3] = ((v shr 24) and 0xFF).toByte()
        }
        fun putShort(off: Int, v: Int) {
            header[off] = (v and 0xFF).toByte()
            header[off + 1] = ((v shr 8) and 0xFF).toByte()
        }
        "RIFF".toByteArray().copyInto(header, 0)
        putInt(4, 36 + pcmData.size)
        "WAVE".toByteArray().copyInto(header, 8)
        "fmt ".toByteArray().copyInto(header, 12)
        putInt(16, 16)
        putShort(20, 1)                 // PCM
        putShort(22, 1)                 // 单声道
        putInt(24, rate)
        putInt(28, rate * 2)            // byte rate
        putShort(32, 2)                 // block align
        putShort(34, 16)
        "data".toByteArray().copyInto(header, 36)
        putInt(40, pcmData.size)
        return header + pcmData
    }
}
