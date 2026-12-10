package com.animevoice.ai

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AV {
    val Ink = Color(0xFF0A0B12)
    val Card = Color(0xFF181A26)
    val CardRaised = Color(0xFF212333)
    val Separator = Color(0xFF2C2F43)
    val Label = Color(0xFFF2F2F7)
    val LabelSecondary = Color(0xFF9395AB)
    val Accent = Color(0xFF7D7AFF)
    val AccentPink = Color(0xFFFF6FA5)
    val Green = Color(0xFF32D74B)
    val Red = Color(0xFFFF453A)
}

@Composable
fun AnimeVoiceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AV.Accent,
            onPrimary = Color.White,
            background = AV.Ink,
            onBackground = AV.Label,
            surface = AV.Card,
            onSurface = AV.Label,
            error = AV.Red,
        ),
        content = content,
    )
}
