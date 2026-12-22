package com.ghiam.callrecorder.data

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Recording(
    val file: File,
    val time: Long,
    /** "PHONE" cho cuộc gọi điện thoại, hoặc tên ứng dụng (Zalo, Messenger…) */
    val source: String,
    /** Số điện thoại / tên liên hệ / tên ứng dụng */
    val label: String,
    val durationMs: Long,
) {
    val isPhone get() = source == SOURCE_PHONE
}

const val SOURCE_PHONE = "PHONE"

/**
 * Bản ghi lưu thành file .m4a trong thư mục riêng của app.
 * Tên file: yyyyMMdd_HHmmss__<source>__<label>.m4a
 */
object RecordingRepo {
    private val fmt get() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private const val SEP = "__"

    fun dir(context: Context): File =
        File(context.getExternalFilesDir(null), "recordings").apply { mkdirs() }

    fun newFile(context: Context, source: String, label: String, time: Long): File =
        File(dir(context), "${fmt.format(Date(time))}$SEP${clean(source)}$SEP${clean(label)}.m4a")

    /** Đổi nhãn (vd. sau khi tra được số điện thoại từ nhật ký cuộc gọi). */
    fun relabel(file: File, label: String): File {
        val parts = file.nameWithoutExtension.split(SEP)
        if (parts.size < 2) return file
        val target = File(file.parentFile, "${parts[0]}$SEP${parts[1]}$SEP${clean(label)}.m4a")
        return if (file.renameTo(target)) target else file
    }

    fun list(context: Context): List<Recording> =
        dir(context).listFiles { f -> f.isFile && f.extension == "m4a" }
            .orEmpty()
            .mapNotNull { parse(it) }
            .sortedByDescending { it.time }

    private fun parse(f: File): Recording? {
        val parts = f.nameWithoutExtension.split(SEP)
        val time = runCatching { fmt.parse(parts[0])!!.time }.getOrNull() ?: f.lastModified()
        return Recording(
            file = f,
            time = time,
            source = parts.getOrNull(1) ?: "?",
            label = parts.getOrNull(2)?.replace('_', ' ') ?: f.nameWithoutExtension,
            durationMs = duration(f),
        )
    }

    fun duration(f: File): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            runCatching { r.release() }
        }
    }

    private fun clean(s: String): String =
        s.trim().replace(Regex("[^\\p{L}\\p{N}+.()-]+"), "_").take(60).ifEmpty { "unknown" }
}
