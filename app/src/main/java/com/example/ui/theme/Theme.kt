package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme =
  darkColorScheme(
    primary = CyanPrimary,
    secondary = AmberAlert,
    tertiary = GreenSafe,
    background = SlateDarkBg,
    surface = SlateDarkSurface,
    onPrimary = SlateDarkBg,
    onSecondary = SlateDarkBg,
    onTertiary = SlateDarkBg,
    onBackground = TextSlateWhite,
    onSurface = TextSlateWhite,
    surfaceVariant = CardDarkItem,
    onSurfaceVariant = TextSlateWhite
  )

private val LightColorScheme =
  lightColorScheme(
    primary = CyanPrimary,
    secondary = AmberAlert,
    tertiary = GreenSafe,
    background = SlateDarkBg, // Keep consistent dark industrial look
    surface = SlateDarkSurface,
    onPrimary = SlateDarkBg,
    onSecondary = SlateDarkBg,
    onBackground = TextSlateWhite,
    onSurface = TextSlateWhite
  )

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true, // Force a dark console feel by default
  dynamicColor: Boolean = false, // Keep our cohesive brand style
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
