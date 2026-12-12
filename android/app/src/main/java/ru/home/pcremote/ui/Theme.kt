package ru.home.pcremote.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import ru.home.pcremote.R

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7DD3FC),
    onPrimary = Color(0xFF00344A),
    primaryContainer = Color(0xFF0E4A63),
    onPrimaryContainer = Color(0xFFC8E9FF),
    secondary = Color(0xFF9FD5F5),
    onSecondary = Color(0xFF0A3446),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFE3EAF5),
    surface = Color(0xFF121C2E),
    onSurface = Color(0xFFE3EAF5),
    surfaceVariant = Color(0xFF1B2940),
    onSurfaceVariant = Color(0xFFB6C4DA),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3A0905),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0369A1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E9FF),
    onPrimaryContainer = Color(0xFF001E2C),
    secondary = Color(0xFF4B6B7C),
    onSecondary = Color.White,
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF111318),
    surface = Color.White,
    onSurface = Color(0xFF111318),
    surfaceVariant = Color(0xFFE4ECF5),
    onSurfaceVariant = Color(0xFF44515F),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

@Composable
fun PCRemoteTheme(
    theme: String = "dark",
    photoBackground: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (theme) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
        if (photoBackground) {
            Box(Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(R.drawable.app_background),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.82f)),
                )
                content()
            }
        } else {
            content()
        }
    }
}
