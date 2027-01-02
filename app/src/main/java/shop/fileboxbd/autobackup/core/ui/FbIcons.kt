package shop.fileboxbd.autobackup.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons drawn from the design (24 x 24 grid, round stroke). */
object FbIcons {
    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0"

    private fun box(x: Float, y: Float, w: Float, h: Float, r: Float) =
        "M${x + r},${y}H${x + w - r}a$r,$r 0 0 1 $r,${r}V${y + h - r}a$r,$r 0 0 1 ${-r},${r}H${x + r}a$r,$r 0 0 1 ${-r},${-r}V${y + r}a$r,$r 0 0 1 $r,${-r}z"

    private fun make(name: String, width: Float, fill: Boolean, paths: Array<out String>): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = if (fill) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    private fun line(name: String, width: Float, vararg paths: String) = make(name, width, false, paths)
    private fun solid(name: String, vararg paths: String) = make(name, 1f, true, paths)

    val Home = line("home", 2.2f, "M4 11l8-7 8 7v8a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 19zM9.5 20v-6h5v6")
    val Image = line("image", 2f, box(3f, 4f, 18f, 16f, 3.5f), circle(8.5f, 9.5f, 1.8f), "M4 18l5-5 3.5 3 3.5-4 4.5 5")
    val Chat = line("chat", 2f, "M12 4a8 8 0 0 0-6.9 12L4 20l4.2-1A8 8 0 1 0 12 4z")
    val Folder = line("folder", 2f, "M3 7a2 2 0 0 1 2-2h4l2.5 2.5H19a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val Grid = line("grid", 2f, box(4f, 4f, 6.5f, 6.5f, 2f), box(13.5f, 4f, 6.5f, 6.5f, 2f), box(4f, 13.5f, 6.5f, 6.5f, 2f), box(13.5f, 13.5f, 6.5f, 6.5f, 2f))
    val Search = line("search", 2.1f, circle(11f, 11f, 6.5f), "M16 16l4.5 4.5")
    val Tune = line("tune", 2f, "M4 7h9M19 7h1M4 17h1M11 17h9", circle(16f, 7f, 2.6f), circle(8f, 17f, 2.6f))
    val Back = line("back", 2.3f, "M15 5l-7 7 7 7")
    val Next = line("next", 2.4f, "M9 5l7 7-7 7")
    val Plus = line("plus", 2.4f, "M12 5v14M5 12h14")
    val Minus = line("minus", 2.6f, "M5 12h14")
    val Close = line("close", 2.3f, "M6 6l12 12M18 6L6 18")
    val Tick = line("tick", 3.2f, "M5 12.5l4.5 4.5L19 7.5")
    val CheckCircle = line("check", 2.3f, circle(12f, 12f, 9.5f), "M7.8 12.4l2.8 2.8 5.6-6")
    val Info = line("info", 2.1f, circle(12f, 12f, 9.5f), "M12 11v5.5M12 7.6v.1")
    val Warn = line("warn", 2f, "M12 3.5L2.5 20h19zM12 10v4.5M12 17.4h.01")
    val Lock = line("lock", 2f, box(5f, 10.5f, 14f, 10f, 2.5f), "M8 10.5V7.5a4 4 0 0 1 8 0v3")
    val Phone = line("phone", 2f, box(6f, 2f, 12f, 20f, 3f), "M11 18.5h2")
    val Cloud = line("cloud", 2f, "M7 18.5a4.5 4.5 0 0 1-.5-9 6 6 0 0 1 11.5 1.5 3.8 3.8 0 0 1-.5 7.5z")
    val Plane = line("plane", 2f, "M21 4L3 11l6 2.5L11.5 20 21 4zM9 13.5L21 4")
    val Camera = line("camera", 2f, "M4 8h3l1.6-2.5h6.8L17 8h3a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z", circle(12f, 13f, 3.4f))
    val Screenshot = line("screenshot", 2f, "M8 3H5a2 2 0 0 0-2 2v3M16 3h3a2 2 0 0 1 2 2v3M8 21H5a2 2 0 0 1-2-2v-3M16 21h3a2 2 0 0 0 2-2v-3")
    val Doc = line("doc", 2f, "M7 3h7l4 4v13a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zM14 3v4h4M9 12h6M9 16h6")
    val Papers = line("papers", 2f, box(3f, 5f, 18f, 14f, 2.5f), circle(8.5f, 11f, 2f), "M5.8 15.8c.6-1.4 4.8-1.4 5.4 0M14.5 10h3.5M14.5 14h3.5")
    val Film = line("film", 2f, box(3f, 5f, 18f, 14f, 2.5f), "M10 9.2v5.6l5-2.8z")
    val Play = solid("play", "M8 5.5v13l10.5-6.5z")
    val PauseSolid = solid("pause", "M7 5h3v14H7zM14 5h3v14h-3z")
    val Pause = line("pause-line", 2.8f, "M9 5v14M15 5v14")
    val Music = line("music", 2f, "M9 18V6l10-2v12", circle(6.5f, 18f, 2.5f), circle(16.5f, 16f, 2.5f))
    val Mic = line("mic", 2f, box(9f, 3f, 6f, 11f, 3f), "M5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3")
    val Down = line("down", 2.1f, "M12 4v11M7 11l5 5 5-5M5 20h14")
    val Up = line("up", 2.1f, "M12 20V9M7.5 13L12 8.5l4.5 4.5M5 4h14")
    val Sync = line("sync", 2.3f, "M19.5 8A8.5 8.5 0 0 0 4 10M4.5 16A8.5 8.5 0 0 0 20 14M20 4v4.5h-4.5M4 20v-4.5h4.5")
    val Pie = line("pie", 2f, "M11 4a8.5 8.5 0 1 0 9 9h-9zM15 3.5A8.5 8.5 0 0 1 20.5 9H15z")
    val Apps = line("apps", 2f, box(4f, 4f, 7f, 7f, 2f), box(13f, 13f, 7f, 7f, 2f), "M16.5 4v7M13 7.5h7M4 16.5h7M7.5 13v7")
    val Trash = line("trash", 2f, "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13")
    val Star = line("star", 2f, "M12 4l2.5 5.2 5.5.8-4 4 1 5.7-5-2.7-5 2.7 1-5.7-4-4 5.5-.8z")
    val StarSolid = solid("star-solid", "M12 4l2.5 5.2 5.5.8-4 4 1 5.7-5-2.7-5 2.7 1-5.7-4-4 5.5-.8z")
    val Clock = line("clock", 2.1f, circle(12f, 12f, 8.5f), "M12 7.5V12l3 2")
    val Link = line("link", 2f, "M10 14a4 4 0 0 0 6 .4l3-3a4 4 0 0 0-5.7-5.7L12 7M14 10a4 4 0 0 0-6-.4l-3 3a4 4 0 0 0 5.7 5.7L12 17")
    val Key = line("key", 2f, circle(8f, 15f, 4f), "M11 12l8-8M16 7l2.5 2.5")
    val Mail = line("mail", 2f, box(3f, 5f, 18f, 14f, 3f), "M4 7.5l8 6 8-6")
    val Wifi = line("wifi", 2.1f, "M3 9.5a13 13 0 0 1 18 0M6.5 13a8 8 0 0 1 11 0M10 16.5a3 3 0 0 1 4 0")
    val Battery = line("battery", 2f, box(3f, 7.5f, 15f, 9f, 2.5f), "M21 11v2M11 9.5l-2 3h3l-2 3")
    val Signal = line("signal", 2.2f, "M5 19v-4M10 19v-7M15 19V9M20 19V5")
    val Shield = line("shield", 2f, "M12 3l7.5 3v5.5c0 4.5-3 8-7.5 9.5-4.5-1.5-7.5-5-7.5-9.5V6zM8.5 12l2.5 2.5 4.5-5")
    val Undo = line("undo", 2f, "M5 9h9a5 5 0 0 1 0 10H9M8.5 5L4.5 9l4 4")
    val Copy = line("copy", 2f, box(8f, 8f, 12f, 12f, 3f), "M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2")
    val Bolt = line("bolt", 2f, "M13 3L5 14h6l-1 7 8-11h-6z")
    val Zip = line("zip", 2f, "M6 3h12v18H6zM12 3v3M12 8v2M12 12v2M10.5 16h3v2.5h-3z")
    val Share = line("share", 2.1f, "M12 15V4M8 7.5L12 3.5l4 4M5 12v6a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6")
    val Bell = line("bell", 2f, "M6 16v-5a6 6 0 0 1 12 0v5l1.5 2h-15zM10 20.5h4")
    val Finger = line("finger", 1.9f, "M7 18c1-2 1.2-4 1.2-6a3.8 3.8 0 0 1 7.6 0c0 3-.3 5.5-1.3 8M12 12c0 3-.5 6-1.8 8.5M5 14.5c.3-1 .3-2 .3-3A6.7 6.7 0 0 1 17 7M18.7 11c.1 2 0 4-.4 6")
    val Erase = line("erase", 2f, "M9 5h11v14H9l-6-7zM12 9.5l5 5M17 9.5l-5 5")
    val Globe = line("globe", 2f, circle(12f, 12f, 8.5f), "M3.5 12h17M12 3.5c5 5 5 12 0 17M12 3.5c-5 5-5 12 0 17")
    val Out = line("out", 2f, "M14 4H6a1 1 0 0 0-1 1v14a1 1 0 0 0 1 1h8M10 12h11M17.5 8.5L21 12l-3.5 3.5")
    val Sd = line("sd", 2f, "M7 3h9l3 3v13a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM9 6v3M12 6v3M15 7v2")
    val Box = line("box", 2f, "M3 9h18v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM5 9V6h14v3M10 13.5h4")
}
