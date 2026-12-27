package app.wiis.designsystem

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser

/*
 * The console drawings: original line drawings (no makers' logos) on a 24-unit grid, one for each
 * console. The strings are CONSOLE_ART and CONSOLE_DETAIL of design/workbench.html, unchanged
 * (ConsoleArtTest fails on any difference). W2 and W3 are the detail and button line widths.
 */

/** The simple drawings, for anything under 28 dp (the corner tabs). */
internal val CONSOLE_ART: Map<String, String> = mapOf(
    "nds" to """<rect x="4.6" y="2.3" width="14.8" height="8" rx="1.6"/><rect x="3" y="12.8" width="18" height="8.9" rx="2"/><path d="M9.6 15.8h4.8v2.9H9.6zM6.3 17.2h.01M17.7 17.2h.01"/>""",
    "n3ds" to """<path d="M3.8 2.5h16.4a1.6 1.6 0 0 1 1.6 1.6v6H2.2v-6a1.6 1.6 0 0 1 1.6-1.6z"/><path d="M2.2 13.2h19.6v5.1a3.2 3.2 0 0 1-3.2 3.2H5.4a3.2 3.2 0 0 1-3.2-3.2z"/><circle cx="7.4" cy="17.3" r="1.5"/><path d="M16.8 17.3h.01"/>""",
    "gb" to """<path d="M7 2.5h10a1.3 1.3 0 0 1 1.3 1.3v12.9a4.8 4.8 0 0 1-4.8 4.8H7a1.3 1.3 0 0 1-1.3-1.3V3.8A1.3 1.3 0 0 1 7 2.5z"/><path d="M9.2 6h5.6v4.8H9.2zM9.4 16h.01M14.4 14.8h.01"/>""",
    "gbc" to """<path d="M8.2 2.5h7.6a2.2 2.2 0 0 1 2.2 2.2v11.6c0 3-2.6 5.2-6 5.2s-6-2.2-6-5.2V4.7a2.2 2.2 0 0 1 2.2-2.2z"/><path d="M6.2 11.6h11.6M10 15.6h.01M14.2 15.6h.01"/>""",
    "gba" to """<path d="M6.2 6.5h11.6c2.4 0 4 1.9 4 4.3 0 3.6-1.5 6.7-4.3 6.7h-11c-2.8 0-4.3-3.1-4.3-6.7 0-2.4 1.6-4.3 4-4.3z"/><path d="M9 10.2h6v3.9H9z"/>""",
    "psp" to """<rect x="1.8" y="7" width="20.4" height="10" rx="5"/><path d="M7 7v10M17 7v10"/>""",
    "switch" to """<path d="M7 5.5h10v13H7zM7 5.5H5.3a3 3 0 0 0-3 3v7a3 3 0 0 0 3 3H7M17 5.5h1.7a3 3 0 0 1 3 3v7a3 3 0 0 1-3 3H17"/>""",
    "nes" to """<rect x="1.8" y="7" width="20.4" height="10" rx="1.2"/><path d="M4.9 12h3.6M6.7 10.2v3.6M14.2 13h.01M18.2 13h.01"/>""",
    "snes" to """<path d="M7 7h10a5 5 0 1 1-3.6 8.5h-2.8A5 5 0 1 1 7 7z"/><path d="M5.4 12h3.2M7 10.4v3.2M15.5 12h.01M18.5 12h.01"/>""",
    "n64" to """<path d="M5.2 4.6c4.4-1 9.2-1 13.6 0 2.5.6 3.9 2.6 3.7 5.2l-.5 6.6a1.9 1.9 0 0 1-3.7.2l-1-3.9c-.9.7-1.9 1.1-3 1.2l-.4 6.4a1.9 1.9 0 0 1-3.8 0l-.4-6.4c-1.1-.1-2.1-.5-3-1.2l-1 3.9a1.9 1.9 0 0 1-3.7-.2l-.5-6.6c-.2-2.6 1.2-4.6 3.7-5.2z"/><path d="M6.6 8.9h.01M17.4 8.9h.01"/>""",
    "genesis" to """<path d="M7.4 5.8c3 .9 6.2.9 9.2 0 3.2-.9 5.6 1.5 5.6 4.7 0 4.2-1.7 8-4.4 8-2.3 0-2.9-2.8-5.8-2.8s-3.5 2.8-5.8 2.8c-2.7 0-4.4-3.8-4.4-8 0-3.2 2.4-5.6 5.6-4.7z"/><path d="M6.6 10.6h.01M13.2 12h.01M15.9 10.9h.01M18.4 9.6h.01"/>""",
    "gc" to """<path d="M8 5V3.9A1.4 1.4 0 0 1 9.4 2.5h5.2A1.4 1.4 0 0 1 16 3.9V5"/><rect x="3.8" y="5" width="16.4" height="16.5" rx="2.2"/><circle cx="12" cy="12" r="3.7"/><path d="M8.4 18.4h7.2"/>""",
    "wii" to """<path d="M9.2 2.5h6.3v15.8H9.2z"/><path d="M12.3 6.4v4.4M5.5 21.5h13l-1.7-3.2H7.2z"/>""",
    "wiiu" to """<rect x="1.8" y="5.3" width="20.4" height="13.4" rx="3"/><path d="M7.2 8.6h9.6v6.8H7.2zM4.6 9h.01M19.4 9h.01"/>""",
    "psx" to """<rect x="2.4" y="5" width="19.2" height="14" rx="1.8"/><circle cx="12" cy="10.8" r="3.3"/><path d="M5.8 15.9h.01M18.2 15.9h.01"/>""",
    "ps2" to """<path d="M7.3 2.5h5v19h-5zM12.3 5.2h4.4v16.3h-4.4M14.5 9v5"/>""",
    "xbox360" to """<path d="M7.2 2.5h9.6c-1.5 6-1.5 13 0 19H7.2c1.5-6 1.5-13 0-19z"/><path d="M12 6v4.6M12 16.6h.01"/>""",
    "steam" to """<path d="M7.3 6h9.4c2.6 0 4 1.7 4.5 4.3l1 5.2c.4 2.4-2.6 3.9-4.2 1.9l-1.9-2.4H7.9L6 17.4c-1.6 2-4.6.5-4.2-1.9l1-5.2C3.3 7.7 4.7 6 7.3 6z"/><path d="M6.4 10.4h2.8M7.8 9v2.8M15 10.4h.01M17.8 10.4h.01"/>""",
    "all" to """<rect x="2.5" y="4.5" width="4.5" height="15" rx="1.2"/><rect x="8.5" y="4.5" width="4.5" height="15" rx="1.2"/><path d="M15.2 6.3l3.8-1.2 3.3 12.4-3.8 1z"/>""",
    "pad" to """<rect x="2.5" y="8" width="19" height="9.5" rx="4.75"/><path d="M7.5 10.75v4M5.5 12.75h4M15.5 11.5h.01M18 13.75h.01"/>""",
)

/** The same consoles with their real details (screens, D-pads, sticks), for anything 28 dp or larger. */
internal val CONSOLE_DETAIL: Map<String, String> = mapOf(
    "nds" to """<rect x="2.6" y="1.6" width="18.8" height="9.4" rx="1.9"/><rect x="2.6" y="13" width="18.8" height="9.4" rx="1.9"/><path d="M6.5 12h11"/><g stroke-width="W2"><rect x="7.6" y="3.7" width="8.8" height="5.2" rx=".5"/><rect x="8" y="15.1" width="8" height="5.2" rx=".5"/><path d="M4.25 17.3h2.1M5.3 16.25v2.1"/><path d="M18.70 16.25h.01"/><path d="M18.70 18.35h.01"/><path d="M17.65 17.30h.01"/><path d="M19.75 17.30h.01"/><path d="M5.1 6.3h.01M18.9 6.3h.01"/></g>""",
    "n3ds" to """<path d="M3.4 1.8h17.2a1.8 1.8 0 0 1 1.8 1.8v7.2H1.6V3.6a1.8 1.8 0 0 1 1.8-1.8z"/><path d="M1.6 13h20.8v6.2a3 3 0 0 1-3 3H4.6a3 3 0 0 1-3-3z"/><g stroke-width="W2"><rect x="5" y="3.9" width="14" height="4.8" rx=".5"/><rect x="8.3" y="14.9" width="7.4" height="4.7" rx=".5"/><circle cx="5" cy="15.9" r="1.35"/><path d="M4.15 19.4h1.7M5 18.549999999999997v1.7"/><path d="M19.00 15.50h.01"/><path d="M19.00 17.70h.01"/><path d="M17.90 16.60h.01"/><path d="M20.10 16.60h.01"/></g>""",
    "gb" to """<path d="M6.6 1.5h10.8a1.3 1.3 0 0 1 1.3 1.3v14.4a5.3 5.3 0 0 1-5.3 5.3H6.6a1.3 1.3 0 0 1-1.3-1.3V2.8a1.3 1.3 0 0 1 1.3-1.3z"/><g stroke-width="W2"><path d="M7.6 4h8.8v5.7a1.5 1.5 0 0 1-1.5 1.5H7.6z"/><path d="M9.9 5.8h4.2v3.6H9.9z"/><path d="M7.550000000000001 14.6h2.7M8.9 13.25v2.7"/><path d="M13.4 15.2h.01M15.9 14h.01" stroke-width="W3"/><path d="M7.9 18.7l1.2-.5M10.2 18.7l1.2-.5M13.9 20.4l1.1-1.9M15.5 19.6l1.1-1.9"/></g>""",
    "gbc" to """<path d="M8 1.5h8a2.4 2.4 0 0 1 2.4 2.4v13.3c0 3.2-2.4 5.3-6.4 5.3s-6.4-2.1-6.4-5.3V3.9A2.4 2.4 0 0 1 8 1.5z"/><g stroke-width="W2"><path d="M5.8 11.4c3.6 1.5 8.8 1.5 12.4 0"/><rect x="8.6" y="4" width="6.8" height="5.2" rx=".5"/><path d="M7.6000000000000005 15.2h2.6M8.9 13.899999999999999v2.6"/><path d="M13.3 15.9h.01M15.8 14.7h.01" stroke-width="W3"/><path d="M10.6 19.3h.01M12 19.7h.01M13.4 19.3h.01"/></g>""",
    "psp" to """<path d="M5.6 6.3h12.8c2.6 0 4.3 2.6 4.3 5.7s-1.7 5.7-4.3 5.7H5.6c-2.6 0-4.3-2.6-4.3-5.7s1.7-5.7 4.3-5.7z"/><g stroke-width="W2"><rect x="6.8" y="8.2" width="10.4" height="7" rx=".4"/><path d="M3.05 10.6h2.1M4.1 9.549999999999999v2.1"/><path d="M19.90 9.90h.01"/><path d="M19.90 12.10h.01"/><path d="M18.80 11.00h.01"/><path d="M21.00 11.00h.01"/><path d="M4.4 14.2h.01" stroke-width="W3"/><path d="M8.6 17.5h6.8" stroke-width="W2"/></g>""",
    "switch" to """<rect x="1.2" y="6.4" width="21.6" height="11.2" rx="3"/><path d="M5.7 6.4v11.2M18.3 6.4v11.2"/><g stroke-width="W2"><rect x="7.4" y="8.2" width="9.2" height="7.6" rx=".4"/><circle cx="3.5" cy="9.7" r=".9"/><path d="M3.50 13.00h.01"/><path d="M3.50 14.80h.01"/><path d="M2.60 13.90h.01"/><path d="M4.40 13.90h.01"/><path d="M20.50 8.90h.01"/><path d="M20.50 10.70h.01"/><path d="M19.60 9.80h.01"/><path d="M21.40 9.80h.01"/><circle cx="20.5" cy="14" r=".9"/></g>""",
    "n64" to """<path d="M5.2 4.6c4.4-1 9.2-1 13.6 0 2.5.6 3.9 2.6 3.7 5.2l-.5 6.6a1.9 1.9 0 0 1-3.7.2l-1-3.9c-.9.7-1.9 1.1-3 1.2l-.4 6.4a1.9 1.9 0 0 1-3.8 0l-.4-6.4c-1.1-.1-2.1-.5-3-1.2l-1 3.9a1.9 1.9 0 0 1-3.7-.2l-.5-6.6c-.2-2.6 1.2-4.6 3.7-5.2z"/><g stroke-width="W2"><path d="M4.5 8.6h2.8M5.9 7.199999999999999v2.8"/><circle cx="12" cy="12.6" r="1.35"/><path d="M12 7.4h.01" stroke-width="W3"/><path d="M18.10 6.85h.01"/><path d="M18.10 9.55h.01"/><path d="M16.75 8.20h.01"/><path d="M19.45 8.20h.01"/><path d="M15.1 10.4h.01" stroke-width="W3"/></g>""",
    "wii" to """<path d="M4.2 2.2l6.2-.7 1.9 16.4-6.2.7z"/><path d="M4 22.3h9.6l-.8-4.4H6.1z"/><rect x="16.4" y="4" width="5.4" height="18.3" rx="1.7"/><g stroke-width="W2"><path d="M7.1 4.6l.9 7.4"/><path d="M18.1 7.1h2M19.1 6.1v2"/><circle cx="19.1" cy="11" r=".95"/><path d="M19.1 14h.01M19.1 17h.01M19.1 19.4h.01"/></g>""",
    "wiiu" to """<path d="M4.4 4.8h15.2a3 3 0 0 1 3 3v7.6a3.8 3.8 0 0 1-3.8 3.8H5.2a3.8 3.8 0 0 1-3.8-3.8V7.8a3 3 0 0 1 3-3z"/><g stroke-width="W2"><rect x="6.7" y="7" width="10.6" height="7.6" rx=".4"/><circle cx="4.1" cy="8.3" r="1.05"/><circle cx="19.9" cy="8.3" r="1.05"/><path d="M3.1 12.8h2.2M4.2 11.700000000000001v2.2"/><path d="M19.80 11.70h.01"/><path d="M19.80 13.90h.01"/><path d="M18.70 12.80h.01"/><path d="M20.90 12.80h.01"/><path d="M12 16.9h.01" stroke-width="W3"/></g>""",
    "gba" to """<path d="M6.2 6h11.6c2.8 0 4.7 2.2 4.7 5 0 4-1.7 7.2-4.9 7.2H6.4c-3.2 0-4.9-3.2-4.9-7.2 0-2.8 1.9-5 4.7-5z"/><g stroke-width="W2"><rect x="7.4" y="8.2" width="9.2" height="6.6" rx=".5"/><path d="M3.4499999999999997 11.2h2.3M4.6 10.049999999999999v2.3"/><path d="M18.7 11.9h.01M20.3 10.7h.01" stroke-width="W3"/></g>""",
    "nes" to """<rect x="1.4" y="6.6" width="21.2" height="10.8" rx="1.2"/><g stroke-width="W2"><path d="M3.8999999999999995 12.4h3.4M5.6 10.700000000000001v3.4"/><path d="M9.8 13.4h1.4M12.6 13.4h1.4"/><circle cx="16.7" cy="13" r="1.1"/><circle cx="20" cy="13" r="1.1"/></g>""",
    "snes" to """<path d="M6.9 6.4h10.2a5.5 5.5 0 1 1-3.9 9.4h-2.4a5.5 5.5 0 1 1-3.9-9.4z"/><g stroke-width="W2"><path d="M5.2 11.9h3.4M6.9 10.200000000000001v3.4"/><path stroke-width="W3" d="M17.10 10.20h.01"/><path stroke-width="W3" d="M17.10 13.60h.01"/><path stroke-width="W3" d="M15.40 11.90h.01"/><path stroke-width="W3" d="M18.80 11.90h.01"/><path d="M10.6 12.6l.9-.7M12.6 12.6l.9-.7"/></g>""",
    "genesis" to """<path d="M7 5.5c3.200 .9 6.800 .9 10 0 3.300-.9 5.700 1.600 5.700 4.900 0 4.400-1.800 8.300-4.700 8.300-2.400 0-3-2.900-6-2.900s-3.600 2.900-6 2.900c-2.900 0-4.700-3.900-4.700-8.300 0-3.300 2.400-5.800 5.700-4.900z"/><g stroke-width="W2"><circle cx="6.500" cy="10.600" r="2.300"/><path d="M5.45 10.6h2.1M6.5 9.549999999999999v2.1"/><path d="M14.200 12.700h.01M16.700 11.500h.01M19 10h.01" stroke-width="2.100"/><path d="M11.300 8.900h1.400"/></g>""",
    "gc" to """<path d="M7.800 4.500V3.200a1.500 1.500 0 0 1 1.500-1.500h5.400a1.500 1.500 0 0 1 1.500 1.500v1.300"/><rect x="3" y="4.500" width="18" height="17.800" rx="2.200"/><g stroke-width="W2"><circle cx="12" cy="10.900" r="4.100"/><circle cx="12" cy="10.900" r="1.300"/><path d="M5.200 17h13.600M7.200 19.600h.01M10.400 19.600h.01M13.600 19.600h.01M16.800 19.600h.01"/></g>""",
    "psx" to """<rect x="1.500" y="4.400" width="21" height="15.200" rx="1.700"/><g stroke-width="W2"><circle cx="12" cy="10.800" r="4.400"/><circle cx="12" cy="10.800" r="1.200"/><circle cx="4.700" cy="8" r=".9"/><circle cx="19.300" cy="8" r=".9"/><path d="M4.200 17.200h5M14.800 17.200h5"/></g>""",
    "ps2" to """<path d="M6.700 1.700h5.500v20.600H6.700zM12.200 4.400h5v17.900h-5"/><g stroke-width="W2"><path d="M8.500 4.400v12.500M10.400 4.400v12.500M14.700 7v7.500M14.700 18.500h.01"/></g>""",
    "xbox360" to """<path d="M6.800 1.700h10.400c-1.600 6.500-1.600 14.100 0 20.600H6.800c1.600-6.500 1.600-14.100 0-20.600z"/><g stroke-width="W2"><path d="M9.700 4.300v11M12.400 5v8.500"/><circle cx="12" cy="18.400" r="1.300"/></g>""",
    "steam" to """<path d="M7.200 5.600h9.600c2.700 0 4.200 1.800 4.700 4.500l1 5.400c.4 2.600-2.700 4.100-4.400 2l-2-2.500H7.900l-2 2.500c-1.700 2.100-4.800.6-4.400-2l1-5.400c.5-2.700 2-4.500 4.700-4.500z"/><g stroke-width="W2"><circle cx="6.900" cy="9.300" r="1.250"/><circle cx="14.800" cy="12.300" r="1.150"/><path d="M8.25 12.3h2.1M9.3 11.25v2.1"/><path d="M17.30 8.05h.01"/><path d="M17.30 10.55h.01"/><path d="M16.05 9.30h.01"/><path d="M18.55 9.30h.01"/></g>""",
)

/** From this size up a console is drawn with its details. */
const val CONSOLE_DETAIL_FROM_DP = 28f
private const val OUTLINE = 1.6f
/** A solid drawing's cut and button lines, a touch heavier than the line drawing's. */
private const val SOLID_CUT = "1.15"
private const val SOLID_DOT = "1.9"
private val NAMED_WIDTHS = mapOf("W2" to 1.05f, "W3" to 1.7f)

/** One shape of a drawing: [width] is its own line width in grid units, null for the drawing's. */
internal class ArtStroke(val path: Path, val width: Float?, val closed: Boolean = false)

private val ELEMENT = Regex("<(/?)(\\w+)([^>]*?)/?>")
private val ATTRIBUTE = Regex("([\\w-]+)=\"([^\"]*)\"")

/** Reads a drawing's `path`, `rect` (with `rx`), `circle` and `g` elements; a group's line width passes to its shapes. */
internal fun parseArt(svg: String): List<ArtStroke> {
    val strokes = ArrayList<ArtStroke>()
    var group: Float? = null
    var read = 0
    ELEMENT.findAll(svg).forEach { element ->
        require(element.range.first == read) { "Unreadable drawing: $svg" }
        read = element.range.last + 1
        val (closing, tag, text) = element.destructured
        if (closing.isNotEmpty()) {
            if (tag == "g") group = null
            return@forEach
        }
        val a = ATTRIBUTE.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
        fun n(name: String) = a[name]?.toFloat() ?: 0f
        val width = a["stroke-width"]?.let { NAMED_WIDTHS[it] ?: it.toFloat() }
        val path = when (tag) {
            "g" -> { group = width; return@forEach }
            "path" -> PathParser().parsePathString(a.getValue("d")).toPath()
            "rect" -> Path().apply { addRoundRect(RoundRect(Rect(n("x"), n("y"), n("x") + n("width"), n("y") + n("height")), CornerRadius(n("rx")))) }
            "circle" -> Path().apply { addOval(Rect(n("cx") - n("r"), n("cy") - n("r"), n("cx") + n("r"), n("cy") + n("r"))) }
            else -> error("Unreadable drawing: $svg")
        }
        strokes += ArtStroke(path, width ?: group, closed = tag != "path")
    }
    require(read == svg.length) { "Unreadable drawing: $svg" }
    return strokes
}

private val parsed = HashMap<String, List<ArtStroke>>()

/** The shapes and outline width that draw [systemId] at [sizeDp]; [callerWidth] is the line for the simple drawing. Parsed once. */
internal fun consoleDrawing(systemId: String, sizeDp: Float, callerWidth: Float): Pair<List<ArtStroke>, Float> {
    val large = sizeDp >= CONSOLE_DETAIL_FROM_DP
    val detail = if (large) CONSOLE_DETAIL[systemId] else null
    val svg = detail ?: CONSOLE_ART[systemId] ?: CONSOLE_ART.getValue("pad")
    val width = if (detail != null || (large && systemId == "all")) OUTLINE else callerWidth
    return synchronized(parsed) { parsed.getOrPut(svg) { parseArt(svg) } } to width
}

/**
 * The same drawing split for a solid tile: the body (everything before the detail group) and the cuts inside it. The
 * Switch gains its two dividers as cuts, and the plain pad is its body with its buttons cut.
 */
internal fun consoleSolidDrawing(systemId: String): Pair<List<ArtStroke>, List<ArtStroke>> =
    synchronized(solid) { solid.getOrPut(systemId) { solidDrawingOf(systemId) } }

/** The split per system id: it is asked for on every composition of a tile. */
private val solid = HashMap<String, Pair<List<ArtStroke>, List<ArtStroke>>>()

private fun solidDrawingOf(systemId: String): Pair<List<ArtStroke>, List<ArtStroke>> {
    val svg = CONSOLE_DETAIL[systemId] ?: CONSOLE_ART[systemId] ?: CONSOLE_ART.getValue("pad")
    val at = svg.indexOf("<g ")
    val body = if (at < 0) svg else svg.substring(0, at)
    var cuts = if (at < 0) "" else svg.substring(at)
    if (systemId == "switch") cuts += """<path d="M5.9 6.6v10.8M18.1 6.6v10.8"/>"""
    if (svg == CONSOLE_ART["pad"]) cuts = svg.substring(svg.indexOf("<path"))
    cuts = cuts.replace("W2", SOLID_CUT).replace("W3", SOLID_DOT)
    return synchronized(parsed) { parsed.getOrPut(body) { parseArt(body) } to parsed.getOrPut(cuts) { parseArt(cuts) } }
}
