package com.skullcreak.darby.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
    primary = DarbyPrimaryLight,
    onPrimary = DarbyOnPrimaryLight,
    primaryContainer = DarbyPrimaryContainerLight,
    onPrimaryContainer = DarbyOnPrimaryContainerLight,
    secondary = DarbySecondaryLight,
    onSecondary = DarbyOnSecondaryLight,
    secondaryContainer = DarbySecondaryContainerLight,
    onSecondaryContainer = DarbyOnSecondaryContainerLight,
    tertiary = DarbyTertiaryLight,
    onTertiary = DarbyOnTertiaryLight,
    tertiaryContainer = DarbyTertiaryContainerLight,
    onTertiaryContainer = DarbyOnTertiaryContainerLight,
    background = DarbyBackgroundLight,
    onBackground = DarbyOnBackgroundLight,
    surface = DarbySurfaceLight,
    onSurface = DarbyOnSurfaceLight,
    surfaceVariant = DarbySurfaceVariantLight,
    onSurfaceVariant = DarbyOnSurfaceVariantLight,
    outline = DarbyOutlineLight,
    outlineVariant = DarbyOutlineVariantLight,
    error = DarbyErrorLight,
    onError = DarbyOnErrorLight,
    errorContainer = DarbyErrorContainerLight,
    onErrorContainer = DarbyOnErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = DarbyPrimaryDark,
    onPrimary = DarbyOnPrimaryDark,
    primaryContainer = DarbyPrimaryContainerDark,
    onPrimaryContainer = DarbyOnPrimaryContainerDark,
    secondary = DarbySecondaryDark,
    onSecondary = DarbyOnSecondaryDark,
    secondaryContainer = DarbySecondaryContainerDark,
    onSecondaryContainer = DarbyOnSecondaryContainerDark,
    tertiary = DarbyTertiaryDark,
    onTertiary = DarbyOnTertiaryDark,
    tertiaryContainer = DarbyTertiaryContainerDark,
    onTertiaryContainer = DarbyOnTertiaryContainerDark,
    background = DarbyBackgroundDark,
    onBackground = DarbyOnBackgroundDark,
    surface = DarbySurfaceDark,
    onSurface = DarbyOnSurfaceDark,
    surfaceVariant = DarbySurfaceVariantDark,
    onSurfaceVariant = DarbyOnSurfaceVariantDark,
    outline = DarbyOutlineDark,
    outlineVariant = DarbyOutlineVariantDark,
    error = DarbyErrorDark,
    onError = DarbyOnErrorDark,
    errorContainer = DarbyErrorContainerDark,
    onErrorContainer = DarbyOnErrorContainerDark
)

@Composable
fun DarbyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DarbyTypography,
        content = content
    )
}
