package io.github.rafaelvons.riff.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Sigil's own icons: thick lines and round corners on a 24 by 24 grid. The menus use Material's. */
object Glyphs {
    private val ink = SolidColor(Color.Black)

    /** [line] is only drawn around, [solid] is filled too, and [cut] is filled with holes where its shapes overlap. */
    private fun glyph(
        name: String, line: String? = null, solid: String? = null, cut: String? = null, width: Float = 2.2f, mirror: Boolean = false, w: Float = 24f, h: Float = 24f,
    ): ImageVector = ImageVector.Builder(name, w.dp, h.dp, w, h, autoMirror = mirror).apply {
        cut?.let { addPath(addPathNodes(it), PathFillType.EvenOdd, fill = ink) }
        solid?.let {
            addPath(addPathNodes(it), fill = ink, stroke = ink, strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        line?.let { addPath(addPathNodes(it), stroke = ink, strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build()

    private fun dot(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private const val LENS = "M15.5 15.5l5 5"
    private const val SHEET = "M10 3.5h7.5a3 3 0 0 1 3 3V14a3 3 0 0 1-3 3H10a3 3 0 0 1-3-3V6.5a3 3 0 0 1 3-3z"
    private const val SHEET_BEHIND = "M3.5 7.5V17A3.5 3.5 0 0 0 7 20.5h9.5"
    private const val NOTE = "M16.65 6.8V12a1.75 1.75 0 1 1-1.3-1.69V9.1l-2.5 0.65v3.35a1.75 1.75 0 1 1-1.3-1.69V7.95a0.6 0.6 0 0 1 0.45-0.58l3.9-1.15a0.6 0.6 0 0 1 0.75 0.58z"
    private const val HEART = "M12 20.2S3.5 15.3 3.5 9.2A4.7 4.7 0 0 1 12 6.5a4.7 4.7 0 0 1 8.5 2.7c0 6.1-8.5 11-8.5 11z"
    private const val LOOP = "M4 11V9.5A3.5 3.5 0 0 1 7.5 6H20M17.3 3.3 20 6l-2.7 2.7M20 13v1.5a3.5 3.5 0 0 1-3.5 3.5H4M6.7 20.7 4 18l2.7-2.7"

    val Home = glyph("Home", "M11 3.9 4.5 9.3A2.6 2.6 0 0 0 3.5 11.3V17.5a3 3 0 0 0 3 3H9V16a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v4.5h2.5a3 3 0 0 0 3-3v-6.2a2.6 2.6 0 0 0-1-2L13 3.9a1.6 1.6 0 0 0-2 0z", width = 2f)
    val HomeOn = glyph("HomeOn", cut = "M11 3.5 4 9.3a2.6 2.6 0 0 0-1 2V18a3 3 0 0 0 3 3h2.5a1 1 0 0 0 1-1v-3.7a1.5 1.5 0 0 1 1.5-1.5h2a1.5 1.5 0 0 1 1.5 1.5V20a1 1 0 0 0 1 1H18a3 3 0 0 0 3-3v-6.7a2.6 2.6 0 0 0-1-2l-7-5.8a1.6 1.6 0 0 0-2 0z")
    val Search = glyph("Search", dot(10.5f, 10.5f, 6.5f) + LENS)
    val SearchOn = glyph("SearchOn", dot(10.5f, 10.5f, 6.5f) + LENS, width = 3.1f)
    val Library = glyph("Library", SHEET + SHEET_BEHIND, cut = NOTE, width = 2f)
    val LibraryOn = glyph("LibraryOn", SHEET_BEHIND, cut = "M10 2.5h7.5a4 4 0 0 1 4 4V14a4 4 0 0 1-4 4H10a4 4 0 0 1-4-4V6.5a4 4 0 0 1 4-4z$NOTE", width = 2f)

    val Play = glyph("Play", solid = "M8 6v12l10-6z", width = 2.8f)
    val Pause = glyph("Pause", cut = "M7.3 4.5h1.2a1.7 1.7 0 0 1 1.7 1.7v11.6a1.7 1.7 0 0 1-1.7 1.7H7.3a1.7 1.7 0 0 1-1.7-1.7V6.2a1.7 1.7 0 0 1 1.7-1.7zM15.5 4.5h1.2a1.7 1.7 0 0 1 1.7 1.7v11.6a1.7 1.7 0 0 1-1.7 1.7h-1.2a1.7 1.7 0 0 1-1.7-1.7V6.2a1.7 1.7 0 0 1 1.7-1.7z")
    val Previous = glyph("Previous", solid = "M20 7.8v8.4L13.9 12zM11.2 7.8v8.4L5.1 12z")
    val Next = glyph("Next", solid = "M4 7.8v8.4l6.1-4.2zM12.8 7.8v8.4l6.1-4.2z")
    val Shuffle = glyph("Shuffle", "M3 7h3.2c1.5 0 2.8 0.7 3.7 1.9l4.2 6.2A4.5 4.5 0 0 0 17.8 17H21M3 17h3.2c1.5 0 2.8-0.7 3.7-1.9l0.5-0.8M13.6 9.7l0.5-0.8A4.5 4.5 0 0 1 17.8 7H21M18.5 4.3 21.2 7l-2.7 2.7M18.5 14.3l2.7 2.7-2.7 2.7")
    val Repeat = glyph("Repeat", LOOP)
    val RepeatOne = glyph("RepeatOne", LOOP + "M11.2 10.9l1.3-0.8v4.2")

    val Heart = glyph("Heart", HEART)
    val HeartOn = glyph("HeartOn", solid = HEART)
    val More = glyph("More", cut = dot(5.3f, 12f, 2.1f) + dot(12f, 12f, 2.1f) + dot(18.7f, 12f, 2.1f))
    val Lyrics = glyph("Lyrics", "M7 4h10a3.5 3.5 0 0 1 3.5 3.5v6A3.5 3.5 0 0 1 17 17h-4.5L8 20.5V17H7a3.5 3.5 0 0 1-3.5-3.5v-6A3.5 3.5 0 0 1 7 4zM8.5 9h7M8.5 12.5h4")
    val Queue = glyph("Queue", "M9 6h11M9 12h11M9 18h11M4 6h0.1M4 12h0.1M4 18h0.1")
    val Audio = glyph("Audio", "M6 4v5.6M6 14.4v5.6M12 4v9.6M12 18.4v1.6M18 4v2.6M18 11.4v8.6" + dot(6f, 12f, 2.4f) + dot(12f, 16f, 2.4f) + dot(18f, 9f, 2.4f))
    val FullScreen = glyph("FullScreen", "M4 9V6.5A2.5 2.5 0 0 1 6.5 4H9M15 4h2.5A2.5 2.5 0 0 1 20 6.5V9M20 15v2.5a2.5 2.5 0 0 1-2.5 2.5H15M9 20H6.5A2.5 2.5 0 0 1 4 17.5V15")

    val Down = glyph("Down", "m6 9.5 6 6 6-6", width = 2.4f)
    val Back = glyph("Back", "m15 5-7 7 7 7", width = 2.4f, mirror = true)
    val Forward = glyph("Forward", "m9 5 7 7-7 7", width = 2.4f, mirror = true)
    val Plus = glyph("Plus", "M12 5v14M5 12h14", width = 2.4f)
    val Close = glyph("Close", "m6 6 12 12M18 6 6 18", width = 2.4f)
    val Refresh = glyph("Refresh", "M20 12a8 8 0 1 1-2.5-5.8M20 3.5v4h-4")
    val Link = glyph("Link", "M10 14a4 4 0 0 0 5.7 0l3.6-3.6a4 4 0 0 0-5.7-5.7L12.5 5.8M14 10a4 4 0 0 0-5.7 0l-3.6 3.6a4 4 0 0 0 5.7 5.7l1.1-1.1")
    val Download = glyph("Download", "M12 4v11M7.5 11 12 15.5 16.5 11M5 20h14")
    val Folder = glyph("Folder", "M3.5 8A2.5 2.5 0 0 1 6 5.5h3.1l2.4 2.5H18a2.5 2.5 0 0 1 2.5 2.5V16.5A2.5 2.5 0 0 1 18 19H6a2.5 2.5 0 0 1-2.5-2.5z")
    val Phone = glyph("Phone", "M8.5 3h7A2.5 2.5 0 0 1 18 5.5v13a2.5 2.5 0 0 1-2.5 2.5h-7A2.5 2.5 0 0 1 6 18.5v-13A2.5 2.5 0 0 1 8.5 3zM11 17.5h2")
    val History = glyph("History", "M12 7.5V12l3 2M4 12a8 8 0 1 0 2.5-5.8M4 4v4h4")

    /** Drawings on the Sigil page. */
    val Faders = glyph(
        "Faders", "M14 4v30M14 52v28M41 4v12M41 34v46M68 4v40M68 62v18M95 4v18M95 40v40" + dot(14f, 43f, 8.5f) + dot(41f, 25f, 8.5f) + dot(68f, 53f, 8.5f) + dot(95f, 31f, 8.5f),
        width = 2.5f, w = 108f, h = 84f,
    )
    val Wave = glyph(
        "Wave", "M2 20v8M11 14v20M20 7v34M29 16v16M38 21v6M47 12v24M56 3v42M65 10v28M74 18v12M83 8v32M92 2v44M101 13v22M110 20v8M119 11v26M128 17v14M136 22v4",
        width = 3.5f, w = 138f, h = 48f,
    )
}
