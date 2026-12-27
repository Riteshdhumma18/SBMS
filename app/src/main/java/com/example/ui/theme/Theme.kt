package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class VyaparSemanticColors(
    val profit: Color,
    val profitContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val loss: Color,
    val lossContainer: Color
)

private val LightSemanticColors = VyaparSemanticColors(
    profit = EmeraldSecondary,
    profitContainer = EmeraldContainer,
    warning = SaffronTertiary,
    warningContainer = SaffronContainer,
    loss = CrimsonError,
    lossContainer = CrimsonContainer
)

private val DarkSemanticColors = VyaparSemanticColors(
    profit = DarkEmeraldSecondary,
    profitContainer = DarkEmeraldContainer,
    warning = DarkSaffronTertiary,
    warningContainer = DarkSaffronContainer,
    loss = DarkCrimsonError,
    lossContainer = DarkCrimsonContainer
)

val LocalVyaparColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColorScheme = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = OnNavyPrimary,
    primaryContainer = NavyContainer,
    onPrimaryContainer = OnNavyContainer,
    secondary = EmeraldSecondary,
    onSecondary = OnEmeraldSecondary,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = OnEmeraldContainer,
    tertiary = SaffronTertiary,
    onTertiary = OnSaffronTertiary,
    tertiaryContainer = SaffronContainer,
    onTertiaryContainer = OnSaffronContainer,
    background = IvoryBackground,
    onBackground = OnIvoryBackground,
    surface = CrispSurface,
    onSurface = OnCrispSurface,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = OnWarmSurfaceVariant,
    outline = WarmOutline,
    outlineVariant = WarmOutlineVariant,
    error = CrimsonError,
    onError = OnCrimsonError,
    errorContainer = CrimsonContainer,
    onErrorContainer = OnCrimsonContainer
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkNavyPrimary,
    onPrimary = OnDarkNavyPrimary,
    primaryContainer = DarkNavyContainer,
    onPrimaryContainer = OnDarkNavyContainer,
    secondary = DarkEmeraldSecondary,
    onSecondary = OnDarkEmeraldSecondary,
    secondaryContainer = DarkEmeraldContainer,
    onSecondaryContainer = OnDarkEmeraldContainer,
    tertiary = DarkSaffronTertiary,
    onTertiary = OnDarkSaffronTertiary,
    tertiaryContainer = DarkSaffronContainer,
    onTertiaryContainer = OnDarkSaffronContainer,
    background = ObsidianBackground,
    onBackground = OnObsidianBackground,
    surface = SlateSurface,
    onSurface = OnSlateSurface,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = OnSlateSurfaceVariant,
    outline = SlateOutline,
    outlineVariant = SlateOutlineVariant,
    error = DarkCrimsonError,
    onError = OnDarkCrimsonError,
    errorContainer = DarkCrimsonContainer,
    onErrorContainer = OnDarkCrimsonContainer
)

@Composable
fun VyaparTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalVyaparColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VyaparTypography,
            shapes = VyaparShapes,
            content = content
        )
    }
}
