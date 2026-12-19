package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme =
    darkColorScheme(
        primary = LiquidCyan,
        onPrimary = Color(0xFF0A0C10),
        primaryContainer = Color(0xFF003642),
        onPrimaryContainer = Color(0xFFB3F7FF),
        secondary = LiquidPurple,
        onSecondary = Color(0xFF0A0C10),
        secondaryContainer = Color(0xFF2B1F4A),
        onSecondaryContainer = Color(0xFFEBDDFF),
        tertiary = LiquidPink,
        background = LiquidDarkBg,
        onBackground = Color(0xFFE2E8F0),
        surface = LiquidDarkSurface,
        onSurface = Color(0xFFF8FAFC),
        surfaceVariant = LiquidDarkCard,
        onSurfaceVariant = Color(0xFFCBD5E1),
        outline = LiquidDarkOutline
    )

private val LightColorScheme =
    lightColorScheme(
        primary = LiquidLightPrimary,
        onPrimary = Color.White,
        primaryContainer = LiquidLightPrimaryContainer,
        onPrimaryContainer = Color(0xFF002B70),
        secondary = LiquidLightSecondary,
        onSecondary = Color.White,
        secondaryContainer = LiquidLightSecondaryContainer,
        onSecondaryContainer = Color(0xFF231B75),
        tertiary = LiquidLightTertiary,
        onTertiary = Color.White,
        background = LiquidLightBg,
        onBackground = Color(0xFF0F172A),
        surface = LiquidLightSurface,
        onSurface = Color(0xFF0F172A),
        surfaceVariant = LiquidLightCard,
        onSurfaceVariant = Color(0xFF334155),
        outline = LiquidLightOutline,
        error = LiquidLightError,
        onError = Color.White
    )

@Composable
fun LiquidFilesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme =
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            darkTheme -> DarkColorScheme
            else -> LightColorScheme
        }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    LiquidFilesTheme(darkTheme = darkTheme, dynamicColor = dynamicColor, content = content)
}
