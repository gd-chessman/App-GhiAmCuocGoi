package com.ghiam.callrecorder.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ghiam.callrecorder.service.CallDetectorService
import com.ghiam.callrecorder.adb.AdbShell
import com.ghiam.callrecorder.adb.AdbState
import com.ghiam.callrecorder.adb.PairingService

data class SetupState(
    val missingPermissions: List<String>,
    val accessibilityOn: Boolean,
    val batteryUnrestricted: Boolean,
    val adb: AdbState,
    val method: Int,
) {
    /** Chỉ cần ghép nối ADB khi người dùng chọn cách ghi "ADB không dây". */
    val shizukuRequired get() = method == com.ghiam.callrecorder.data.Settings.METHOD_ADB
    val shizukuOk get() = adb == AdbState.READY || adb == AdbState.CONNECTING || !shizukuRequired
    val ready get() = missingPermissions.isEmpty() && accessibilityOn && shizukuOk
    val complete get() = ready && batteryUnrestricted
}

fun requiredPermissions(): Array<String> = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    add(Manifest.permission.READ_PHONE_STATE)
    add(Manifest.permission.READ_CALL_LOG)
    add(Manifest.permission.READ_CONTACTS)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

fun readSetup(ctx: Context) = SetupState(
    missingPermissions = requiredPermissions().filter {
        ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
    },
    accessibilityOn = isAccessibilityOn(ctx),
    batteryUnrestricted = ctx.getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(ctx.packageName),
    adb = AdbShell.state.value,
    method = com.ghiam.callrecorder.data.Settings(ctx).recordMethod,
)

fun isAccessibilityOn(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(
        ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false
    val me = ComponentName(ctx, CallDetectorService::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
}

fun openAppDetails(ctx: Context) {
    ctx.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
fun SetupCard(state: SetupState, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { onChanged() }
    val adbState by AdbShell.state.collectAsState()
    LaunchedEffect(adbState) { if (adbState != state.adb) onChanged() }
    val checks = buildList {
        add(state.missingPermissions.isEmpty()); add(state.accessibilityOn)
        if (state.shizukuRequired) add(state.shizukuOk)
        add(state.batteryUnrestricted)
    }
    val done = checks.count { it }
    val total = checks.size

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hoàn tất thiết lập", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Cần thiết để app ghi được cuộc gọi",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "$done/$total",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            LinearProgressIndicator(
                progress = { done / total.toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                drawStopIndicator = {},
            )

            Step(
                number = 1,
                done = state.missingPermissions.isEmpty(),
                title = "Cấp quyền",
                desc = "Micro, điện thoại, nhật ký cuộc gọi, danh bạ, thông báo",
                action = "Cấp quyền",
                onClick = { permLauncher.launch(requiredPermissions()) },
                secondary = "Đã từ chối? Cấp thủ công" to { openAppDetails(ctx) },
            )
            Step(
                number = 2,
                done = state.accessibilityOn,
                title = "Bật dịch vụ trợ năng",
                desc = "Trợ năng → Ứng dụng đã tải xuống → Ghi Âm Cuộc Gọi → Bật",
                action = "Mở",
                onClick = {
                    ctx.startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
                secondary = if (Build.VERSION.SDK_INT >= 33)
                    "Bị mờ? Cho phép cài đặt bị hạn chế (menu ⋮)" to { openAppDetails(ctx) } else null,
            )
            if (state.shizukuRequired) {
                val (desc, action, onClick) = when (state.adb) {
                    AdbState.NEED_PAIRING -> Triple(
                        "Android 13+ chặn ghi âm khi đang gọi. Ghép nối một lần để mở khoá:\n" +
                            "Gỡ lỗi không dây → Bật → \"Ghép nối thiết bị bằng mã ghép nối\" → " +
                            "nhập mã 6 số vào thông báo của app.",
                        "Ghép nối", { PairingService.begin(ctx) },
                    )
                    AdbState.DEBUG_OFF -> Triple(
                        "Gỡ lỗi không dây đang tắt (cần kết nối Wi‑Fi). Bật lại để app ghi âm được.",
                        "Bật", { PairingService.openWirelessDebugging(ctx) },
                    )
                    AdbState.CONNECTING -> Triple("Đang kết nối…", "", {})
                    AdbState.READY -> Triple("", "", {})
                }
                Step(
                    number = 3,
                    done = state.shizukuOk,
                    title = "Mở khoá ghi âm khi đang gọi",
                    desc = desc,
                    action = action,
                    onClick = onClick,
                )
            }
            Step(
                number = if (state.shizukuRequired) 4 else 3,
                done = state.batteryUnrestricted,
                title = "Bỏ tối ưu pin",
                desc = "Tránh hệ thống tự tắt dịch vụ khi chạy nền",
                action = "Cho phép",
                onClick = {
                    runCatching {
                        ctx.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${ctx.packageName}"),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun Step(
    number: Int,
    done: Boolean,
    title: String,
    desc: String,
    action: String,
    onClick: () -> Unit,
    secondary: Pair<String, () -> Unit>? = null,
) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(
                if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
            else Text("$number", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (!done) {
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                secondary?.let { (label, act) ->
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp).clickable(onClick = act),
                    )
                }
            }
        }
        if (!done) {
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onClick, shape = RoundedCornerShape(12.dp)) { Text(action) }
        }
    }
}
