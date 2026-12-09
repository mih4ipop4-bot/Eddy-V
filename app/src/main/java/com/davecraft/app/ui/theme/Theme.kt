package com.davecraft.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DaveCraftColors = darkColorScheme(
    primary = Color(0xFF38D5C8),
    onPrimary = Color(0xFF00201E),
    secondary = Color(0xFF68C9E8),
    background = Color(0xFF090F15),
    surface = Color(0xFF111D25),
    onSurface = Color(0xFFF2F7F8)
)

@Composable
fun DaveCraftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DaveCraftColors,
        content = content
    )
}
