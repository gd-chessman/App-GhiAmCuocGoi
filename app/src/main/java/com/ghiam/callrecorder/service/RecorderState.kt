package com.ghiam.callrecorder.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface RecorderStatus {
    data object Idle : RecorderStatus
    data class Recording(val label: String, val startedAt: Long, val sourceName: String) : RecorderStatus
}

/** Cuộc gọi đang diễn ra (do CallDetectorService phát hiện). */
data class CallInfo(val isPhone: Boolean, val source: String, val label: String)

/** Trạng thái ghi âm dùng chung giữa service và giao diện. */
object RecorderState {
    val status = MutableStateFlow<RecorderStatus>(RecorderStatus.Idle)
    /** Tăng lên mỗi khi có bản ghi mới / thay đổi để UI tải lại danh sách. */
    val changes = MutableStateFlow(0)
    val detectorConnected = MutableStateFlow(false)
    /** null khi không có cuộc gọi. */
    val call = MutableStateFlow<CallInfo?>(null)

    fun notifyChanged() { changes.value++ }
}
