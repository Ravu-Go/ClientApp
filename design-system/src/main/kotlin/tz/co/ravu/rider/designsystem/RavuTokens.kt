package tz.co.ravu.rider.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Ravu mobile foundation tokens.
 *
 * Source: Ravu design foundations and the ride-first Home board. Reference screens are 393 × 852.
 */
object RavuColors {
    val Navy = Color(0xFF040D35)
    val Ink = Color(0xFF111D38)
    val Blue = Color(0xFF315BFF)
    val Sky = Color(0xFF6BADFF)
    val Surface = Color(0xFFF5F7FC)
    val Gold = Color(0xFFC79839)

    // Supporting colours used across the driver designs.
    val Muted = Color(0xFF69758B)
    val Line = Color(0xFFE6EAF1)
    val Pale = Color(0xFFEFF3FF)
    val White = Color(0xFFFFFFFF)
    val Success = Color(0xFF117B56)
    val Error = Color(0xFFB33126)

    // Brand pattern fills (Ravu_Pattern-03) used at 32% opacity on navy cards.
    val PatternDeep = Color(0xFF0B3690)
    val PatternMid = Color(0xFF273ED1)
    val PatternLight = Color(0xFF4792FD)
}

/** 8dp scale with a 24dp screen inset. */
object RavuSpacing {
    val XXS = 4.dp
    val XS = 8.dp
    val S = 12.dp
    val M = 16.dp
    val L = 20.dp
    val XL = 24.dp
    val XXL = 32.dp
    val ScreenInset = 24.dp
}

object RavuRadius {
    val Field = 12.dp
    val Card = 16.dp
    val Button = 16.dp
    val Chip = 12.dp
}

object RavuSizes {
    /** Accessibility minimum for any touch target. */
    val MinTouchTarget = 48.dp
    /** Primary controls on Home are 60dp; foundations propose 56–64dp. */
    val PrimaryButton = 60.dp
    val ShortcutHeight = 56.dp
    val IconSmall = 20.dp
    val Icon = 24.dp
}
