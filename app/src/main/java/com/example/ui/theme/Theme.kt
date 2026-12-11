package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val TradingDarkColorScheme = darkColorScheme(
    primary = TradingGreen,
    onPrimary = TradingBackground,
    secondary = TradingCyan,
    onSecondary = TradingBackground,
    tertiary = TradingYellow,
    background = TradingBackground,
    onBackground = TradingTextPrimary,
    surface = TradingSurface,
    onSurface = TradingTextPrimary,
    surfaceVariant = TradingCard,
    onSurfaceVariant = TradingTextSecondary,
    error = TradingRed,
    onError = TradingTextPrimary
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TradingDarkColorScheme,
        typography = Typography,
        content = content
    )
}
