package com.nothing.island.ai.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun NothingIslandTheme(
    appTheme: AppThemeMode = AppThemeMode.NOTHING_DARK,
    content: @Composable () -> Unit
) {
    val colorScheme = if (appTheme.isLight) {
        lightColorScheme(
            primary = appTheme.accent,
            onPrimary = appTheme.onAccent,
            background = appTheme.background,
            onBackground = appTheme.textPrimary,
            surface = appTheme.cardSurface,
            onSurface = appTheme.textPrimary,
            surfaceVariant = appTheme.elevatedSurface,
            onSurfaceVariant = appTheme.textSecondary,
            outline = appTheme.divider,
        )
    } else {
        darkColorScheme(
            primary = appTheme.accent,
            onPrimary = appTheme.onAccent,
            background = appTheme.background,
            onBackground = appTheme.textPrimary,
            surface = appTheme.cardSurface,
            onSurface = appTheme.textPrimary,
            surfaceVariant = appTheme.elevatedSurface,
            onSurfaceVariant = appTheme.textSecondary,
            outline = appTheme.divider,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                @Suppress("DEPRECATION")
                window.statusBarColor = Color.Transparent.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = Color.Transparent.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = appTheme.isLight
                controller.isAppearanceLightNavigationBars = appTheme.isLight
            }
        }
    }

    CompositionLocalProvider(LocalAppTheme provides appTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NothingTypography,
            content = content
        )
    }
}
