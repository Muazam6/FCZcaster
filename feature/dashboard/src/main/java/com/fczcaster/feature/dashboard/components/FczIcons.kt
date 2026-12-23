package com.fczcaster.feature.dashboard.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's own thin, round-ended line icons (24 x 24). Play, Pause and Stop are solid. */
object FczIcons {
    private fun line(name: String, path: String): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        ).build()
    }

    private fun solid(name: String, path: String): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build()
    }

    val Play by solid("Play", "M7 4.5v15a1 1 0 0 0 1.5 .9l12-7.5a1 1 0 0 0 0-1.8l-12-7.5A1 1 0 0 0 7 4.5z")
    val Pause by solid("Pause", "M6.5 4h2a1.5 1.5 0 0 1 1.5 1.5v13a1.5 1.5 0 0 1-1.5 1.5h-2A1.5 1.5 0 0 1 5 18.5v-13A1.5 1.5 0 0 1 6.5 4zM15.5 4h2A1.5 1.5 0 0 1 19 5.5v13a1.5 1.5 0 0 1-1.5 1.5h-2a1.5 1.5 0 0 1-1.5-1.5v-13A1.5 1.5 0 0 1 15.5 4z")
    val Stop by solid("Stop", "M7.5 5.5h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z")
    val Radio by line("Radio", "M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M7.8 16.2a6 6 0 0 1 0-8.4M16.2 7.8a6 6 0 0 1 0 8.4M4.9 19.1a10 10 0 0 1 0-14.2M19.1 4.9a10 10 0 0 1 0 14.2")
    val Music by line("Music", "M9 18V5l11-2v13M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M14 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")
    val Mixer by line("Mixer", "M5 21v-7M5 10V3M12 21v-9M12 8V3M19 21v-5M19 12V3M2 14h6M9 8h6M16 16h6")
    val Setup by line("Setup", "M4 7h9.5M18.5 7H20M4 17h1.5M10.500 17H20M13.5 7a2.500 2.500 0 1 0 5 0a2.500 2.500 0 1 0 -5 0M5.500 17a2.500 2.500 0 1 0 5 0a2.500 2.500 0 1 0 -5 0")
    val Previous by line("Previous", "M19 5v14L9 12zM6 5v14")
    val Next by line("Next", "M5 5v14l10-7zM18 5v14")
    val Repeat by line("Repeat", "M17 2l4 4-4 4M3 11V9a3 3 0 0 1 3-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 0 1-3 3H3")
    val RepeatOne by line("RepeatOne", "M17 2l4 4-4 4M3 11V9a3 3 0 0 1 3-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 0 1-3 3H3M11 10l1.5-1v6")
    val Shuffle by line("Shuffle", "M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5")
    val Mic by line("Mic", "M12 2a3 3 0 0 1 3 3v6a3 3 0 0 1-6 0V5a3 3 0 0 1 3-3zM5 11a7 7 0 0 0 14 0M12 18v4")
    val MicOff by line("MicOff", "M9 9v2a3 3 0 0 0 5 2.2M15 9V5a3 3 0 0 0-5.7-1.2M5 11a7 7 0 0 0 11 5.7M19 11a7 7 0 0 1-.6 2.8M12 18v4M3 3l18 18")
    val Grip by line("Grip", "M5 9h14M5 15h14")
    val Check by line("Check", "M5 13l4 4L19 7")
    val Back by line("Back", "M15 5l-7 7 7 7")
    val Forward by line("Forward", "M9 5l7 7-7 7")
    val Close by line("Close", "M6 6l12 12M18 6L6 18")
    val Plus by line("Plus", "M12 5v14M5 12h14")
    val More by solid("More", "M10.2 5a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0M10.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0M10.2 19a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0")
    val Server by line("Server", "M5 4h14a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM5 13h14a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2zM7 7.500h.01M7 16.500h.01")
    val Wave by line("Wave", "M3 12h3l3-8 5 16 3-8h4")
    val Palette by line("Palette", "M12 3a9 9 0 1 0 0 18c2 0 2-1.500 1-2.500s0-2.500 2-2.500h2a4 4 0 0 0 4-4c0-5-4-9-9-9zM8 9h.01M12 7h.01M16 9h.01M7 13h.01")
    val Help by line("Help", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M9.500 9a2.500 2.500 0 1 1 3.500 2.500c-1 .5-1 1-1 2M12 17h.01")
    val Info by line("Info", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 11v6M12 7h.01")
    val Alert by line("Alert", "M12 4L2.500 20h19zM12 10v4M12 17h.01")
    val Person by line("Person", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M4 21a8 8 0 0 1 16 0")
    val PersonAdd by line("PersonAdd", "M5 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M2 21a7 7 0 0 1 14 0M19 8v6M16 11h6")
    val PersonRemove by line("PersonRemove", "M5 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M2 21a7 7 0 0 1 14 0M16 11h6")
    val ListAdd by line("ListAdd", "M4 6h14M4 12h9M4 18h6M17 14v6M14 17h6")
    val Select by line("Select", "M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM8 12l3 3 5-6")
    val Speaker by line("Speaker", "M11 5L6 9H3v6h3l5 4zM15.500 8.500a5 5 0 0 1 0 7M18.500 5.500a9 9 0 0 1 0 13")
    val SpeakerOff by line("SpeakerOff", "M11 5L6 9H3v6h3l5 4zM16 9l5 6M21 9l-5 6")
    val Eye by line("Eye", "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")
    val EyeOff by line("EyeOff", "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M4 4l16 16")
    val Share by line("Share", "M12 15V3M8 7l4-4 4 4M5 12v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-7")
    val Search by line("Search", "M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M21 21l-4.500-4.500")
    val Camera by line("Camera", "M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1zM8.500 13.500a3.500 3.500 0 1 0 7 0a3.500 3.500 0 1 0 -7 0")
    val Lock by line("Lock", "M7 11h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2zM8 11V7a4 4 0 0 1 8 0v4")
    val Folder by line("Folder", "M3 6a1 1 0 0 1 1-1h5l2 3h9a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z")
    val Record by line("Record", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M9.500 12a2.500 2.500 0 1 0 5 0a2.500 2.500 0 1 0 -5 0")
    val Trash by line("Trash", "M4 7h16M9 7V4h6v3M6 7l1 14h10l1-14M10 11v6M14 11v6")
    val OpenOut by line("OpenOut", "M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5")
}
