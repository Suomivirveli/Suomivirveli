// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Positive = Color(0xFF2BC4A0)
val Negative = Color(0xFFE5486B)
val WarnColor = Color(0xFFF2A93B)
val DangerColor = Color(0xFFD93A4A)

@Composable
fun TuottoTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF6EA8FF),
        background = Color(0xFF161616),
        surface = Color(0xFF1F1F1F),
        surfaceVariant = Color(0xFF2A2A2A),
    ) else lightColorScheme(primary = Color(0xFF1E5BD8))
    MaterialTheme(colorScheme = scheme, content = content)
}
