package com.ghiam.callrecorder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ghiam.callrecorder.data.Recording

/** Màu nhận diện theo ứng dụng gọi. */
fun sourceColor(source: String, isPhone: Boolean): Color {
    if (isPhone) return Color(0xFF1FA463)
    return when (source.lowercase()) {
        "zalo" -> Color(0xFF0068FF)
        "messenger", "messenger lite", "facebook" -> Color(0xFF8B3DFF)
        "whatsapp", "whatsapp business" -> Color(0xFF1DAA61)
        "telegram", "telegram x" -> Color(0xFF229ED9)
        "viber" -> Color(0xFF7360F2)
        "skype" -> Color(0xFF00A2E8)
        "line" -> Color(0xFF06B54C)
        "zoom" -> Color(0xFF2D8CFF)
        "google meet" -> Color(0xFF00897B)
        "teams" -> Color(0xFF5B5FC7)
        "discord" -> Color(0xFF5865F2)
        "instagram" -> Color(0xFFE1306C)
        "signal" -> Color(0xFF3A76F0)
        "wechat" -> Color(0xFF07C160)
        "kakaotalk" -> Color(0xFFB59A00)
        else -> FALLBACK[(source.hashCode() and 0x7fffffff) % FALLBACK.size]
    }
}

private val FALLBACK = listOf(
    Color(0xFFEF6C00), Color(0xFF00897B), Color(0xFF6D4C41), Color(0xFF3949AB), Color(0xFFD81B60),
)

fun Recording.title(): String = when {
    isPhone -> label
    label.equals(source, ignoreCase = true) -> "Cuộc gọi $source"
    else -> label
}

fun Recording.sourceLabel(): String = if (isPhone) "Điện thoại" else source

@Composable
fun SourceAvatar(source: String, isPhone: Boolean, size: Dp = 46.dp) {
    val color = sourceColor(source, isPhone)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(color.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        if (isPhone) {
            Icon(Icons.Default.Call, null, tint = color, modifier = Modifier.size(size * 0.48f))
        } else {
            Text(
                source.take(1).uppercase(),
                color = color,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
fun IconTile(painter: Painter, tint: Color = MaterialTheme.colorScheme.primary) {
    Box(
        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painter, null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun SectionCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
        }
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = 6.dp), content = content)
        }
    }
}

fun formatTotal(ms: Long): String {
    val m = ms / 60_000
    return when {
        m >= 60 -> "${m / 60}g ${m % 60}p"
        m > 0 -> "${m}p"
        else -> "${ms / 1000}s"
    }
}
