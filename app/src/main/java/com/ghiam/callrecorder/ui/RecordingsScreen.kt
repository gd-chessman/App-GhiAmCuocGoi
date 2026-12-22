package com.ghiam.callrecorder.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ghiam.callrecorder.R
import com.ghiam.callrecorder.data.Recording
import com.ghiam.callrecorder.data.RecordingRepo
import com.ghiam.callrecorder.data.Settings
import com.ghiam.callrecorder.service.CallInfo
import com.ghiam.callrecorder.service.RecorderState
import com.ghiam.callrecorder.service.RecorderStatus
import com.ghiam.callrecorder.service.RecordingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class Filter(val label: String) { ALL("Tất cả"), PHONE("Điện thoại"), APP("Ứng dụng") }

private val TABULAR = "tnum"

@Composable
fun RecordingsScreen() {
    val ctx = LocalContext.current
    val settings = remember { Settings(ctx) }
    var enabled by remember { mutableStateOf(settings.enabled) }
    var manual by remember { mutableStateOf(settings.manualMode) }
    var setup by remember { mutableStateOf(readSetup(ctx)) }
    var reloadKey by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        setup = readSetup(ctx)
        enabled = settings.enabled
        manual = settings.manualMode
        reloadKey++
        onPauseOrDispose { }
    }

    val status by RecorderState.status.collectAsStateWithLifecycle()
    val changes by RecorderState.changes.collectAsStateWithLifecycle()
    val call by RecorderState.call.collectAsStateWithLifecycle()
    var recordings by remember { mutableStateOf<List<Recording>?>(null) }
    LaunchedEffect(changes, reloadKey) {
        recordings = withContext(Dispatchers.IO) { RecordingRepo.list(ctx) }
    }

    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf<File?>(null) }
    var toDelete by remember { mutableStateOf<Recording?>(null) }
    val player = rememberPlayer()

    val all = recordings
    val shown = all?.filter {
        when (filter) {
            Filter.ALL -> true
            Filter.PHONE -> it.isPhone
            Filter.APP -> !it.isPhone
        } && (query.isBlank() || it.label.contains(query, true) || it.source.contains(query, true))
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HeroCard(
                enabled = enabled,
                manual = manual,
                recordings = all.orEmpty(),
                onToggle = { enabled = it; settings.enabled = it },
            )
        }
        when (val st = status) {
            is RecorderStatus.Recording -> item { LiveRecordingCard(st) }
            RecorderStatus.Idle -> call?.let { c -> item { InCallCard(c) } }
        }
        if (!setup.complete) item { SetupCard(setup) { setup = readSetup(ctx) } }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Tìm theo tên, số, ứng dụng") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Xoá") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedBorderColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Filter.entries) { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(f.label) },
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }
        }

        when {
            shown == null -> item {
                Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
            }
            shown.isEmpty() -> item { EmptyState(searching = query.isNotBlank() || filter != Filter.ALL) }
            else -> shown.groupBy { dayLabel(it.time) }.forEach { (day, list) ->
                item(key = "h_$day") {
                    Text(
                        day,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                    )
                }
                items(list, key = { it.file.absolutePath }) { rec ->
                    RecordingItem(
                        rec = rec,
                        player = player,
                        expanded = expanded == rec.file,
                        onExpand = { expanded = if (expanded == rec.file) null else rec.file },
                        onShare = { share(ctx, rec) },
                        onDelete = { toDelete = rec },
                    )
                }
            }
        }
    }

    toDelete?.let { rec ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            icon = { Icon(Icons.Default.Delete, null) },
            title = { Text("Xoá bản ghi?") },
            text = { Text("${rec.title()}\n${formatDateTime(rec.time)} • ${formatDuration(rec.durationMs)}") },
            confirmButton = {
                Button(
                    onClick = {
                        player.releaseIf(rec.file)
                        rec.file.delete()
                        toDelete = null
                        reloadKey++
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Xoá") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Huỷ") } },
        )
    }
}

// ---------------------------------------------------------------- Hero

@Composable
private fun HeroCard(
    enabled: Boolean,
    manual: Boolean,
    recordings: List<Recording>,
    onToggle: (Boolean) -> Unit,
) {
    val today = recordings.count { isSameDay(it.time, System.currentTimeMillis()) }
    val total = recordings.sumOf { it.durationMs }

    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(if (enabled) HeroBrush else HeroOffBrush)
            .padding(20.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "GHI ÂM CUỘC GỌI",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (enabled) "Đang hoạt động" else "Đã tắt",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when {
                            !enabled -> "Bấm nút nguồn để bật lại"
                            else -> "Sẵn sàng ghi âm cuộc gọi"
                        },
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                PowerButton(enabled) { onToggle(!enabled) }
            }

            Spacer(Modifier.height(18.dp))
            ModeBadge(manual = manual)
            Spacer(Modifier.height(18.dp))

            Row(Modifier.fillMaxWidth()) {
                Stat(recordings.size.toString(), "bản ghi", Modifier.weight(1f))
                StatDivider()
                Stat(formatTotal(total), "tổng thời lượng", Modifier.weight(1f))
                StatDivider()
                Stat(today.toString(), "hôm nay", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PowerButton(enabled: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        if (enabled) Color.White else Color.White.copy(alpha = 0.15f), label = "power",
    )
    val fg by animateColorAsState(if (enabled) Brand else Color.White, label = "powerFg")
    Box(
        Modifier.size(60.dp)
            .clip(CircleShape)
            .background(bg)
            .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_power), if (enabled) "Tắt" else "Bật", tint = fg)
    }
}

/** Chỉ hiển thị chế độ hiện tại; đổi chế độ trong tab Cài đặt. */
@Composable
private fun ModeBadge(manual: Boolean) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (manual) R.drawable.ic_hand else R.drawable.ic_auto), null,
            tint = Color.White, modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (manual) "Chế độ Thủ công" else "Chế độ Tự động",
                color = Color.White, fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (manual) "Bấm nút ghi nổi khi đang gọi • tự dừng khi cúp máy"
                else "Tự ghi mọi cuộc gọi • tự dừng khi cúp máy",
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            "Đổi trong Cài đặt",
            color = Color.White.copy(alpha = 0.7f),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun StatDivider() {
    Box(Modifier.padding(vertical = 6.dp).width(1.dp).height(32.dp).background(Color.White.copy(alpha = 0.25f)))
}

// ---------------------------------------------------------------- Live

@Composable
private fun LiveRecordingCard(rec: RecorderStatus.Recording) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(rec.startedAt) {
        while (true) {
            now = System.currentTimeMillis(); delay(250)
        }
    }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.7f, targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse",
    )
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(RecordBrush).padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).scale(pulse).clip(CircleShape).background(Color.White))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "ĐANG GHI ÂM",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.2.sp,
                    )
                }
                Text(
                    formatDuration(now - rec.startedAt),
                    color = Color.White,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = TABULAR),
                )
                Text(
                    "${rec.label} • ${rec.sourceName}",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = { RecordingService.stop(ctx) },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = RecordRed),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(2.dp)).background(RecordRed))
                Spacer(Modifier.width(8.dp))
                Text("Dừng", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun InCallCard(call: CallInfo) {
    val ctx = LocalContext.current
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
            .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(24.dp)),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SourceAvatar(call.source, call.isPhone)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (call.isPhone) "Đang có cuộc gọi" else "Đang gọi qua ${call.source}",
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Tự dừng khi kết thúc cuộc gọi",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = { RecordingService.start(ctx, call) },
                colors = ButtonDefaults.buttonColors(containerColor = RecordRed),
                shape = RoundedCornerShape(14.dp),
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Color.White))
                Spacer(Modifier.width(8.dp))
                Text("Ghi âm")
            }
        }
    }
}

// ---------------------------------------------------------------- List

@Composable
private fun RecordingItem(
    rec: Recording,
    player: PlayerState,
    expanded: Boolean,
    onExpand: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val isCurrent = player.current == rec.file
    val playing = isCurrent && player.playing
    val accent = sourceColor(rec.source, rec.isPhone)

    Card(
        onClick = onExpand,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceAvatar(rec.source, rec.isPhone)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        rec.title(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            rec.sourceLabel(),
                            color = accent,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "  •  ${formatTime(rec.time)}  •  ${formatDuration(rec.durationMs)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
                        )
                    }
                }
                FilledTonalIconButton(
                    onClick = { player.toggle(rec.file) },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (playing) accent else accent.copy(alpha = 0.12f),
                        contentColor = if (playing) Color.White else accent,
                    ),
                ) {
                    if (playing) Icon(painterResource(R.drawable.ic_pause), "Tạm dừng")
                    else Icon(Icons.Default.PlayArrow, "Phát")
                }
            }

            AnimatedVisibility(
                visible = expanded || isCurrent,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                PlayerPanel(rec, player, accent, onShare, onDelete)
            }
        }
    }
}

@Composable
private fun PlayerPanel(
    rec: Recording,
    player: PlayerState,
    accent: Color,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val isCurrent = player.current == rec.file
    val dur = if (isCurrent && player.duration > 0) player.duration else rec.durationMs.toInt().coerceAtLeast(1)
    val pos = if (isCurrent) player.position else 0

    Column(Modifier.padding(top = 10.dp)) {
        Slider(
            value = pos.toFloat().coerceIn(0f, dur.toFloat()),
            onValueChange = {
                if (!isCurrent) player.toggle(rec.file)
                player.seek(it.toInt())
            },
            valueRange = 0f..dur.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = accent.copy(alpha = 0.18f),
            ),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(
                formatDuration(pos.toLong()),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                formatDuration(dur.toLong()),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { player.skip(-10_000) }, enabled = isCurrent) {
                Icon(painterResource(R.drawable.ic_rewind), "Lùi 10 giây")
            }
            FilledIconButton(
                onClick = { player.toggle(rec.file) },
                modifier = Modifier.size(56.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent),
            ) {
                if (isCurrent && player.playing) Icon(painterResource(R.drawable.ic_pause), "Tạm dừng")
                else Icon(Icons.Default.PlayArrow, "Phát", Modifier.size(30.dp))
            }
            IconButton(onClick = { player.skip(10_000) }, enabled = isCurrent) {
                Icon(painterResource(R.drawable.ic_forward), "Tới 10 giây")
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatDateTime(rec.time),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            TextButton(onClick = onShare) {
                Icon(Icons.Default.Share, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Chia sẻ")
            }
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Xoá")
            }
        }
    }
}

@Composable
private fun EmptyState(searching: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (searching) Icons.Default.Search else Icons.Default.Call, null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            if (searching) "Không tìm thấy bản ghi" else "Chưa có bản ghi nào",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (searching) "Thử từ khoá hoặc bộ lọc khác"
            else "Cuộc gọi sẽ xuất hiện ở đây sau khi được ghi âm",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------- Helpers

private fun share(ctx: Context, rec: Recording) {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", rec.file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("audio/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Chia sẻ bản ghi"))
}

private val VI = Locale.forLanguageTag("vi")

private fun isSameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

private fun dayLabel(t: Long): String {
    val now = System.currentTimeMillis()
    return when {
        isSameDay(t, now) -> "Hôm nay"
        isSameDay(t, now - 86_400_000L) -> "Hôm qua"
        else -> SimpleDateFormat("EEEE, dd/MM/yyyy", VI).format(Date(t))
            .replaceFirstChar { it.uppercase() }
    }
}

private fun formatTime(t: Long): String = SimpleDateFormat("HH:mm", VI).format(Date(t))

private fun formatDateTime(t: Long): String = SimpleDateFormat("HH:mm, dd/MM/yyyy", VI).format(Date(t))

fun formatDuration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    else "%02d:%02d".format(s / 60, s % 60)
}
