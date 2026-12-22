package com.ghiam.callrecorder.ui

import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import java.io.File

/** Trình phát đơn giản: chỉ phát một bản ghi tại một thời điểm. */
class PlayerState {
    var current by mutableStateOf<File?>(null); private set
    var playing by mutableStateOf(false); private set
    var position by mutableIntStateOf(0); private set
    var duration by mutableIntStateOf(0); private set
    private var mp: MediaPlayer? = null

    fun toggle(file: File) {
        val m = mp
        if (current == file && m != null) {
            if (playing) m.pause() else m.start()
            playing = !playing
            return
        }
        release()
        runCatching {
            MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    this@PlayerState.playing = false
                    this@PlayerState.position = 0
                    it.seekTo(0)
                }
                start()
            }
        }.onSuccess {
            mp = it
            current = file
            duration = it.duration
            position = 0
            playing = true
        }
    }

    fun seek(ms: Int) {
        mp?.seekTo(ms)
        position = ms
    }

    fun skip(deltaMs: Int) {
        if (mp == null) return
        seek((position + deltaMs).coerceIn(0, duration))
    }

    fun tick() {
        mp?.let { if (playing) position = it.currentPosition }
    }

    fun releaseIf(file: File) {
        if (current == file) release()
    }

    fun release() {
        runCatching { mp?.release() }
        mp = null
        current = null
        playing = false
        position = 0
        duration = 0
    }
}

@Composable
fun rememberPlayer(): PlayerState {
    val p = remember { PlayerState() }
    DisposableEffect(Unit) { onDispose { p.release() } }
    LaunchedEffect(p.playing) {
        while (p.playing) {
            p.tick()
            delay(200)
        }
    }
    return p
}
