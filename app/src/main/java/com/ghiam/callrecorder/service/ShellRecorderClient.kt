package com.ghiam.callrecorder.service

import android.content.Context
import android.util.Log
import com.ghiam.callrecorder.adb.AdbShell
import io.github.muntashirakon.adb.AdbStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Khởi chạy [com.ghiam.callrecorder.shell.ShellRecorder] dưới quyền shell qua ADB không dây tích hợp.
 * Gọi từ luồng nền (start/stop đều chặn chờ).
 */
class ShellRecorderClient private constructor(
    private val stream: AdbStream,
    private val lines: java.util.concurrent.LinkedBlockingQueue<String>,
    private val out: File,
    val sourceName: String,
) {
    /** Gửi lệnh dừng và chờ bộ ghi ghi xong file. Trả về true nếu kết thúc bình thường. */
    fun stop(): Boolean {
        val sent = runCatching {
            stream.openOutputStream().apply { write("stop\n".toByteArray()); flush() }
        }.isSuccess
        // Dự phòng: file cờ dừng
        if (!sent) runCatching { File(out.path + ".stop").createNewFile() }
        val deadline = System.currentTimeMillis() + 10_000
        var done = false
        while (System.currentTimeMillis() < deadline) {
            val l = lines.poll(200, TimeUnit.MILLISECONDS) ?: continue
            if (l.startsWith("DONE") || l == "EXIT") { done = true; break }
        }
        runCatching { stream.close() }
        return done
    }

    companion object {
        private const val TAG = "ShellRecorderClient"
        private const val MAIN = "com.ghiam.callrecorder.shell.ShellRecorder"

        /**
         * Bắt đầu ghi vào [out]. Trả về client khi bộ ghi báo STARTED,
         * hoặc ném lỗi (kèm thông điệp từ bộ ghi) nếu thất bại.
         */
        fun start(context: Context, out: File, sources: List<Int>): ShellRecorderClient {
            val apk = context.applicationInfo.sourceDir
            val cmd = "CLASSPATH='$apk' app_process / $MAIN '${out.absolutePath}' ${sources.joinToString(" ")}"
            val stream = AdbShell.open("$cmd 2>&1")

            // Đọc stdout tới khi STARTED / ERROR
            val lines = java.util.concurrent.LinkedBlockingQueue<String>()
            thread(isDaemon = true, name = "shell-rec-out") {
                runCatching {
                    stream.openInputStream().bufferedReader().forEachLine {
                        Log.i(TAG, "rec: $it")
                        lines.put(it.trim())
                    }
                }
                lines.put("EXIT")
            }

            val deadline = System.currentTimeMillis() + 8000
            while (System.currentTimeMillis() < deadline) {
                val line = lines.poll(200, TimeUnit.MILLISECONDS) ?: continue
                when {
                    line.startsWith("STARTED") ->
                        return ShellRecorderClient(stream, lines, out, line.removePrefix("STARTED").trim())
                    line.startsWith("ERROR") || line == "EXIT" -> {
                        runCatching { stream.close() }
                        throw IllegalStateException(line.removePrefix("ERROR").trim().ifEmpty { "Bộ ghi đã thoát" })
                    }
                }
            }
            runCatching { stream.close() }
            throw IllegalStateException("Bộ ghi không phản hồi")
        }
    }
}
