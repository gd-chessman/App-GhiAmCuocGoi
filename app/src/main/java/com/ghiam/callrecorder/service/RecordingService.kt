package com.ghiam.callrecorder.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.provider.CallLog
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ghiam.callrecorder.App
import com.ghiam.callrecorder.R
import com.ghiam.callrecorder.data.RecordingRepo
import com.ghiam.callrecorder.data.Settings
import com.ghiam.callrecorder.ui.MainActivity
import java.io.File
import kotlin.concurrent.thread

/** Foreground service thực hiện ghi âm bằng MediaRecorder (AAC/M4A). */
class RecordingService : Service() {

    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var isPhone = false
    private var startedAt = 0L
    private var speakerChanged = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> if (recorder == null) {
                begin(
                    source = intent.getStringExtra(EXTRA_SOURCE) ?: "?",
                    label = intent.getStringExtra(EXTRA_LABEL) ?: "",
                    phone = intent.getBooleanExtra(EXTRA_PHONE, false),
                )
            }
            ACTION_STOP -> finish()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(source: String, label: String, phone: Boolean) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            alert("Chưa cấp quyền ghi âm", "Mở ứng dụng để cấp quyền Micro.")
            stopSelf(); return
        }

        if (!goForeground(label, "Đang chuẩn bị…")) {
            alert("Không thể ghi âm", "Hệ thống không cho phép chạy ghi âm nền.")
            stopSelf(); return
        }

        val settings = Settings(this)
        isPhone = phone
        // Đã bắt đầu ghi -> bỏ thông báo "Đang có cuộc gọi"
        getSystemService(NotificationManager::class.java).cancel(CallDetectorService.CALL_NOTIF_ID)
        startedAt = System.currentTimeMillis()

        if (settings.autoSpeaker) enableSpeaker()

        val sources = if (settings.audioSource == Settings.AUDIO_SOURCE_AUTO) Settings.AUTO_ORDER
        else listOf(settings.audioSource, MediaRecorder.AudioSource.MIC).distinct()

        for (src in sources) {
            val f = RecordingRepo.newFile(this, source, label, startedAt)
            val r = createRecorder()
            try {
                r.setAudioSource(src)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioChannels(1)
                r.setAudioSamplingRate(44100)
                r.setAudioEncodingBitRate(96_000)
                r.setOutputFile(f.absolutePath)
                r.prepare()
                r.start()
                recorder = r
                file = f
                val srcName = Settings.sourceName(src)
                Log.i(TAG, "Recording with $srcName -> ${f.name}")
                RecorderState.status.value = RecorderStatus.Recording(label, startedAt, srcName)
                goForeground(label, "Nguồn âm: $srcName")
                return
            } catch (e: Exception) {
                Log.w(TAG, "Source ${Settings.sourceName(src)} failed: $e")
                runCatching { r.release() }
                f.delete()
            }
        }

        alert("Không thể ghi âm", "Không nguồn âm thanh nào khả dụng trên máy này.")
        cleanupAndStop()
    }

    private fun finish() {
        val r = recorder
        val f = file
        recorder = null
        file = null
        if (r != null) {
            val ok = runCatching { r.stop() }.isSuccess
            runCatching { r.release() }
            if (f != null) {
                if (!ok) f.delete()
                else postProcess(f)
            }
        }
        cleanupAndStop()
    }

    /** Xoá bản ghi quá ngắn, gắn số điện thoại / tên liên hệ cho cuộc gọi điện thoại. */
    private fun postProcess(f: File) {
        val minMs = Settings(this).minDurationSec * 1000L
        val phone = isPhone
        val start = startedAt
        val appCtx = applicationContext
        thread(name = "rec-post") {
            if (RecordingRepo.duration(f) < minMs) {
                f.delete()
            } else if (phone) {
                Thread.sleep(1500) // đợi hệ thống ghi nhật ký cuộc gọi
                lookupCallLog(appCtx, start)?.let { RecordingRepo.relabel(f, it) }
            }
            RecorderState.notifyChanged()
        }
    }

    private fun cleanupAndStop() {
        if (speakerChanged) disableSpeaker()
        RecorderState.status.value = RecorderStatus.Idle
        RecorderState.notifyChanged()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (recorder != null) finish()
        super.onDestroy()
    }

    // ---------- Loa ngoài (giúp micro thu được giọng bên kia) ----------

    @Suppress("DEPRECATION")
    private fun enableSpeaker() {
        val am = getSystemService(AudioManager::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                am.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { speakerChanged = am.setCommunicationDevice(it) }
            } else {
                am.isSpeakerphoneOn = true
                speakerChanged = true
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun disableSpeaker() {
        val am = getSystemService(AudioManager::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice() else am.isSpeakerphoneOn = false
        }
        speakerChanged = false
    }

    // ---------- Notification ----------

    private fun goForeground(title: String, text: String): Boolean {
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = NotificationCompat.Builder(this, App.CH_RECORDING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Đang ghi âm: $title")
            .setContentText(text)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setWhen(if (startedAt > 0) startedAt else System.currentTimeMillis())
            .setContentIntent(openIntent)
            .addAction(0, "Dừng ghi", stopIntent)
            .build()
        return try {
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, NOTIF_ID, n, type)
            true
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
            false
        }
    }

    private fun alert(title: String, text: String) {
        val n = NotificationCompat.Builder(this, App.CH_ALERT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .build()
        runCatching { getSystemService(NotificationManager::class.java).notify(ALERT_ID, n) }
    }

    @Suppress("DEPRECATION")
    private fun createRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()

    companion object {
        private const val TAG = "RecordingService"
        private const val NOTIF_ID = 1001
        private const val ALERT_ID = 1002
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val EXTRA_SOURCE = "source"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_PHONE = "phone"

        fun startIntent(context: Context, call: CallInfo): Intent =
            Intent(context, RecordingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_SOURCE, call.source)
                .putExtra(EXTRA_LABEL, call.label)
                .putExtra(EXTRA_PHONE, call.isPhone)

        fun start(context: Context, call: CallInfo) {
            val i = startIntent(context, call)
            runCatching { ContextCompat.startForegroundService(context, i) }
                .onFailure { Log.e(TAG, "Cannot start service", it) }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
            }
        }

        /** Lấy "Tên (số)" hoặc "số" của cuộc gọi gần nhất bắt đầu quanh thời điểm ghi. */
        fun lookupCallLog(context: Context, startedAt: Long): String? {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG)
                != PackageManager.PERMISSION_GRANTED
            ) return null
            return runCatching {
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE),
                    "${CallLog.Calls.DATE} >= ?",
                    arrayOf((startedAt - 5 * 60_000).toString()),
                    "${CallLog.Calls.DATE} DESC",
                )?.use { c ->
                    if (!c.moveToFirst()) return@use null
                    val number = c.getString(0).orEmpty()
                    val name = c.getString(1)
                    when {
                        !name.isNullOrBlank() && number.isNotBlank() -> "$name ($number)"
                        number.isNotBlank() -> number
                        else -> name
                    }
                }
            }.getOrNull()
        }
    }
}
