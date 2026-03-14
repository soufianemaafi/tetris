package com.example.tetris.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = TetriminoBlue,
)

private val DarkColors = darkColorScheme(
    primary = TetriminoBlue,
)

@Composable
fun TetrisTheme(content: @Composable () -> Unit) {
    val darkTheme = isSystemInDarkTheme()
    val colors: ColorScheme = if (darkTheme) DarkColors else LightColors

    MaterialTheme(
        colorScheme = colors,
        typography = androidx.compose.material3.Typography(),
        content = content
    )
}

