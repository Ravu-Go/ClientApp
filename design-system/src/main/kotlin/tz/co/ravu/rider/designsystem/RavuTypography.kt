package tz.co.ravu.rider.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/**
 * Ravu mobile type scale. Foundations define heading 32/40, title 24/32, body 18/28 and
 * supporting 16/24; the Home sizes below were measured from the Work-first Home frames.
 */
object RavuType {
    private fun style(size: Int, line: Int, weight: FontWeight) =
        TextStyle(fontFamily = Inter, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

    val Heading = style(32, 40, FontWeight.Bold)
    val ScreenTitle = style(26, 32, FontWeight.Bold)
    val Title = style(24, 32, FontWeight.Bold)
    val CardTitle = style(24, 28, FontWeight.Bold)
    val StatNumber = style(26, 32, FontWeight.Bold)
    val ButtonLarge = style(22, 28, FontWeight.Bold)
    val StatValue = style(22, 32, FontWeight.Bold)
    val Section = style(20, 28, FontWeight.Bold)
    val Body = style(18, 28, FontWeight.Normal)
    val Emphasis = style(18, 24, FontWeight.Bold)
    val Button = style(18, 24, FontWeight.Bold)
    val Supporting = style(16, 24, FontWeight.Normal)
    val Label = style(16, 24, FontWeight.Bold)
    val Tag = style(13, 16, FontWeight.Bold)
}
