package com.ghiam.callrecorder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ghiam.callrecorder.R
import com.ghiam.callrecorder.data.RecordingRepo
import com.ghiam.callrecorder.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val s = remember { Settings(ctx) }
    var manual by remember { mutableStateOf(s.manualMode) }
    var overlay by remember { mutableStateOf(s.showOverlay) }
    var phone by remember { mutableStateOf(s.recordPhoneCalls) }
    var app by remember { mutableStateOf(s.recordAppCalls) }
    var source by remember { mutableIntStateOf(s.audioSource) }
    var speaker by remember { mutableStateOf(s.autoSpeaker) }
    var minDur by remember { mutableIntStateOf(s.minDurationSec) }
    val storage by produceState("…") {
        value = withContext(Dispatchers.IO) {
            val files = RecordingRepo.dir(ctx).listFiles().orEmpty()
            val mb = files.sumOf { it.length() } / 1024.0 / 1024.0
            "${files.size} bản ghi • %.1f MB".format(mb)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            "Cài đặt",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp, top = 16.dp),
        )

        SectionCard("Chế độ ghi") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ModeTile(
                    selected = manual, icon = painterResource(R.drawable.ic_hand),
                    title = "Thủ công", desc = "Bấm nút để ghi (mặc định)",
                    modifier = Modifier.weight(1f),
                ) { manual = true; s.manualMode = true }
                ModeTile(
                    selected = !manual, icon = painterResource(R.drawable.ic_auto),
                    title = "Tự động", desc = "Ghi mọi cuộc gọi",
                    modifier = Modifier.weight(1f),
                ) { manual = false; s.manualMode = false }
            }
            Text(
                "Cả hai chế độ đều tự dừng khi cúp máy.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            RowDivider()
            SwitchRow(
                painterResource(R.drawable.ic_overlay), "Nút ghi nổi",
                "Hiện nút Ghi âm / Dừng trên màn hình cuộc gọi", overlay,
            ) { overlay = it; s.showOverlay = it }
        }

        SectionCard("Loại cuộc gọi") {
            SwitchRow(rememberVectorPainter(Icons.Default.Call), "Cuộc gọi điện thoại", "Cuộc gọi qua SIM", phone) {
                phone = it; s.recordPhoneCalls = it
            }
            RowDivider()
            SwitchRow(
                painterResource(R.drawable.ic_chat), "Cuộc gọi qua ứng dụng",
                "Zalo, Messenger, WhatsApp, Telegram, Viber…", app,
            ) { app = it; s.recordAppCalls = it }
        }

        SectionCard("Âm thanh") {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(painterResource(R.drawable.ic_tune))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Nguồn âm thanh", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Mỗi dòng máy khác nhau. Nếu chỉ nghe được giọng mình, hãy thử nguồn khác.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Settings.SOURCE_OPTIONS.forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = source == value, role = Role.RadioButton) {
                            source = value; s.audioSource = value
                        }
                        .padding(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = source == value, onClick = null)
                    Spacer(Modifier.width(14.dp))
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(6.dp))
            RowDivider()
            SwitchRow(
                painterResource(R.drawable.ic_speaker), "Tự bật loa ngoài",
                "Giúp thu giọng người bên kia nếu máy chỉ ghi được giọng bạn", speaker,
            ) { speaker = it; s.autoSpeaker = it }
        }

        SectionCard("Lưu trữ") {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(painterResource(R.drawable.ic_timer))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Tự xoá bản ghi ngắn", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Bỏ các cuộc gọi nhỡ, gọi nhầm",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(
                Modifier.padding(start = 68.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(0, 3, 5, 10, 30).forEach { sec ->
                    FilterChip(
                        selected = minDur == sec,
                        onClick = { minDur = sec; s.minDurationSec = sec },
                        label = { Text(if (sec == 0) "Không" else "< ${sec}s") },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }
            RowDivider()
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(painterResource(R.drawable.ic_folder))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Đã dùng: $storage", fontWeight = FontWeight.SemiBold)
                    Text(
                        RecordingRepo.dir(ctx).absolutePath.substringAfter("/0/"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Text(
            "Ghi Âm Cuộc Gọi • phiên bản ${versionName(ctx)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun ModeTile(
    selected: Boolean,
    icon: Painter,
    title: String,
    desc: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainer)
            .border(
                if (selected) 2.dp else 0.dp,
                if (selected) primary else MaterialTheme.colorScheme.surfaceContainer,
                RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                .background(if (selected) primary else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(title, fontWeight = FontWeight.Bold)
        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SwitchRow(icon: Painter, title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

private fun versionName(ctx: android.content.Context): String =
    runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
