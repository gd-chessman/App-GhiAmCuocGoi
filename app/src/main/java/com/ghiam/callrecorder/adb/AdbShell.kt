package com.ghiam.callrecorder.adb

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import androidx.annotation.WorkerThread
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.concurrent.thread

enum class AdbState {
    /** Chưa ghép nối lần nào */
    NEED_PAIRING,
    /** Đã ghép nối nhưng Gỡ lỗi không dây đang tắt và app chưa có quyền tự bật */
    DEBUG_OFF,
    CONNECTING,
    /** Đã ghép nối, có thể kết nối khi cần */
    READY,
}

/**
 * Quyền shell (uid 2000) cho app qua ADB không dây tích hợp — thay cho Shizuku.
 * Sau lần ghép nối đầu, app tự cấp WRITE_SECURE_SETTINGS cho mình để từ đó tự bật
 * Gỡ lỗi không dây và tự kết nối lại (kể cả sau khi khởi động lại máy).
 */
object AdbShell {
    private const val TAG = "AdbShell"
    private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"

    val state = MutableStateFlow(AdbState.NEED_PAIRING)
    private lateinit var appContext: Context
    private val lock = Any()

    private val prefs get() = appContext.getSharedPreferences("adb", Context.MODE_PRIVATE)
    var isPaired: Boolean
        get() = prefs.getBoolean("paired", false)
        private set(v) = prefs.edit().putBoolean("paired", v).apply()

    fun init(context: Context) {
        appContext = context.applicationContext
        state.value = if (isPaired) AdbState.READY else AdbState.NEED_PAIRING
    }

    fun canWriteSecureSettings() = appContext.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
        PackageManager.PERMISSION_GRANTED

    fun isWirelessDebugOn() = Settings.Global.getInt(appContext.contentResolver, ADB_WIFI_ENABLED, 0) == 1

    /** Cập nhật trạng thái và kết nối sẵn ở nền (gọi khi mở app / khi dịch vụ khởi động). */
    fun refreshAsync() {
        if (!isPaired) {
            state.value = AdbState.NEED_PAIRING
            return
        }
        thread(name = "adb-refresh") { ensureConnected() }
    }

    /** Đảm bảo đã kết nối tới adbd của máy. Chặn tới khi xong. */
    @WorkerThread
    fun ensureConnected(timeoutMs: Long = 10_000): Boolean = synchronized(lock) {
        val m = AdbManager.get(appContext)
        if (m.isConnected) {
            state.value = AdbState.READY
            return true
        }
        if (!isWirelessDebugOn()) {
            if (canWriteSecureSettings()) {
                runCatching { Settings.Global.putInt(appContext.contentResolver, ADB_WIFI_ENABLED, 1) }
                Thread.sleep(1500)
            } else {
                state.value = if (isPaired) AdbState.DEBUG_OFF else AdbState.NEED_PAIRING
                return false
            }
        }
        state.value = AdbState.CONNECTING
        return try {
            val ok = m.autoConnect(appContext, timeoutMs)
            Log.i(TAG, "autoConnect=$ok")
            if (ok) {
                isPaired = true
                state.value = AdbState.READY
                grantSelfPermissions()
            } else {
                state.value = if (isPaired) AdbState.DEBUG_OFF else AdbState.NEED_PAIRING
            }
            ok
        } catch (e: AdbPairingRequiredException) {
            Log.w(TAG, "pairing required")
            isPaired = false
            state.value = AdbState.NEED_PAIRING
            false
        } catch (e: Throwable) {
            Log.w(TAG, "connect failed: $e")
            state.value = if (isPaired) AdbState.DEBUG_OFF else AdbState.NEED_PAIRING
            false
        }
    }

    /** Ghép nối bằng mã 6 số hiển thị trong "Ghép nối thiết bị bằng mã ghép nối". */
    @WorkerThread
    fun pair(port: Int, code: String): Boolean {
        val ok = runCatching { AdbManager.get(appContext).pair("127.0.0.1", port, code.trim()) }
            .onFailure { Log.w(TAG, "pair failed: $it") }
            .getOrDefault(false)
        if (ok) {
            isPaired = true
            ensureConnected()
        }
        return ok
    }

    /** Mở một lệnh shell; đọc stdout qua inputStream, ghi stdin qua outputStream. */
    @WorkerThread
    fun open(command: String): AdbStream {
        check(ensureConnected()) { "Chưa kết nối được ADB không dây" }
        return AdbManager.get(appContext).openStream("shell:$command")
    }

    /** Chạy lệnh và trả về toàn bộ output. */
    @WorkerThread
    fun run(command: String): String = open(command).use { s ->
        s.openInputStream().bufferedReader().readText()
    }

    private fun grantSelfPermissions() {
        if (canWriteSecureSettings()) return
        runCatching {
            val out = AdbManager.get(appContext)
                .openStream("shell:pm grant ${appContext.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}")
                .use { it.openInputStream().bufferedReader().readText() }
            Log.i(TAG, "grant WRITE_SECURE_SETTINGS: ${out.ifBlank { "ok" }}")
        }.onFailure { Log.w(TAG, "grant failed: $it") }
    }
}
