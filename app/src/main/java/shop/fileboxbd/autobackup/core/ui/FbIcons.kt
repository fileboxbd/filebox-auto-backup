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
    val Back = line("back", 2.2f, "M15 5l-7 7 7 7")
    val Next = line("next", 2.2f, "M9 5l7 7-7 7")
    val Lock = line("lock", 2f, "M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3")
    val Plus = line("plus", 2.2f, "M12 5v14M5 12h14")
    val Folder = line("folder", 2f, "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val Phone = line("phone", 2f, "M8 3h8a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 16 21H8a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 8 3zM11 18h2")
    val Camera = line("camera", 2f, "M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z", circle(12f, 13f, 3.6f))
    val Screenshot = line("screenshot", 2f, "M7 3h10a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 17 21H7a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 7 3zM9 8V6.5h2M15 6.5h0M13 6.5h2V8M9 15v1.5h2M15 15v1.5h-2")
    val Doc = line("doc", 2f, "M7 3h7l5 5v12a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zM14 3v5h5M9 13h6M9 17h6")
    val Play = line("play", 2f, "M9 7l8 5-8 5z")
    val Music = line("music", 2f, "M9 18V6l10-2v12", circle(6.5f, 18f, 2.5f), circle(16.5f, 16f, 2.5f))
    val Image = line("image", 2f, "M4 5h16v14H4zM4 16l5-5 4 4 2-2 5 5", circle(15.5f, 9f, 1.5f))
    val Info = line("info", 2.1f, circle(12f, 12f, 9.5f), "M12 11v5.5M12 7.6v.1")
}
