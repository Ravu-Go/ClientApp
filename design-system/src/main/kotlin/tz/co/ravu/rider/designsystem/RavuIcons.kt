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

    val ArrowBack = icon("arrow-back", "M19 12H5m7-7-7 7 7 7")
    val Phone = icon("phone", "M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2Z", "M11 18h2")
    val Mail = icon("mail", "M3 5h18v14H3Z", "m3 6 9 7 9-7")
    val Bookmark = icon("bookmark", "M6 3h12v18l-6-4-6 4Z")
    val Bell = icon("bell", "M18 8a6 6 0 0 0-12 0v6l-2 3h16l-2-3ZM10 21h4")
    val Help = icon("help", circle(12f, 12f, 9f), "M9 9a3 3 0 1 1 5 2c-1 1-2 1-2 3m0 3h.01")
    val Gift = icon("gift", "M3 9h18v4H3Zm2 4v8h14v-8M12 9v12M12 9c-7 0-7-6-4-6 2 0 4 6 4 6Zm0 0c7 0 7-6 4-6-2 0-4 6-4 6Z")
    val Camera = icon("camera", "M4 6h4l2-3h4l2 3h4a2 2 0 0 1 2 2v11H2V8a2 2 0 0 1 2-2Z", circle(12f, 12f, 4f))
    val Google = icon("google", "M20 12h-8m8-2v2a8 8 0 1 1-2-6")
    val Apple = icon("apple", "M12 7c-5-5-12 1-8 8 1 3 4 7 8 5 4 2 7-2 8-5-4-1-4-6-1-8-3-1-5-1-7 0Zm0-1c0-3 2-5 5-5")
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
