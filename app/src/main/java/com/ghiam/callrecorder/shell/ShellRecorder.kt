package com.ghiam.callrecorder.shell

import android.annotation.SuppressLint
import android.app.Application
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Build
import android.os.Looper
import java.io.File
import kotlin.concurrent.thread

/**
 * Bộ ghi âm chạy NGOÀI app, dưới quyền shell (uid 2000), được khởi chạy bằng:
 *
 *   CLASSPATH=<base.apk> app_process / com.ghiam.callrecorder.shell.ShellRecorder <file.m4a> <source...>
 *
 * (qua Shizuku hoặc `adb shell`). Shell có CAPTURE_AUDIO_OUTPUT nên không bị
 * Android 13+ tắt tiếng khi đang có cuộc gọi, khác với app thường.
 *
 * Dừng ghi: gửi "stop" (hoặc đóng) stdin, hoặc tạo file "<file.m4a>.stop".
 * In ra stdout: "STARTED <source>" khi bắt đầu, "DONE <ms>" khi xong, "ERROR <msg>" khi lỗi.
 */
object ShellRecorder {
    private const val SHELL_PACKAGE = "com.android.shell"
    private const val SHELL_UID = 2000
    private const val SAMPLE_RATE = 48000
    private const val BIT_RATE = 96_000
    private const val MAX_DURATION_MS = 4 * 60 * 60 * 1000L

    @Volatile private var stopRequested = false

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            println("ERROR usage: <out.m4a> [source...]")
            return
        }
        val out = File(args[0])
        val sources = args.drop(1).mapNotNull { sourceOf(it) }
            .ifEmpty { listOf(MediaRecorder.AudioSource.VOICE_PERFORMANCE, MediaRecorder.AudioSource.MIC) }

        try {
            Workarounds.apply()
        } catch (e: Throwable) {
            println("ERROR workarounds: $e")
            return
        }

        // Dừng khi stdin nhận "stop" hoặc bị đóng
        thread(isDaemon = true, name = "stdin") {
            try {
                val reader = System.`in`.bufferedReader()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.trim() == "stop") break
                }
            } catch (_: Throwable) {
            }
            stopRequested = true
        }

        val record = sources.firstNotNullOfOrNull { src ->
            runCatching { createAudioRecord(src) }
                .onFailure { System.err.println("source ${sourceName(src)} failed: $it") }
                .getOrNull()?.let { src to it }
        }
        if (record == null) {
            println("ERROR no audio source available")
            return
        }
        val (src, audioRecord) = record
        try {
            encode(audioRecord, out, src)
        } catch (e: Throwable) {
            println("ERROR ${e.javaClass.simpleName}: ${e.message}")
            e.printStackTrace()
        } finally {
            runCatching { audioRecord.release() }
        }
        System.out.flush()
        System.exit(0)
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(source: Int): AudioRecord {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val builder = AudioRecord.Builder()
            .setAudioSource(source)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf * 8)
        if (Build.VERSION.SDK_INT >= 31) builder.setContext(FakeContext.get())
        val r = builder.build()
        check(r.state == AudioRecord.STATE_INITIALIZED) { "not initialized" }
        return r
    }

    private fun encode(audioRecord: AudioRecord, out: File, source: Int) {
        val stopFile = File(out.path + ".stop")
        stopFile.delete()
        out.parentFile?.mkdirs()

        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var muxerStarted = false
        val info = MediaCodec.BufferInfo()
        val pcm = ByteArray(4096)
        var totalSamples = 0L
        var inputDone = false
        var lastStopCheck = 0L

        codec.start()
        audioRecord.startRecording()
        println("STARTED ${sourceName(source)}")
        System.out.flush()

        fun drain(timeoutUs: Long): Boolean {
            while (true) {
                val idx = codec.dequeueOutputBuffer(info, timeoutUs)
                when {
                    idx == MediaCodec.INFO_TRY_AGAIN_LATER -> return false
                    idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    idx >= 0 -> {
                        val buf = codec.getOutputBuffer(idx)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && muxerStarted) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(idx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
                    }
                }
            }
        }

        while (!inputDone) {
            val now = System.currentTimeMillis()
            if (now - lastStopCheck > 500) {
                lastStopCheck = now
                if (stopFile.exists()) stopRequested = true
            }
            val durationMs = totalSamples * 1000 / SAMPLE_RATE
            val stopping = stopRequested || durationMs > MAX_DURATION_MS

            val n = if (stopping) 0 else audioRecord.read(pcm, 0, pcm.size)
            if (n < 0) throw IllegalStateException("AudioRecord.read=$n")

            val inIdx = codec.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                val inBuf = codec.getInputBuffer(inIdx)!!
                inBuf.clear()
                inBuf.put(pcm, 0, n)
                val ptsUs = totalSamples * 1_000_000 / SAMPLE_RATE
                totalSamples += n / 2
                if (stopping) {
                    codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    codec.queueInputBuffer(inIdx, 0, n, ptsUs, 0)
                }
            }
            drain(0)
        }
        runCatching { audioRecord.stop() }
        while (!drain(10_000)) { /* chờ EOS */ }
        codec.stop(); codec.release()
        if (muxerStarted) muxer.stop()
        muxer.release()
        stopFile.delete()
        println("DONE ${totalSamples * 1000 / SAMPLE_RATE}")
    }

    private fun sourceOf(name: String): Int? = when (name.lowercase()) {
        "mic" -> MediaRecorder.AudioSource.MIC
        "voice_performance", "voice-performance" -> MediaRecorder.AudioSource.VOICE_PERFORMANCE
        "voice_recognition" -> MediaRecorder.AudioSource.VOICE_RECOGNITION
        "voice_communication" -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
        "camcorder" -> MediaRecorder.AudioSource.CAMCORDER
        "unprocessed" -> MediaRecorder.AudioSource.UNPROCESSED
        "voice_call" -> MediaRecorder.AudioSource.VOICE_CALL
        else -> name.toIntOrNull()
    }

    fun sourceName(src: Int) = when (src) {
        MediaRecorder.AudioSource.MIC -> "MIC"
        MediaRecorder.AudioSource.VOICE_PERFORMANCE -> "VOICE_PERFORMANCE"
        MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE_RECOGNITION"
        MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
        MediaRecorder.AudioSource.CAMCORDER -> "CAMCORDER"
        MediaRecorder.AudioSource.UNPROCESSED -> "UNPROCESSED"
        MediaRecorder.AudioSource.VOICE_CALL -> "VOICE_CALL"
        else -> "SRC_$src"
    }
}

/**
 * Dựng môi trường tối thiểu để dùng API Android từ app_process (không có Application thật).
 * Kỹ thuật tương tự scrcpy (Apache-2.0).
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi")
internal object Workarounds {
    private val atClass: Class<*> = Class.forName("android.app.ActivityThread")
    lateinit var activityThread: Any; private set

    fun apply() {
        @Suppress("DEPRECATION")
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
        val ctor = atClass.getDeclaredConstructor().apply { isAccessible = true }
        activityThread = ctor.newInstance()
        atClass.getDeclaredField("sCurrentActivityThread").apply { isAccessible = true }.set(null, activityThread)
        atClass.getDeclaredField("mSystemThread").apply { isAccessible = true }.setBoolean(activityThread, true)
        fillAppInfo()
        fillAppContext()
    }

    fun systemContext(): Context =
        atClass.getDeclaredMethod("getSystemContext").apply { isAccessible = true }.invoke(activityThread) as Context

    private fun fillAppInfo() = runCatching {
        val bindClass = Class.forName("android.app.ActivityThread\$AppBindData")
        val bind = bindClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val ai = ApplicationInfo().apply { packageName = "com.android.shell" }
        bindClass.getDeclaredField("appInfo").apply { isAccessible = true }.set(bind, ai)
        atClass.getDeclaredField("mBoundApplication").apply { isAccessible = true }.set(activityThread, bind)
    }

    private fun fillAppContext() = runCatching {
        val app = Application()
        ContextWrapper::class.java.getDeclaredField("mBase").apply { isAccessible = true }.set(app, FakeContext.get())
        atClass.getDeclaredField("mInitialApplication").apply { isAccessible = true }.set(activityThread, app)
    }
}

/** Context giả mang danh com.android.shell để AudioRecord kiểm tra quyền theo uid shell. */
internal class FakeContext private constructor() : ContextWrapper(Workarounds.systemContext()) {
    override fun getPackageName() = "com.android.shell"
    override fun getOpPackageName() = "com.android.shell"
    override fun getAttributionSource(): AttributionSource =
        AttributionSource.Builder(2000).setPackageName("com.android.shell").build()
    override fun getDeviceId() = 0
    override fun getApplicationContext(): Context = this

    companion object {
        private var instance: FakeContext? = null
        fun get(): FakeContext = instance ?: FakeContext().also { instance = it }
    }
}
