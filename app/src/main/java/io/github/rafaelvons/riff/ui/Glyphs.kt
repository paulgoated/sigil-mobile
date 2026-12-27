package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Sigil's own icons: thin lines on a 24 by 24 grid. */
object Glyphs {
    private val ink = SolidColor(Color.Black)

    /** [line] is only drawn around, [solid] is filled too, and [bold] is a line that's [width] wide. */
    private fun glyph(name: String, line: String? = null, solid: String? = null, bold: String? = null, width: Float = 1.75f, mirror: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).apply {
            fun draw(path: String?, wide: Float, filled: Boolean = false) {
                if (path != null) addPath(
                    addPathNodes(path), fill = if (filled) ink else null, stroke = ink, strokeLineWidth = wide, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
            draw(line, 1.75f)
            draw(solid, 1.75f, filled = true)
            draw(bold, width)
        }.build()

    val Home = glyph("Home", "M4 10.5 12 4l8 6.5V20h-5.5v-5.5h-5V20H4z")
    val Search = glyph("Search", "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0zM16 16l4.5 4.5")
    val Library = glyph("Library", "M5 4v16M9.5 4v16M14 4.5l5.5 15")
    val Play = glyph("Play", solid = "M7.5 5v14l11-7z")
    val Pause = glyph("Pause", bold = "M8 5.5v13M16 5.5v13", width = 3.5f)
    val Previous = glyph("Previous", solid = "M18.5 6v12l-9-6z", bold = "M6 6v12", width = 2.5f)
    val Next = glyph("Next", solid = "M5.5 6v12l9-6z", bold = "M18 6v12", width = 2.5f)
    val Shuffle = glyph("Shuffle", "M3 7h4l9 10h5M3 17h4l2.5-2.8M13.5 9.8 16 7h5M18.5 4.5 21 7l-2.5 2.5M18.5 14.5 21 17l-2.5 2.5")
    val Repeat = glyph("Repeat", "M4 11V9a2.5 2.5 0 0 1 2.5-2.5H20M17 3.5l3 3-3 3M20 13v2a2.5 2.5 0 0 1-2.5 2.5H4M7 20.5l-3-3 3-3")
    val RepeatOne = glyph("RepeatOne", "M4 11V9a2.5 2.5 0 0 1 2.5-2.5H20M17 3.5l3 3-3 3M20 13v2a2.5 2.5 0 0 1-2.5 2.5H4M7 20.5l-3-3 3-3M12 10v4.5")
    val Heart = glyph("Heart", "M12 20S4 15 4 9.3A4.3 4.3 0 0 1 12 7a4.3 4.3 0 0 1 8 2.3C20 15 12 20 12 20z")
    val HeartOn = glyph("HeartOn", solid = "M12 20S4 15 4 9.3A4.3 4.3 0 0 1 12 7a4.3 4.3 0 0 1 8 2.3C20 15 12 20 12 20z")
    val More = glyph("More", bold = "M5.5 12h0.01M12 12h0.01M18.5 12h0.01", width = 3f)
    val Lyrics = glyph("Lyrics", "M4 6h16M4 11h11M4 16h14M4 21h7", mirror = true)
    val Queue = glyph("Queue", "M9 6h11M9 12h11M9 18h11M4.5 6h0.01M4.5 12h0.01M4.5 18h0.01", mirror = true)
    val Audio = glyph("Audio", "M6 4v5M6 13v7M12 4v9M12 17v3M18 4v2M18 10v10M4 11a2 2 0 1 0 4 0a2 2 0 1 0 -4 0zM10 15a2 2 0 1 0 4 0a2 2 0 1 0 -4 0zM16 8a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z")
    val FullScreen = glyph("FullScreen", "M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5")
    val Down = glyph("Down", "m6 9 6 6 6-6")
    val Back = glyph("Back", "m14.5 5.5-6.5 6.5 6.5 6.5", mirror = true)
    val Forward = glyph("Forward", "m9.5 5.5 6.5 6.5-6.5 6.5", mirror = true)
    val Plus = glyph("Plus", "M12 5v14M5 12h14")
    val Close = glyph("Close", "m6 6 12 12M18 6 6 18")
    val Check = glyph("Check", "m5 12.5 4.5 4.5L19 7.5")
    val Refresh = glyph("Refresh", "M20 12a8 8 0 1 1-2.5-5.8M20 3.5V8h-4.5")
    val Link = glyph("Link", "M10 14a4 4 0 0 0 5.7 0l3.1-3.1a4 4 0 0 0-5.7-5.7L12 6.3M14 10a4 4 0 0 0-5.7 0l-3.1 3.1a4 4 0 0 0 5.7 5.7l1.1-1.1")
    val Download = glyph("Download", "M12 4v11M7.5 11l4.5 4.5 4.5-4.5M5 20h14")
    val Downloaded = glyph("Downloaded", "m6 9 4 4 8-8M5 20h14")
    val Folder = glyph("Folder", "M3.5 6.5h6l2 2.5h9v10h-17z")
    val Phone = glyph("Phone", "M9 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-6a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2zM11 18h2")
    val History = glyph("History", "M4 12a8 8 0 1 0 2.5-5.8L4 8.5M4 4v4.5h4.5M12 8v4.5l3 2")
    val AddToQueue = glyph("AddToQueue", "M4 6h16M4 11h16M4 16h9M17 14v6M14 17h6", mirror = true)
    val AddToList = glyph("AddToList", "M4 6h12M4 11h12M4 16h7M17.5 13.5v7M14 17h7", mirror = true)
    val PlayNext = glyph("PlayNext", "M4 6h9M4 11h9M4 16h16M4 21h16M17 3.5 21 7l-4 3.5z", mirror = true)
    val Edit = glyph("Edit", "M4 20h4L19 9l-4-4L4 16z")
    val Trash = glyph("Trash", "M5 7h14M10 4h4M7 7l1 13h8l1-13")
    val Undo = glyph("Undo", "M8 5 4 9l4 4M4 9h10a5.5 5.5 0 0 1 0 11H9", mirror = true)
    val Image = glyph("Image", "M6 5h12a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2zM4 16l5-5 4 4 2.5-2.5L20 17M15.5 9h0.01")
    val Wave = glyph("Wave", "M4 10v4M8 7v10M12 4v16M16 8v8M20 10.5v3")
    val Palette = glyph("Palette", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z", solid = "M12 3.5a8.5 8.5 0 0 1 0 17z")
    val Moon = glyph("Moon", "M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z")
    val Globe = glyph("Globe", "M4 6h9M8.5 4v2M11 6c-1 4-3.5 7-7 8.5M6 9c1 2.5 3 4.5 6 5.5M12 20l4-10 4 10M13.5 17h5")
    val Cloud = glyph("Cloud", "M7 18.5a4 4 0 0 1-0.5-8 5.5 5.5 0 0 1 10.5-1.3 4.7 4.7 0 0 1 0 9.3z")
}
