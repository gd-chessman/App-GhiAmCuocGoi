package com.ghiam.callrecorder.data

import android.content.Context
import android.media.MediaRecorder

/** Cài đặt người dùng, lưu trong SharedPreferences. */
class Settings(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Công tắc chính: tắt thì không ghi gì cả. */
    var enabled: Boolean
        get() = sp.getBoolean("enabled", true)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    /** true = thủ công (bấm nút để ghi), false = tự động ghi mọi cuộc gọi. */
    var manualMode: Boolean
        get() = sp.getBoolean("manual_mode", true)
        set(v) = sp.edit().putBoolean("manual_mode", v).apply()

    /** Hiện nút ghi nổi trên màn hình khi đang gọi. */
    var showOverlay: Boolean
        get() = sp.getBoolean("show_overlay", true)
        set(v) = sp.edit().putBoolean("show_overlay", v).apply()

    var recordPhoneCalls: Boolean
        get() = sp.getBoolean("record_phone", true)
        set(v) = sp.edit().putBoolean("record_phone", v).apply()

    var recordAppCalls: Boolean
        get() = sp.getBoolean("record_app", true)
        set(v) = sp.edit().putBoolean("record_app", v).apply()

    /** [AUDIO_SOURCE_AUTO] hoặc một hằng MediaRecorder.AudioSource. */
    var audioSource: Int
        get() = sp.getInt("audio_source", AUDIO_SOURCE_AUTO)
        set(v) = sp.edit().putInt("audio_source", v).apply()

    var autoSpeaker: Boolean
        get() = sp.getBoolean("auto_speaker", false)
        set(v) = sp.edit().putBoolean("auto_speaker", v).apply()

    /** Bản ghi ngắn hơn số giây này sẽ bị xoá. */
    var minDurationSec: Int
        get() = sp.getInt("min_duration", 3)
        set(v) = sp.edit().putInt("min_duration", v).apply()

    companion object {
        const val AUDIO_SOURCE_AUTO = -1

        /** Thứ tự thử khi để "Tự động". */
        val AUTO_ORDER = listOf(
            MediaRecorder.AudioSource.VOICE_CALL,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )

        val SOURCE_OPTIONS = listOf(
            AUDIO_SOURCE_AUTO to "Tự động (thử lần lượt)",
            MediaRecorder.AudioSource.VOICE_CALL to "VOICE_CALL – cả hai bên (thường bị chặn)",
            MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION",
            MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION (khuyên dùng)",
            MediaRecorder.AudioSource.MIC to "MIC – micro thường",
        )

        fun sourceName(src: Int): String = when (src) {
            MediaRecorder.AudioSource.VOICE_CALL -> "VOICE_CALL"
            MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
            MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE_RECOGNITION"
            MediaRecorder.AudioSource.MIC -> "MIC"
            else -> "SRC_$src"
        }
    }
}
