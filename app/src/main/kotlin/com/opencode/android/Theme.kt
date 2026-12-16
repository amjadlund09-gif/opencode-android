package com.opencode.android

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

internal val AccentIndigo = Color(0xFF6D6EF5)
internal val AccentLavender = Color(0xFF98A6FF)
internal val LimeButton = Color(0xFFC6E83E)
internal val LimeInk = Color(0xFF141908)
internal val OkGreen = Color(0xFF22C55E)
internal val OkGreenText = Color(0xFF4ADE80)
internal val WarnOrange = Color(0xFFF5B94A)
internal val ErrRed = Color(0xFFF87171)
internal val TerminalBg = Color(0xFF12131A)
internal val TerminalFg = Color(0xFFD6DBE8)
internal val TerminalMuted = Color(0xFF83889E)

private val OpenCodeDarkColors = darkColorScheme(
    primary = AccentIndigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF232548),
    onPrimaryContainer = Color(0xFFDDE1FF),
    secondary = LimeButton,
    onSecondary = LimeInk,
    secondaryContainer = Color(0xFF2A3214),
    onSecondaryContainer = Color(0xFFDFF48F),
    background = Color(0xFF0B0B10),
    onBackground = Color(0xFFF4F4F8),
    surface = Color(0xFF12131B),
    onSurface = Color(0xFFF4F4F8),
    surfaceVariant = Color(0xFF1B1C28),
    onSurfaceVariant = Color(0xFF9C9EB2),
    outline = Color(0xFF34364A),
    outlineVariant = Color(0xFF252636),
    error = ErrRed,
    onError = Color(0xFF2B0B0E),
)

@Composable
internal fun OpenCodeTheme(
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val ctx = LocalContext.current
    val scheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(ctx)
    } else {
        OpenCodeDarkColors
    }
    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}
