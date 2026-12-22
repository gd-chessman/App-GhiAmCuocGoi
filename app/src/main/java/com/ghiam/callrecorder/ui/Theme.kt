package com.ghiam.callrecorder.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Brand = Color(0xFF2F5BEA)
val BrandViolet = Color(0xFF6A3DE8)
val RecordRed = Color(0xFFE5484D)
val RecordRedDeep = Color(0xFFC2185B)

val HeroBrush = Brush.linearGradient(listOf(Brand, BrandViolet))
val HeroOffBrush = Brush.linearGradient(listOf(Color(0xFF5B6472), Color(0xFF353B47)))
val RecordBrush = Brush.linearGradient(listOf(RecordRed, RecordRedDeep))

private val LightColors = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE4FF),
    onPrimaryContainer = Color(0xFF0B1E66),
    secondary = Color(0xFF5B6478),
    secondaryContainer = Color(0xFFE6E9F2),
    onSecondaryContainer = Color(0xFF1B2233),
    tertiary = BrandViolet,
    error = RecordRed,
    errorContainer = Color(0xFFFFE3E3),
    onErrorContainer = Color(0xFF5C0A0E),
    background = Color(0xFFF4F5FA),
    onBackground = Color(0xFF151923),
    surface = Color(0xFFF4F5FA),
    onSurface = Color(0xFF151923),
    surfaceVariant = Color(0xFFE6E9F2),
    onSurfaceVariant = Color(0xFF5E6679),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEDEFF6),
    surfaceContainerHigh = Color(0xFFE6E9F2),
    surfaceContainerHighest = Color(0xFFDFE2EC),
    outline = Color(0xFFB9BFCE),
    outlineVariant = Color(0xFFE1E4EE),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF94A8FF),
    onPrimary = Color(0xFF0B1E66),
    primaryContainer = Color(0xFF283A8F),
    onPrimaryContainer = Color(0xFFDDE4FF),
    secondary = Color(0xFFB4BBCC),
    secondaryContainer = Color(0xFF2A2F3B),
    onSecondaryContainer = Color(0xFFE1E5F0),
    tertiary = Color(0xFFB59BFF),
    error = Color(0xFFFF6B6E),
    errorContainer = Color(0xFF4A1416),
    onErrorContainer = Color(0xFFFFDADA),
    background = Color(0xFF0E1015),
    onBackground = Color(0xFFE6E8EF),
    surface = Color(0xFF0E1015),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF2A2F3B),
    onSurfaceVariant = Color(0xFFA3AABB),
    surfaceContainerLowest = Color(0xFF0A0C10),
    surfaceContainerLow = Color(0xFF171A21),
    surfaceContainer = Color(0xFF1C2029),
    surfaceContainerHigh = Color(0xFF232733),
    surfaceContainerHighest = Color(0xFF2B303D),
    outline = Color(0xFF4A5060),
    outlineVariant = Color(0xFF2A2F3B),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp),
        ),
        content = content,
    )
}
