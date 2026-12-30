package dev.rainxchzed.mobiledive.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FE3D4),
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF0B4F4A),
    onPrimaryContainer = Color(0xFFB6F5EA),
    secondary = Color(0xFF9CCBD8),
    onSecondary = Color(0xFF05343F),
    secondaryContainer = Color(0xFF1D4753),
    onSecondaryContainer = Color(0xFFC9EAF3),
    tertiary = Color(0xFFFFB59B),
    onTertiary = Color(0xFF55200C),
    errorContainer = Color(0xFF6B2A1E),
    onErrorContainer = Color(0xFFFFDAD1),
    background = Color(0xFF071A20),
    onBackground = Color(0xFFDCEBEE),
    surface = Color(0xFF071A20),
    onSurface = Color(0xFFDCEBEE),
    surfaceVariant = Color(0xFF17333B),
    onSurfaceVariant = Color(0xFFA9C3C9),
    surfaceContainerLowest = Color(0xFF041317),
    surfaceContainerLow = Color(0xFF0B2229),
    surfaceContainer = Color(0xFF0F2930),
    surfaceContainerHigh = Color(0xFF16333B),
    surfaceContainerHighest = Color(0xFF1E3E47),
    outline = Color(0xFF6F8D94),
    outlineVariant = Color(0xFF2A4A52),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF00675C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB6F0E5),
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF2F6472),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCDE8F0),
    onSecondaryContainer = Color(0xFF042029),
    tertiary = Color(0xFF9A4528),
    onTertiary = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD1),
    onErrorContainer = Color(0xFF5A1A0B),
    background = Color(0xFFF4FAFA),
    onBackground = Color(0xFF0E1D21),
    surface = Color(0xFFF4FAFA),
    onSurface = Color(0xFF0E1D21),
    surfaceVariant = Color(0xFFD8E6E9),
    onSurfaceVariant = Color(0xFF3D5258),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEDF5F6),
    surfaceContainer = Color(0xFFE6F0F2),
    surfaceContainerHigh = Color(0xFFDFEBED),
    surfaceContainerHighest = Color(0xFFD8E6E9),
    outline = Color(0xFF6A8087),
    outlineVariant = Color(0xFFBBCDD2),
)

@Composable
fun MobilediveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
