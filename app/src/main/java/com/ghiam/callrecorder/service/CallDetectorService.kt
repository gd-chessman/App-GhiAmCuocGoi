package com.ghiam.callrecorder.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ghiam.callrecorder.App
import com.ghiam.callrecorder.R
import com.ghiam.callrecorder.data.SOURCE_PHONE
import com.ghiam.callrecorder.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Dịch vụ trợ năng (Accessibility):
 *  - Cho phép app ghi âm micro trong lúc đang có cuộc gọi (Android 10+ chỉ cho
 *    dịch vụ trợ năng / app hệ thống ghi âm đồng thời với cuộc gọi).
 *  - Theo dõi chế độ âm thanh (AudioManager.mode) để biết khi nào có cuộc gọi:
 *      MODE_IN_CALL          -> cuộc gọi điện thoại
 *      MODE_IN_COMMUNICATION -> cuộc gọi qua ứng dụng (Zalo, Messenger, WhatsApp…)
 *  - Ghi nhận ứng dụng đang ở foreground để biết cuộc gọi VoIP đến từ app nào.
 */
class CallDetectorService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager
    private lateinit var settings: Settings
    private lateinit var ignored: Set<String>

    private var lastForegroundPkg: String? = null
    private var lastCallAppPkg: String? = null
    private var lastCallAppSeenAt = 0L

    private lateinit var overlay: RecordOverlay
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var inCall = false
    private var idleSince = 0L

    private val poll = object : Runnable {
        override fun run() {
            checkAudioMode()
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onServiceConnected() {
        audio = getSystemService(AudioManager::class.java)
        settings = Settings(this)
        ignored = CallApps.ignoredPackages(this)
        overlay = RecordOverlay(this, ::onOverlayClick)
        RecorderState.detectorConnected.value = true
        // Kết nối sẵn ADB không dây (tự bật lại sau khi khởi động máy)
        com.ghiam.callrecorder.adb.AdbShell.refreshAsync()
        // Cập nhật nút nổi theo trạng thái ghi
        scope.launch {
            RecorderState.status.collectLatest { st ->
                if (st is RecorderStatus.Recording) {
                    while (true) {
                        overlay.update(true, System.currentTimeMillis() - st.startedAt)
                        delay(1000)
                    }
                } else {
                    overlay.update(false, null)
                }
            }
        }
        handler.post(poll)
        Log.i(TAG, "Detector connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in ignored) return
        lastForegroundPkg = pkg
        if (CallApps.isKnown(pkg)) {
            lastCallAppPkg = pkg
            lastCallAppSeenAt = SystemClock.elapsedRealtime()
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        scope.cancel()
        if (::overlay.isInitialized) overlay.hide()
        RecorderState.detectorConnected.value = false
        RecorderState.call.value = null
        if (isRecording()) RecordingService.stop(this)
        super.onDestroy()
    }

    private fun checkAudioMode() {
        val mode = audio.mode
        val callActive = mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == MODE_CALL_REDIRECT || mode == MODE_COMMUNICATION_REDIRECT

        val now = SystemClock.elapsedRealtime()
        if (callActive) {
            idleSince = 0L
            if (!inCall) {
                inCall = true
                onCallStarted(mode)
            }
        } else if (inCall) {
            // Một số app chuyển mode qua lại trong chốc lát -> chờ một chút mới coi là kết thúc
            if (idleSince == 0L) idleSince = now
            if (now - idleSince >= END_DEBOUNCE_MS) {
                inCall = false
                idleSince = 0L
                onCallEnded()
            }
        }
    }

    private fun onCallStarted(mode: Int) {
        // MODE_IN_COMMUNICATION luôn là VoIP. Không dựa vào TelephonyManager vì các app
        // như Messenger đăng ký ConnectionService khiến callState cũng báo OFFHOOK.
        val isPhone = (mode == AudioManager.MODE_IN_CALL || mode == MODE_CALL_REDIRECT) &&
            isCellularCallActive() != false
        Log.i(TAG, "Call started: mode=$mode phone=$isPhone fg=$lastForegroundPkg callApp=$lastCallAppPkg")

        val call = if (isPhone) {
            CallInfo(isPhone = true, source = SOURCE_PHONE, label = "Cuộc gọi")
        } else {
            val name = pickVoipPackage()?.let { CallApps.displayName(this, it) } ?: "Ứng dụng"
            CallInfo(isPhone = false, source = name, label = name)
        }
        RecorderState.call.value = call

        if (!settings.enabled) return
        if (isPhone && !settings.recordPhoneCalls) return
        if (!isPhone && !settings.recordAppCalls) return

        if (settings.manualMode) {
            showCallNotification(call)
        } else {
            RecordingService.start(this, call)
        }
        if (settings.showOverlay) overlay.show(recording = isRecording())
    }

    private fun onCallEnded() {
        Log.i(TAG, "Call ended")
        RecorderState.call.value = null
        overlay.hide()
        getSystemService(NotificationManager::class.java).cancel(CALL_NOTIF_ID)
        if (isRecording()) RecordingService.stop(this)
    }

    /** Bấm nút nổi: đang ghi thì dừng, chưa ghi thì bắt đầu. Kết thúc cuộc gọi sẽ tự dừng. */
    private fun onOverlayClick() {
        if (isRecording()) {
            RecordingService.stop(this)
        } else {
            RecorderState.call.value?.let { RecordingService.start(this, it) }
        }
    }

    private fun isRecording() = RecorderState.status.value is RecorderStatus.Recording

    private fun showCallNotification(call: CallInfo) {
        val recordIntent = PendingIntent.getForegroundService(
            this, 2, RecordingService.startIntent(this, call),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, App.CH_ALERT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Đang có cuộc gọi${if (call.isPhone) "" else " ${call.source}"}")
            .setContentText("Bấm \"Ghi âm\" để bắt đầu. Tự dừng khi kết thúc cuộc gọi.")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(recordIntent)
            .addAction(0, "Ghi âm", recordIntent)
            .build()
        runCatching { getSystemService(NotificationManager::class.java).notify(CALL_NOTIF_ID, n) }
    }

    /** Ưu tiên app gọi điện đã biết vừa mở gần đây, nếu không thì lấy app foreground. */
    private fun pickVoipPackage(): String? {
        val recent = SystemClock.elapsedRealtime() - lastCallAppSeenAt < CALL_APP_RECENT_MS
        return if (recent && lastCallAppPkg != null) lastCallAppPkg else lastForegroundPkg
    }

    /** null nếu không có quyền đọc trạng thái điện thoại. */
    @Suppress("DEPRECATION")
    private fun isCellularCallActive(): Boolean? {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) return null
        return runCatching {
            getSystemService(TelephonyManager::class.java).callState == TelephonyManager.CALL_STATE_OFFHOOK
        }.getOrNull()
    }

    companion object {
        const val CALL_NOTIF_ID = 1003
        private const val TAG = "CallDetector"
        private const val POLL_MS = 1000L
        private const val END_DEBOUNCE_MS = 2500L
        private const val CALL_APP_RECENT_MS = 10 * 60 * 1000L
        private const val MODE_CALL_REDIRECT = 5          // AudioManager.MODE_CALL_REDIRECT (API 33)
        private const val MODE_COMMUNICATION_REDIRECT = 6 // AudioManager.MODE_COMMUNICATION_REDIRECT (API 33)
    }
}
