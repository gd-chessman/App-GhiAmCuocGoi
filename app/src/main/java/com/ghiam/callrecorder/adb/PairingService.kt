package com.ghiam.callrecorder.adb

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ghiam.callrecorder.App
import com.ghiam.callrecorder.R
import io.github.muntashirakon.adb.android.AdbMdns
import kotlin.concurrent.thread

/**
 * Hướng dẫn ghép nối ADB không dây ngay trong thông báo:
 *  1. Dò cổng ghép nối (mDNS) khi người dùng mở "Ghép nối thiết bị bằng mã ghép nối".
 *  2. Hiện ô nhập mã 6 số trong thông báo -> ghép nối -> kết nối.
 */
class PairingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var mdns: AdbMdns? = null
    @Volatile private var pairingPort = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()
            ACTION_REPLY -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString()
                if (code.isNullOrBlank()) notifyWaitingCode("Chưa nhập mã")
                else doPair(code)
            }
            ACTION_CANCEL -> finish()
        }
        return START_NOT_STICKY
    }

    private fun start() {
        val n = baseBuilder()
            .setContentTitle("Ghép nối ghi âm cuộc gọi")
            .setContentText("Mở \"Ghép nối thiết bị bằng mã ghép nối\" trong Gỡ lỗi không dây")
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        runCatching { ServiceCompat.startForeground(this, NOTIF_ID, n, type) }
            .onFailure { Log.e(TAG, "startForeground", it); stopSelf(); return }

        mdns?.stop()
        mdns = AdbMdns(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { _, port ->
            if (port > 0 && port != pairingPort) {
                pairingPort = port
                Log.i(TAG, "pairing port=$port")
                handler.post { notifyWaitingCode(null) }
            }
        }.also { it.start() }
        // Tự tắt sau 5 phút
        handler.postDelayed({ finish() }, 5 * 60_000L)
    }

    private fun notifyWaitingCode(error: String?) {
        val reply = PendingIntent.getService(
            this, 10, Intent(this, PairingService::class.java).setAction(ACTION_REPLY),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val input = RemoteInput.Builder(KEY_CODE).setLabel("Mã ghép nối 6 số").build()
        val action = NotificationCompat.Action.Builder(0, "Nhập mã", reply)
            .addRemoteInput(input).setAllowGeneratedReplies(false).build()
        val n = baseBuilder()
            .setContentTitle(error ?: "Đã tìm thấy dịch vụ ghép nối")
            .setContentText("Bấm \"Nhập mã\" và gõ mã 6 số đang hiển thị")
            .addAction(action)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)
    }

    private fun doPair(code: String) {
        val port = pairingPort
        if (port <= 0) {
            notifyWaitingCode("Chưa thấy cổng ghép nối – hãy mở lại hộp thoại mã")
            return
        }
        getSystemService(NotificationManager::class.java).notify(
            NOTIF_ID, baseBuilder().setContentTitle("Đang ghép nối…").setProgress(0, 0, true).build(),
        )
        thread(name = "adb-pair") {
            val ok = AdbShell.pair(port, code)
            handler.post {
                if (ok) {
                    val done = NotificationCompat.Builder(this, App.CH_ALERT)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle("Ghép nối thành công ✓")
                        .setContentText("App đã có thể ghi âm cuộc gọi. Bạn có thể quay lại app.")
                        .setAutoCancel(true)
                        .build()
                    getSystemService(NotificationManager::class.java).notify(DONE_ID, done)
                    finish()
                } else {
                    notifyWaitingCode("Sai mã hoặc hết hạn – thử lại")
                }
            }
        }
    }

    private fun baseBuilder() = NotificationCompat.Builder(this, App.CH_ALERT)
        .setSmallIcon(R.drawable.ic_notification)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .addAction(
            0, "Huỷ",
            PendingIntent.getService(
                this, 11, Intent(this, PairingService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    private fun finish() {
        mdns?.stop(); mdns = null
        handler.removeCallbacksAndMessages(null)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        mdns?.stop()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PairingService"
        private const val NOTIF_ID = 2001
        private const val DONE_ID = 2002
        private const val ACTION_START = "start"
        private const val ACTION_REPLY = "reply"
        private const val ACTION_CANCEL = "cancel"
        private const val KEY_CODE = "code"

        /** Bắt đầu dò ghép nối và mở trang Gỡ lỗi không dây. */
        fun begin(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, PairingService::class.java).setAction(ACTION_START),
            )
            openWirelessDebugging(context)
        }

        fun openWirelessDebugging(context: Context) {
            val args = android.os.Bundle().apply { putString(":settings:fragment_args_key", "toggle_adb_wireless") }
            val i = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
                .putExtra(":settings:show_fragment_args", args)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(i) }
                .onFailure {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
        }
    }
}
