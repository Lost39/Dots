package dev.example.dots.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DotsColors = darkColorScheme(
    primary = Color(0xFFC7F36B),
    onPrimary = Color(0xFF202717),
    primaryContainer = Color(0xFF344128),
    onPrimaryContainer = Color(0xFFE2F6C0),
    secondary = Color(0xFFB4C9B0),
    background = Color(0xFF101210),
    onBackground = Color(0xFFE8EAE5),
    surface = Color(0xFF151815),
    onSurface = Color(0xFFE8EAE5),
    surfaceVariant = Color(0xFF232722),
    onSurfaceVariant = Color(0xFFA3AAA0),
    surfaceContainerLow = Color(0xFF191D19),
    surfaceContainer = Color(0xFF1E231E),
    surfaceContainerHigh = Color(0xFF252A25),
    outline = Color(0xFF3B433A),
    error = Color(0xFFFF8B7B),
    errorContainer = Color(0xFF43221F),
)

@Composable
fun DotsTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = DotsColors,
        content = content,
    )
}
