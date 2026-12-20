package com.wingart.psdeditor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection

val Violet = Color(0xFF8B7CFF)
val Cyan = Color(0xFF39D6D0)
val Ink = Color(0xFF0B0B10)
val Panel = Color(0xFF16161E)
val Panel2 = Color(0xFF20202B)
val Line = Color(0xFF2E2E3C)
val TextHi = Color(0xFFF1F1F8)
val TextLo = Color(0xFF9A9AB0)

val AccentBrush: Brush = Brush.linearGradient(listOf(Violet, Cyan))

private val Scheme = darkColorScheme(
    primary = Violet,
    onPrimary = Color(0xFF110D2B),
    secondary = Cyan,
    background = Ink,
    onBackground = TextHi,
    surface = Panel,
    onSurface = TextHi,
    surfaceVariant = Panel2,
    onSurfaceVariant = TextLo,
    outline = Line
)

@Composable
fun WingTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            content()
        }
    }
}
