package tz.co.ravu.rider.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Outline icons on a 24-unit grid with a 1.8 stroke, as used in the Ravu mobile design
 * sources. Tinted by the caller through `Icon(tint = …)`.
 */
object RavuIcons {
    private fun icon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = PathParser().parsePathString(d).toNodes(),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    val Clock = icon("clock", circle(12f, 12f, 9f), "M12 7v5l3 2")
    val Check = icon("check", "m20 6-11 11-5-5")
    val Alert = icon("alert", "m12 3 10 18H2Z", "M12 9v5", "M12 17h.01")
    val Document = icon("doc", "M14 2H5v20h14V7Z", "M14 2v5h5M8 12h8M8 16h6")
    val Person = icon("user", circle(12f, 8f, 4f), "M4 21v-2a6 6 0 0 1 6-6h4a6 6 0 0 1 6 6v2")
    val ArrowRight = icon("arrow", "M5 12h14m-7-7 7 7-7 7")
    val Chevron = icon("chevron", "m9 5 7 7-7 7")
    val Home = icon("home", "m3 10 9-7 9 7v11h-6v-7H9v7H3Z")
    val Car = icon(
        "car",
        "M5 17H3v-6l2-6h14l2 6v6h-2M5 17h14M3 11h18M6 17v3M18 17v3",
        circle(7f, 14f, 1f),
        circle(17f, 14f, 1f),
    )
    val Market = icon(
        "market",
        "M3 9h18L19 3H5ZM4 10v11h16V10M9 21v-7h6v7M3 9a3 3 0 0 0 6 0 3 3 0 0 0 6 0 3 3 0 0 0 6 0",
    )
    val Account = icon("account", circle(12f, 8f, 4f), "M4 21v-2a8 6 0 0 1 16 0v2")
    val Shield = icon("shield", "m12 2 8 3v6c0 6-8 11-8 11S4 17 4 11V5Z", "m8 12 3 3 5-5")
}
