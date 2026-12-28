package shop.fileboxbd.autobackup.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons drawn from the design files (24 x 24 grid, round stroke). */
object FbIcons {
    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0"

    private fun line(name: String, width: Float, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    val Tune = line("tune", 2f, "M4 7h9M19 7h1M4 17h1M11 17h9", circle(16f, 7f, 2.6f), circle(8f, 17f, 2.6f))
    val Home = line("home", 2.2f, "M3 9h18v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM5 9V6h14v3M10 13.5h4")
    val Search = line("search", 2f, circle(11f, 11f, 6.5f), "M16 16l4.5 4.5")
    val Chat = line("chat", 2f, "M5 4h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H10l-5 4v-4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM8 9.5h8M8 13h5")
    val Papers = line(
        "papers", 2f,
        "M5.5 5h13A2.5 2.5 0 0 1 21 7.5v9a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 16.5v-9A2.5 2.5 0 0 1 5.5 5z",
        circle(8.5f, 11f, 2f),
        "M5.8 15.8c.6-1.4 4.8-1.4 5.4 0M14.5 10h3.5M14.5 14h3.5",
    )
    val CheckCircle = line("check", 2.4f, circle(12f, 12f, 9.5f), "M7.8 12.4l2.8 2.8 5.6-6")
    val Info = line("info", 2.1f, circle(12f, 12f, 9.5f), "M12 11v5.5M12 7.6v.1")
}
