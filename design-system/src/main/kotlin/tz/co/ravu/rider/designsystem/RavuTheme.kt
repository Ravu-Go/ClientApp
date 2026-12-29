package tz.co.ravu.rider.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val colors = lightColorScheme(
    primary = RavuColors.Navy,
    onPrimary = RavuColors.White,
    secondary = RavuColors.Blue,
    onSecondary = RavuColors.White,
    background = RavuColors.White,
    onBackground = RavuColors.Ink,
    surface = RavuColors.White,
    onSurface = RavuColors.Ink,
    surfaceVariant = RavuColors.Surface,
    onSurfaceVariant = RavuColors.Muted,
    outline = RavuColors.Line,
    error = RavuColors.Error,
    onError = RavuColors.White,
)

private val typography = Typography(
    headlineLarge = RavuType.Heading,
    headlineMedium = RavuType.ScreenTitle,
    titleLarge = RavuType.Title,
    titleMedium = RavuType.Section,
    bodyLarge = RavuType.Body,
    bodyMedium = RavuType.Supporting,
    labelLarge = RavuType.Button,
    labelMedium = RavuType.Label,
)

/**
 * Ravu's light theme. Material 3 supplies behaviour (ripples, semantics), while
 * every Ravu component sets its own colours and type so default widget styles
 * cannot drift the design.
 */
@Composable
fun RavuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
