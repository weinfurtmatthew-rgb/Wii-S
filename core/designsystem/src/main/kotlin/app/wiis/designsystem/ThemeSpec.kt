package app.wiis.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

private val DRAFT_NAME = Regex("^Draft \\d")

/** The app's name, and the names it had before (a theme that stored one shows the new one). */
const val APP_NAME = "Kobii"
private val OLD_APP_NAMES = setOf("Wii-s", "Wii-S")

/** The theme's name as it is shown: the built-in proposal and themes exported from its drafts read "Kobii". */
val ThemeSpec.title: String get() = if (name in OLD_APP_NAMES || DRAFT_NAME.containsMatchIn(name)) APP_NAME else name

/** The wordmark as it is drawn; any other text of your own is kept as it is. */
val HeaderTokens.shownWordmark: String get() = if (wordmark in OLD_APP_NAMES) APP_NAME else wordmark

/** The prefix that asks for a system colour kept readable on the glass (see [ThemeSpec.systemColor]). */
const val CARD_COLOUR_PREFIX = "card:"

/**
 * Every visual and audio decision in the launcher, as data.
 *
 * The same structure is edited in the Design Workbench and stored as `theme.json`. The built-in
 * proposal lives in `assets/theme/default.json`; the defaults below mirror it field for field so a
 * theme file that omits a key still renders (a unit test keeps the two identical).
 *
 * Nothing here is final until approved in the workbench: see docs/DESIGN.md.
 */
@Immutable
@Serializable
data class ThemeSpec(
    val schema: Int = 4,
    val name: String = APP_NAME,
    /** "system" follows Android's dark theme; "light" or "dark" fixes one. The Thor can override it. */
    val appearance: String = "system",
    val layout: LayoutTokens = LayoutTokens(),
    /** Light palette (used unless dark mode is on). */
    val colors: ColorTokens = ColorTokens(),
    val glass: GlassTokens = GlassTokens(),
    /** The raised, soft surfaces and the coloured console tiles (Proposed; docs/DESIGN.md "The new look"). */
    val gloss: GlossTokens = GlossTokens(),
    /** Dark palette: replaces the colours, glass colours, hint colours and shadow colour in dark mode. */
    val dark: DarkTokens = DarkTokens(),
    val systemColors: Map<String, String> = DEFAULT_SYSTEM_COLORS,
    val shape: ShapeTokens = ShapeTokens(),
    val spacing: SpacingTokens = SpacingTokens(),
    val type: TypeTokens = TypeTokens(),
    val shelf: ShelfTokens = ShelfTokens(),
    val tile: TileTokens = TileTokens(),
    val hero: HeroTokens = HeroTokens(),
    val systemTile: SystemTileTokens = SystemTileTokens(),
    val motion: MotionTokens = MotionTokens(),
    val header: HeaderTokens = HeaderTokens(),
    val nav: NavTokens = NavTokens(),
    val hints: HintTokens = HintTokens(),
    val companion: CompanionTokens = CompanionTokens(),
    val sounds: SoundTokens = SoundTokens(),
    val haptics: HapticTokens = HapticTokens(),
    /** The 3D game launch sequence (Proposed; see docs/DESIGN.md "Launch sequence"). Older themes get these defaults. */
    val launch: LaunchTokens = LaunchTokens(),
) {
    /**
     * A system's colour. "card:<id>" is the same colour kept readable as a graphic on this theme's
     * glass (at least 3:1, see [readableOnGlass]): what Settings paints a card's edge, drawing and
     * switches with, whatever the theme.
     */
    fun systemColor(systemId: String): Color {
        if (systemId.startsWith(CARD_COLOUR_PREFIX)) {
            // A theme without this colour gets the default palette's, so the three cards always differ.
            val id = systemId.removePrefix(CARD_COLOUR_PREFIX)
            val own = systemColors[id].toColorOr(Color.Unspecified)
            val base = if (own != Color.Unspecified) own else DEFAULT_SYSTEM_COLORS[id].toColorOr(colors.accent.toColorOr(Color(0xFFFF6B4A)))
            return readableOnGlass(base)
        }
        return systemColors[systemId].toColorOr(colors.accent.toColorOr(Color(0xFFFF6B4A)))
    }

    /**
     * [c] darkened or lightened (the same hue, nearer black or white) until it has 3:1 against this
     * theme's glass over its background, both as given and at both ends of a raised card's shade;
     * unchanged when it already does.
     */
    fun readableOnGlass(c0: Color): Color {
        val c = c0.copy(alpha = 1f)
        val bg = colors.background.toColorOr(Color.Black)
        val fill = glass.fill.toColorOr(Color.White).copy(alpha = glass.opacity.coerceIn(0f, 1f))
        fun shaded(with: String, by: Float) = mix(fill, with.toColorOr(fill).copy(alpha = fill.alpha), by.coerceIn(0f, 1f))
        val grounds = listOf(fill, shaded(gloss.shadeTopColor, gloss.shadeTop), shaded(gloss.shadeBottomColor, gloss.shadeBottom))
            .map { it.compositeOver(bg) }
        fun ratio(x: Color): Float = grounds.minOf { ground ->
            val a = x.luminance(); val b = ground.luminance()
            (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
        }
        if (ratio(c) >= 3f) return c
        // Towards whichever end gives more room: black on light glass, white on dark.
        val end = if (ratio(Color.Black) >= ratio(Color.White)) Color.Black else Color.White
        for (i in 1..20) {
            val t = lerp(c, end, i / 20f).copy(alpha = 1f)
            if (ratio(t) >= 3f) return t
        }
        return end
    }

    /**
     * Themes from before schema 4 have one palette: it becomes the dark palette too, so they look
     * the same in light and dark mode instead of picking up Draft 4's dark colours.
     */
    fun upgraded(): ThemeSpec = if (schema >= 4) this else copy(
        schema = 4,
        appearance = "light",
        dark = DarkTokens(colors = colors, glass = glass, gloss = gloss, hints = hints, shadowColor = shape.shadowColor),
    )

    /** This theme with its dark palette swapped in when [dark] is true. Layout, type and motion are shared. */
    fun resolve(dark: Boolean): ThemeSpec {
        if (!dark) return this
        val d = this.dark
        return copy(
            colors = d.colors,
            gloss = d.gloss,
            glass = glass.copy(
                fill = d.glass.fill, opacity = d.glass.opacity, border = d.glass.border,
                borderOpacity = d.glass.borderOpacity, text = d.glass.text, textMuted = d.glass.textMuted,
            ),
            hints = hints.copy(colorA = d.hints.colorA, colorB = d.hints.colorB, colorX = d.hints.colorX, colorY = d.hints.colorY, colorOther = d.hints.colorOther),
            shape = shape.copy(shadowColor = d.shadowColor),
        )
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true; prettyPrint = true }
        fun parse(text: String): ThemeSpec =
            json.decodeFromJsonElement(serializer(), cleanLaunch(json.parseToJsonElement(text))).upgraded()
                .let { it.copy(launch = it.launch.sanitized(), gloss = it.gloss.sanitized(), dark = it.dark.copy(gloss = it.dark.gloss.sanitized())) }

        /**
         * One rule for every number in the launch group (the workbench's LaunchJS.sanitize applies the same): a value that is
         * not a plain JSON number (null, quoted text, true, a list) is as good as missing and takes its own default, which for
         * the Short timeline is Short's. A millisecond or count value is rounded to a whole number; a decimal too small for a
         * Float is zero and one too big counts as missing. Ranges are then applied by [LaunchTokens.sanitized].
         */
        private fun cleanLaunch(root: JsonElement): JsonElement {
            val obj = root as? JsonObject ?: return root
            val launch = obj["launch"] as? JsonObject ?: return root
            val d = LaunchTokens()
            val clean = cleanGroup(launch, json.encodeToJsonElement(LaunchTokens.serializer(), d).jsonObject, mapOf("on" to d.on, "short" to d.short))
            return JsonObject(obj + ("launch" to clean))
        }

        private fun cleanGroup(user: JsonObject, defaults: JsonObject, times: Map<String, LaunchTimes>): JsonObject {
            val out = LinkedHashMap<String, JsonElement>()
            for ((key, value) in user) {
                val def = defaults[key]
                val t = times[key]
                when {
                    t != null -> {
                        // A partial group is laid over that timeline's own defaults.
                        val base = json.encodeToJsonElement(LaunchTimes.serializer(), t).jsonObject
                        val g = value as? JsonObject
                        out[key] = if (g == null) base else JsonObject(base + cleanGroup(g, base, emptyMap()))
                    }
                    def is JsonPrimitive && !def.isString && def.contentOrNull != null && def.booleanOrNull == null -> cleanNumber(value, def)?.let { out[key] = it }
                    else -> out[key] = value
                }
            }
            return JsonObject(out)
        }

        private fun cleanNumber(v: JsonElement, def: JsonPrimitive): JsonPrimitive? {
            if (v !is JsonPrimitive || v.isString) return null
            val d = v.doubleOrNull ?: return null
            val whole = def.intOrNull != null
            if (whole) return if (d.isFinite()) JsonPrimitive(kotlin.math.floor(d + 0.5).coerceIn(-1e9, 1e9).toLong()) else null
            val f = d.toFloat()
            return if (f.isFinite()) JsonPrimitive(f) else null
        }
        fun encode(spec: ThemeSpec): String = json.encodeToString(serializer(), spec)
    }
}

@Immutable @Serializable
data class LayoutTokens(
    /**
     * "hero" (Jump back in card + systems grid + recent row), "shelves" (one row per system) or
     * "grid" (one vertical grid with headers).
     */
    val games: String = "hero",
    val showRecent: Boolean = true,
    val recentCount: Int = 12,
    /** "registry" (fixed console order), "alphabetical", "mostGames". */
    val systemOrder: String = "alphabetical",
    /** Where a row scrolls the focused tile: "edge" (minimal), "start", "center". */
    val scrollAnchor: String = "center",
    /** Hero layout: width of the Jump back in card, in dp. */
    val heroWidth: Int = 360,
    /** Hero layout: systems grid beside the card. */
    val systemColumns: Int = 3,
    val systemRows: Int = 2,
    val systemTileHeight: Int = 96,
    /** Hero layout: size of the square game tiles in the recent row. */
    val recentTileSize: Int = 96,
    /** A line under the recent row naming the focused game or system. */
    val focusCaption: Boolean = true,
    /** The page below Home: a grid of tiles in sizes 1×1, 2×1 and 2×2, this many cells across and down. */
    val boardColumns: Int = 6,
    val boardRows: Int = 3,
    /** Two dots at the right edge of Home saying which page shows (Home or the page below). */
    val pageDots: Boolean = true,
)

@Immutable @Serializable
data class ColorTokens(
    /**
     * "dots" (gradient, a fine dot grid and two soft pools of the focused item's colour), "art" (the
     * focused game's art, blurred and dimmed), "artLight" (the art washed with the background colour),
     * "solid", "gradient" (backgroundTop → background) or "glow" (gradient plus two soft light pools).
     */
    val backgroundStyle: String = "dots",
    /** Blur radius for the art background, in dp. */
    val artBlur: Int = 36,
    /** How much the art background is darkened: 0 = untouched, 1 = black. */
    val artDim: Float = 0.5f,
    val background: String = "#E9E8F0",
    val backgroundTop: String = "#F6F6F9",
    val glowA: String = "#1A0A52",
    val glowB: String = "#3FA7F5",
    /** Strength of the glow pools ("glow") or the colour pools ("dots"). */
    val glowStrength: Float = 0.2f,
    val surface: String = "#FFFFFF",
    val tile: String = "#F1F0F5",
    val tileFocused: String = "#E4E2EC",
    val text: String = "#23212D",
    val textMuted: String = "#5A5769",
    val accent: String = "#23212D",
    val focusRing: String = "#3FD39A",
    /** The thin line inside the focus ring, drawn on light cards only (width: [ShapeTokens.focusEdgeWidth]). */
    val focusEdge: String = "#23212D",
    val focusGlow: String = "#3FD39A",
    val focusGlowStrength: Float = 0f,
    val tabActiveFill: String = "#23212D",
    val tabActiveText: String = "#FFFFFF",
    val tabIdleText: String = "#4E4B5E",
    val hintBadge: String = "#23212D",
    val hintBadgeText: String = "#FFFFFF",
    val messageBar: String = "#FFFFFF",
)

/** Frosted-glass panels and tiles that sit over the art background. */
@Immutable @Serializable
data class GlassTokens(
    val fill: String = "#FFFFFF",
    /** Fill opacity: 1 = solid, lower lets the art show through. */
    val opacity: Float = 1f,
    /** Blur of whatever is behind the glass, in dp. */
    val blur: Int = 24,
    val border: String = "#FFFFFF",
    val borderOpacity: Float = 1f,
    val borderWidth: Float = 1.5f,
    /** Text on glass. */
    val text: String = "#23212D",
    val textMuted: String = "#625F72",
    val radius: Int = 18,
)

/** The dark palette. Only colours live here; sizes, type and motion are shared with the light one. */
@Immutable @Serializable
data class DarkTokens(
    val colors: ColorTokens = DARK_COLORS,
    /** Only fill, opacity, border, borderOpacity, text and textMuted are used. */
    val glass: GlassTokens = DARK_GLASS,
    /** Only the button colours are used. */
    val hints: HintTokens = DARK_HINTS,
    val gloss: GlossTokens = DARK_GLOSS,
    val shadowColor: String = "#000000",
)

/**
 * How a surface is raised: its shade, the lip and highlight inside its edge, its shadow, and the coloured console tiles.
 * The colours are mixed into the theme's own glass, so an imported theme keeps its colour. The rim is the glass's border.
 */
@Immutable @Serializable
data class GlossTokens(
    /** The glass fill with [shadeTopColor] mixed in by [shadeTop] at the top, and the same for the bottom. */
    val shadeTopColor: String = "#FFFFFF",
    val shadeTop: Float = 0f,
    val shadeBottomColor: String = "#5B5FC7",
    val shadeBottom: Float = 0.07f,
    /** The lip along the bottom, inside the rim: the fill with [lipColor] mixed in by [lipMix], [lip] dp high. */
    val lipColor: String = "#322896",
    val lipMix: Float = 0.2f,
    val lip: Float = 2f,
    /** The line of light just inside the top: [highlightColor] at [highlight] opacity, 1 dp. */
    val highlightColor: String = "#FFFFFF",
    val highlight: Float = 1f,
    /** Shadow depth e in dp at rest and focused, drawn as a near shadow (0.22e down, 0.45e blur) and a far one (0.75e, 2e). */
    val shadowRest: Float = 8f,
    val shadowFocus: Float = 16f,
    val shadowNear: Float = 0.14f,
    val shadowFar: Float = 0.3f,
    /** The curve under the wordmark. */
    val curve: String = "#7FB2F5",
    /** A coloured console tile: white at the top, black at the bottom, a lip, a highlight and a fine inner edge. */
    val tileShine: Float = 0.22f,
    val tileShade: Float = 0.08f,
    val tileLip: Float = 3f,
    val tileLipShade: Float = 0.22f,
    val tileHighlight: Float = 0.55f,
    val tileEdge: Float = 0.18f,
    /** Mixed into a console's colour first (dark mode dims the tiles). */
    val tileDeepenColor: String = "#15141C",
    val tileDeepen: Float = 0f,
    /** The All games tile. */
    val allTile: String = "#F6EFDF",
    val allInk: String = "#23212D",
    val allLip: Float = 0.14f,
    val allShine: Float = 0.5f,
) {
    /** Depths and lips held to 0 to 40 dp, mixes and opacities to 0 to 1. */
    fun sanitized(): GlossTokens {
        fun part(v: Float) = v.coerceIn(0f, 1f)
        fun dp(v: Float) = v.coerceIn(0f, 40f)
        return copy(
            shadeTop = part(shadeTop), shadeBottom = part(shadeBottom), lipMix = part(lipMix), lip = dp(lip),
            highlight = part(highlight), shadowRest = dp(shadowRest), shadowFocus = dp(shadowFocus),
            shadowNear = part(shadowNear), shadowFar = part(shadowFar), tileShine = part(tileShine), tileShade = part(tileShade),
            tileLip = dp(tileLip), tileLipShade = part(tileLipShade), tileHighlight = part(tileHighlight), tileEdge = part(tileEdge),
            tileDeepen = part(tileDeepen), allLip = part(allLip), allShine = part(allShine),
        )
    }
}

val DARK_GLOSS = GlossTokens(
    shadeBottomColor = "#000306", shadeBottom = 0.21f, lipColor = "#000006", lipMix = 0.5f, highlight = 0.1f,
    shadowNear = 0.18f, shadowFar = 0.39f, curve = "#8CC0FF", tileHighlight = 0.25f, tileEdge = 0.06f, tileDeepen = 0.12f,
    allTile = "#3A3630", allInk = "#ECEAF3", allShine = 0.1f,
)

val DARK_COLORS = ColorTokens(
    background = "#15141C", backgroundTop = "#1D1C26", glowStrength = 0.14f,
    surface = "#22212C", tile = "#2A2935", tileFocused = "#35343F",
    text = "#ECEAF3", textMuted = "#A9A5B9", accent = "#ECEAF3",
    tabActiveFill = "#ECEAF3", tabActiveText = "#15141C", tabIdleText = "#B6B2C6",
    hintBadge = "#ECEAF3", hintBadgeText = "#15141C", messageBar = "#22212C",
)

val DARK_GLASS = GlassTokens(fill = "#2A2E52", border = "#454B78", borderWidth = 1.5f, text = "#ECEAF3", textMuted = "#B3B6D6")

val DARK_HINTS = HintTokens(colorA = "#ECEAF3", colorB = "#ECEAF3", colorX = "#ECEAF3", colorY = "#ECEAF3", colorOther = "#ECEAF3")

val DEFAULT_SYSTEM_COLORS: Map<String, String> = linkedMapOf(
    "recent" to "#008CB4",
    "nes" to "#E4483C",
    "snes" to "#8C6CF0",
    "n64" to "#2FB86B",
    "gb" to "#9CB83A",
    "gbc" to "#C653D9",
    "gba" to "#5B6CFF",
    "nds" to "#3FA7F5",
    "n3ds" to "#EC4A63",
    "gc" to "#7C5CFF",
    "wii" to "#56C6F2",
    "wiiu" to "#22A6C8",
    "switch" to "#FF4B57",
    "genesis" to "#2F6FE4",
    "psx" to "#B4B8C6",
    "ps2" to "#3D5BD9",
    "psp" to "#7C8796",
    "xbox360" to "#7BC043",
    "steam" to "#5B8DEF",
)

@Immutable @Serializable
data class ShapeTokens(
    val tileWidth: Int = 196,
    val tileHeight: Int = 196,
    val tileRadius: Int = 18,
    val tileBorderWidth: Int = 0,
    val tileBorderColor: String = "#3A3552",
    val focusRingWidth: Int = 3,
    /** The console-colour edge of the Settings cards (the landing card and the bottom screen's card): its own value, not the focus ring's. */
    val cardEdgeWidth: Int = 2,
    val focusRingGap: Int = 1,
    /** The width of [ColorTokens.focusEdge], filling the ring's gap; 0 leaves it out. */
    val focusEdgeWidth: Int = 1,
    /** "none", "soft" (blurred drop shadow) or "hard" (solid offset block, retro). */
    val shadow: String = "soft",
    val shadowColor: String = "#4C4F8F",
    val shadowOffset: Int = 6,
    /** Coloured band naming the system: "none", "top", "bottom", "left". */
    val systemStrip: String = "none",
    val systemStripSize: Int = 6,
    /** "pill" (filled), "underline" or "text". */
    val tabStyle: String = "pill",
    val tabRadius: Int = 999,
    val cardRadius: Int = 24,
    val dialogRadius: Int = 28,
    val badgeRadius: Int = 999,
)

@Immutable @Serializable
data class SpacingTokens(
    val screenPadding: Int = 28,
    val headerGap: Int = 24,
    val shelfGap: Int = 22,
    val tileGap: Int = 18,
    val shelfTitleGap: Int = 10,
)

@Immutable @Serializable
data class TypeTokens(
    /** Google Fonts family names; "System" uses the device font. */
    val displayFont: String = "Poppins",
    val bodyFont: String = "Poppins",
    val wordmarkSize: Int = 26,
    /** The wordmark's own size (the headings that follow [wordmarkSize] keep theirs). */
    val logoSize: Int = 30,
    val wordmarkWeight: Int = 700,
    val tabSize: Int = 15,
    val tabWeight: Int = 600,
    val shelfTitleSize: Int = 15,
    val shelfTitleWeight: Int = 600,
    /** "upper", "title" (as written) or "lower". */
    val shelfTitleCase: String = "title",
    val shelfTitleTracking: Float = 0f,
    val tileTitleSize: Int = 17,
    val tileTitleWeight: Int = 600,
    val labelSize: Int = 13,
    val labelWeight: Int = 500,
    val clockSize: Int = 16,
    val clockWeight: Int = 500,
)

@Immutable @Serializable
data class ShelfTokens(
    /** Shelf title colour: "system", "text" or "muted". */
    val titleColor: String = "muted",
    /** Marker before the shelf title: "dot", "bar" or "none". */
    val marker: String = "none",
    val showCount: Boolean = true,
)

@Immutable @Serializable
data class TileTokens(
    /** "full" (art fills the tile), "card" (art above a title strip) or "title" (no art). */
    val artStyle: String = "full",
    /** "contain" (whole cover visible) or "cover" (fill and crop). */
    val artFit: String = "cover",
    /** Title text on art tiles: "always", "focused" or "never". */
    val titleVisibility: String = "never",
    /** System name badge: "always", "recent" (only in Recently played) or "never". */
    val systemBadge: String = "never",
    val showFileType: Boolean = false,
    /** Tile without art: "system" (system-colour panel) or "plain" (tile colour). */
    val placeholder: String = "system",
    /**
     * Console mark on game tiles: "tab" (the frame's top-left corner grows into a tab with the console
     * drawn in white), "line" (line drawing on a glass disc, top right), "badge" (short name) or "none".
     */
    val consoleIcon: String = "tab",
    /** Size of the console drawing; the corner tab is 10 dp larger. */
    val consoleIconSize: Int = 18,
    /** Always-on frame in the console's colour, in dp (0 = none). */
    val systemRing: Int = 2,
)

/** The "Jump back in" card for the last-played game. */
@Immutable @Serializable
data class HeroTokens(
    val prompt: String = "Jump back in",
    /** The chip while the card's game is still open in its emulator. */
    val continuePrompt: String = "Continue playing",
    val showPlaytime: Boolean = true,
    val showSystem: Boolean = false,
)

/** System tiles in the grid beside the hero card. */
@Immutable @Serializable
data class SystemTileTokens(
    /**
     * "xmb" (a solid tile in the console's colour, deepened until white reads on it, with its bold white drawing and no
     * text; All games is a cream tile, see [GlossTokens]), "line" (console line drawing and name) or "name" (name only).
     */
    val style: String = "xmb",
    /** The game count on "line" and "name" tiles. */
    val showCount: Boolean = false,
    /** How strongly the console colour washes a "line" or "name" tile, 0..1; "xmb" tiles are solid whatever it says. */
    val tint: Float = 0.6f,
)

@Immutable @Serializable
data class MotionTokens(
    val focusScale: Float = 1.08f,
    /** Big cards grow by at most this many dp on each side, so a focused card can't reach the header. */
    val focusGrowMax: Int = 8,
    val pressScale: Float = 0.94f,
    /** Spring stiffness (Compose units: 50 very soft … 1500 snappy). */
    val stiffness: Float = 400f,
    /** Spring damping ratio: below 1 overshoots (bouncy), 1 settles without overshoot. */
    val damping: Float = 0.55f,
    val focusLift: Int = 4,
    val idleBob: Boolean = true,
    val idleBobAmplitude: Int = 2,
    val idleBobPeriodMs: Int = 1800,
    /** Between tabs: "none", "fade" or "slide". */
    val tabTransition: String = "slide",
    val tabTransitionMs: Int = 220,
    /** Down from Home's bottom row: Home slides up and the page below it slides in, in about this long. */
    val pageSlideMs: Int = 380,
    /** Hold A this long on a tile below Home to pick it up and start arranging. */
    val holdMs: Int = 500,
    val reduceMotion: Boolean = false,
)

@Immutable @Serializable
data class HeaderTokens(
    val showWordmark: Boolean = true,
    val wordmark: String = APP_NAME,
    val clock24h: Boolean = false,
    val showDate: Boolean = false,
    val tabGames: String = "Home",
    val tabApps: String = "Apps",
    /** The third section (System until 0.6.0, when the settings moved into a popup). */
    val tabCollections: String = "Collections",
    /** Clock, Wi-Fi and battery together in a pill at the top right. */
    val statusPill: Boolean = true,
    /** Small icons in the tabs. */
    val tabIcons: Boolean = true,
)

/** Top-screen navigation: a glass dock along the bottom (with app shortcuts) or tabs in the header. */
@Immutable @Serializable
data class NavTokens(
    /** "dock" (along the bottom of the top screen) or "tabs" (in the header). */
    val style: String = "dock",
    /** App shortcuts after the Home / Apps / System buttons in the dock. */
    val apps: Int = 5,
    /** Labels on the navigation buttons: "active", "all" or "none" (icons only). */
    val labels: String = "active",
    /**
     * With the dock: the focused item is named by a "nameplate" (a pill at the top, with the button
     * hints beside the dock), a caption in the "header", or a caption "aboveDock".
     */
    val captionPlace: String = "nameplate",
    /** The dark pill between Home, Apps and System: "glide" (slides and stretches) or "jump". */
    val pillMotion: String = "glide",
    /** The light highlight slides from item to item as focus moves along the dock. */
    val focusGlide: Boolean = true,
    /** The L1/R1 badges dip like keys when the shoulder buttons are pressed. */
    val badgePress: Boolean = true,
    /** The dock rises into place when Home opens or comes back. */
    val riseIn: Boolean = true,
    /** How long the dock's motion takes; it eases in and out without bouncing. */
    val motionMs: Int = 250,
)

@Immutable @Serializable
data class HintTokens(
    val show: Boolean = true,
    /** "start", "center" or "end". */
    val align: String = "end",
    /** "circle", "rounded" or "square". */
    val badgeShape: String = "circle",
    val colorA: String = "#23212D",
    val colorB: String = "#23212D",
    val colorX: String = "#23212D",
    val colorY: String = "#23212D",
    val colorOther: String = "#23212D",
)

@Immutable @Serializable
data class CompanionTokens(
    /**
     * Bottom screen: "artDock" (focused art full screen + app dock), "art" (large cover + details),
     * "info" (details card) or "minimal" (title only).
     */
    val layout: String = "art",
    /** "inherit" (same background as the top screen) or "color". */
    val background: String = "inherit",
    val backgroundColor: String = "#15141E",
    val showPlaytime: Boolean = true,
    val showLastPlayed: Boolean = true,
    val showEmulator: Boolean = true,
    val showClock: Boolean = true,
    val showHints: Boolean = false,
    /** Dock of Android apps on the bottom screen. */
    val dock: Boolean = true,
    val dockApps: Int = 5,
    /** App-drawer button at the start of the dock. */
    val showDrawer: Boolean = true,
    /** Pages beside the details, swiped by touch: game or system stats, and RetroAchievements. */
    val showStats: Boolean = true,
    val showAchievements: Boolean = true,
    /** How the pages are shown: "tabs" (labels at the top) or "dots" (dots at the bottom). */
    val pageStyle: String = "tabs",
    /** Stats page: a line of the last 12 weeks under each number. */
    val sparklines: Boolean = true,
    /** The play-time chart's first range: "week", "12w" (12 weeks) or "year" (12 months). */
    val chartRange: String = "12w",
    /** Achievements page: a progress ring beside the list (otherwise a bar under the title). */
    val achievementsRing: Boolean = true,
    /** Achievements page: total time, sessions and last played beside the list. */
    val achievementsPlaytime: Boolean = true,
    /** RetroAchievements rarity: gold under 1 in 10 players, silver under 1 in 3, bronze the rest. */
    val trophyGold: String = "#E9AE25",
    val trophySilver: String = "#A3AEBE",
    val trophyBronze: String = "#C9773D",
)

@Immutable @Serializable
data class SoundTokens(
    val enabled: Boolean = true,
    val volume: Float = 0.7f,
    val events: Map<String, SynthSpec> = DEFAULT_SOUNDS,
)

/**
 * A short synthesised sound. Rendered identically by the workbench (Web Audio) and the launcher
 * ([Synth]): oscillator stepping through [notes], linear attack, hold, exponential decay,
 * optional pitch sweep, noise mix and one-pole low-pass filter.
 */
@Immutable @Serializable
data class SynthSpec(
    /** "sine", "triangle", "square" or "saw". */
    val wave: String = "triangle",
    /** Frequencies in Hz, played one after another. */
    val notes: List<Float> = listOf(880f),
    val noteMs: Int = 30,
    val attackMs: Int = 2,
    val decayMs: Int = 60,
    /** Pitch glide over the whole sound, in semitones (negative falls). */
    val sweep: Float = 0f,
    /** Low-pass cutoff in Hz. */
    val lowpass: Float = 8000f,
    /** 0 = pure tone, 1 = pure noise. */
    val noise: Float = 0f,
    val volume: Float = 0.5f,
)

val SOUND_EVENTS = listOf("move", "select", "back", "tab", "launch", "error", "bump", "whoosh", "seat", "hum")

/** The launch sequence's sounds: the ones a theme file from before them has no entry for (they come from the defaults). */
val LAUNCH_SOUND_EVENTS = setOf("whoosh", "seat", "hum")

val DEFAULT_SOUNDS: Map<String, SynthSpec> = linkedMapOf(
    "move" to SynthSpec("sine", listOf(880f, 988f), 18, 2, 45, 0f, 7000f, 0f, 0.32f),
    "select" to SynthSpec("triangle", listOf(659f, 988f), 45, 2, 90, 0f, 8000f, 0f, 0.5f),
    "back" to SynthSpec("triangle", listOf(740f, 494f), 45, 2, 80, 0f, 6000f, 0f, 0.45f),
    "tab" to SynthSpec("square", listOf(523f, 784f), 30, 1, 60, 0f, 3200f, 0f, 0.28f),
    "launch" to SynthSpec("triangle", listOf(523f, 659f, 784f, 1047f), 70, 3, 220, 0f, 9000f, 0f, 0.55f),
    "error" to SynthSpec("square", listOf(233f, 196f), 90, 2, 120, 0f, 2200f, 0f, 0.35f),
    "bump" to SynthSpec("sine", listOf(150f), 20, 1, 50, -6f, 2000f, 0.15f, 0.5f),
    // The launch sequence (Proposed): a whoosh while flying, a firm click on seating, a rising hum with the glow.
    "whoosh" to SynthSpec("sine", listOf(220f), 380, 90, 220, 9f, 2600f, 0.85f, 0.30f),
    "seat" to SynthSpec("square", listOf(180f, 140f), 14, 1, 70, -5f, 4200f, 0.35f, 0.55f),
    "hum" to SynthSpec("triangle", listOf(98f), 450, 120, 260, 19f, 1800f, 0.06f, 0.40f),
)

val DEFAULT_HAPTICS: Map<String, String> = linkedMapOf(
    "move" to "light",
    "select" to "medium",
    "back" to "light",
    "tab" to "light",
    "launch" to "heavy",
    "error" to "heavy",
    "bump" to "light",
    "whoosh" to "off",
    "seat" to "medium",
    "hum" to "off",
)

@Immutable @Serializable
data class HapticTokens(
    val enabled: Boolean = true,
    /** Per event: "off", "light", "medium" or "heavy". */
    val events: Map<String, String> = DEFAULT_HAPTICS,
)

/** "#RRGGBB" or "#AARRGGBB"; anything unparsable falls back. */
fun String?.toColorOr(fallback: Color): Color {
    val hex = this?.trim()?.removePrefix("#") ?: return fallback
    val value = hex.toLongOrNull(16) ?: return fallback
    return when (hex.length) {
        6 -> Color(0xFF000000 or value)
        8 -> Color(value)
        else -> fallback
    }
}

/** Phase lengths of one launch timeline, in ms (Proposed). Absolute marks are derived in `launch.LaunchTimeline`. */
@Immutable @Serializable
data class LaunchTimes(
    /** Fly (On): the tile's card rises and moves to the middle. Swap (Short): card and cartridge cross-fade in place. */
    val flyMs: Int = 420,
    /** Unbox (On only): the cartridge slides out of the card. 0 for Short. */
    val unboxMs: Int = 420,
    val slideOutMs: Int = 300,
    /** Where in the unbox the card starts to fade, and how long it takes. */
    val cardFadeAtMs: Int = 120,
    val cardFadeMs: Int = 300,
    /** Drop (On) or flight (Short): to the slot mouth. The first [dropInMs] ease in, the rest ease out. */
    val dropMs: Int = 400,
    val dropInMs: Int = 300,
    /** Seat: slide in, click at [clickMs] after the drop ends, settle by [seatMs]. */
    val seatMs: Int = 160,
    val clickMs: Int = 100,
    val glowMs: Int = 400,
    /** Absolute time the fade to black begins, and its length. */
    val fadeAtMs: Int = 1700,
    val fadeMs: Int = 300,
    val dimMs: Int = 420,
    val slotInAtMs: Int = 120,
    val slotInMs: Int = 400,
    /** B can cancel until this time; after it the cartridge has clicked in. */
    val cancelUntilMs: Int = 1300,
) {
    /** These times made safe: no negatives, ramps of at least 250 ms, the click inside the seat, the fade after the click, B closing by the click. */
    fun sanitized(): LaunchTimes {
        fun c(v: Int) = v.coerceIn(0, 60_000)
        val seat = c(seatMs)
        val click = c(clickMs).coerceAtMost(seat)
        val clickAt = c(flyMs) + c(unboxMs) + c(dropMs) + click
        return copy(
            flyMs = c(flyMs), unboxMs = c(unboxMs), slideOutMs = c(slideOutMs), cardFadeAtMs = c(cardFadeAtMs), cardFadeMs = c(cardFadeMs),
            dropMs = c(dropMs), dropInMs = c(dropInMs), seatMs = seat, clickMs = click,
            glowMs = c(glowMs).coerceAtLeast(LaunchTokens.MIN_RAMP_MS),
            fadeMs = c(fadeMs).coerceAtLeast(LaunchTokens.MIN_FLASH_RAMP_MS),
            dimMs = c(dimMs).coerceAtLeast(LaunchTokens.MIN_DIM_RAMP_MS),
            fadeAtMs = c(fadeAtMs).coerceAtLeast(clickAt),
            slotInAtMs = c(slotInAtMs), slotInMs = c(slotInMs),
            cancelUntilMs = c(cancelUntilMs).coerceAtMost(clickAt),
        )
    }
}

/**
 * The 3D launch sequence: world, timing, motion, light, material, shapes and slots. Every value is
 * Proposed in docs/DESIGN.md until approved in the workbench. The workbench preview and the
 * launcher read these same fields (see `app.wiis.designsystem.launch`).
 */
@Immutable @Serializable
data class LaunchTokens(
    // World and camera (units are dp; the top screen is (0,0)-(833,468))
    val hingeGapDp: Float = 72f,
    val eyeDp: Float = 1400f,
    val near: Float = 100f,
    val far: Float = 4000f,
    /** The slot's mouth, above the bottom screen's bottom edge (or above the top screen's, with no bottom screen). */
    val slotMouthDp: Float = 90f,
    val singleSlotDp: Float = 70f,
    val slotRiseDp: Float = 24f,
    // Timing
    val on: LaunchTimes = LaunchTimes(),
    val short: LaunchTimes = LaunchTimes(
        flyMs = 110, unboxMs = 0, slideOutMs = 0, cardFadeAtMs = 0, cardFadeMs = 110, dropMs = 480, dropInMs = 340,
        seatMs = 100, clickMs = 60, glowMs = 260, fadeAtMs = 800, fadeMs = 300, dimMs = 350, slotInAtMs = 0, slotInMs = 250,
        cancelUntilMs = 600,
    ),
    val reverseSpeed: Float = 1.5f,
    val prerollMs: Int = 350,
    val soundLeadMs: Int = 30,
    val resultWaitMs: Int = 1500,
    val holdMs: Int = 4000,
    val releaseFadeMs: Int = 300,
    val lateFailFadeMs: Int = 200,
    // Motion shape
    val cardLiftZ: Float = 180f,
    val cardScale: Float = 1.30f,
    /** The card in the middle is at least this big on its shorter side, so a small tile still covers the cartridge behind it. */
    val cardMinDp: Float = 240f,
    /** The flying card keeps at least this much of the top screen clear on every side (its size is capped to fit). */
    val cardMarginDp: Float = 16f,
    val cardCenterX: Float = 416.5f,
    val cardCenterY: Float = 190f,
    val cardTiltDeg: Float = 8f,
    val cardDriftZ: Float = 40f,
    val cartShowZ: Float = 240f,
    val cartShowScale: Float = 1.45f,
    /** The cartridge's three-quarter turn (yaw) while it is shown and dropped; it eases face-on into the slot. */
    val unboxTurnDeg: Float = 34f,
    /** Its nose-up pitch in the same view, so the top edge and thickness show. */
    val viewPitchDeg: Float = 12f,
    /** The drop is at least this long a fall, so the cartridge always falls into the slot (also with one screen). */
    val dropMinDp: Float = 40f,
    val slideOutGapDp: Float = 14f,
    val dropTipDeg: Float = 10f,
    val discTiltDeg: Float = 65f,
    val insertDepth: Float = 0.62f,
    val clickPushDp: Float = 2.5f,
    val clickReboundDp: Float = 1.5f,
    /** Share of the drop's distance covered by the ease-in part. */
    val dropSplit: Float = 0.85f,
    val shortLiftDp: Float = 60f,
    val shortStartScale: Float = 0.9f,
    // Dim, glow, fade
    val dimLight: Float = 0.60f,
    val dimDark: Float = 0.70f,
    val glowMix: Float = 0.35f,
    val glowPeak: Float = 0.55f,
    val glowRadiusDp: Float = 1300f,
    val glowSoft: Float = 0.45f,
    /** The glow's brightness falls off with distance from the slot as (1 - d/R) to this power. */
    val glowFalloff: Float = 1.2f,
    /** A brighter front rides the glow's expanding edge: its extra strength and its width as a share of the radius. */
    val glowFront: Float = 0.35f,
    val glowFrontW: Float = 0.10f,
    val ledUpMs: Int = 60,
    val ledDownMs: Int = 100,
    val ledRest: Float = 0.80f,
    // Light and material
    val keyX: Float = -0.35f,
    val keyY: Float = -0.55f,
    val keyZ: Float = 0.76f,
    val keyStrength: Float = 0.90f,
    val skyAmbient: Float = 0.55f,
    val groundAmbient: Float = 0.30f,
    val ambientTint: String = "#8A89A6",
    val specPower: Float = 40f,
    val specStrength: Float = 0.45f,
    val labelPower: Float = 90f,
    val labelStrength: Float = 0.60f,
    val rimStrength: Float = 0.25f,
    val rimPower: Float = 3f,
    val contactColor: String = "#D9B24A",
    val shellLighten: Float = 0.08f,
    val gripDarken: Float = 0.18f,
    val bezelDarken: Float = 0.40f,
    val shadowLight: Float = 0.35f,
    val shadowDark: Float = 0.50f,
    val shadowBlurDp: Float = 8f,
    val shadowBlurPerZ: Float = 0.12f,
    /** How far a shadow falls from an object's height, as a share of the key light's slope. */
    val shadowReach: Float = 0.25f,
    val lipShadeDp: Float = 14f,
    val lipShade: Float = 0.55f,
    val msaa: Int = 4,
    // Slot plates
    val slotColor: String = "#2B2A36",
    val slotLip: String = "#4A4960",
    val slotInterior: String = "#0A0A0F",
    /** Rest size per shape: width, height, thickness in dp. Shapes: card, handheld_tall, handheld_wide, cart, disc, umd, generic. */
    val sizes: Map<String, List<Float>> = DEFAULT_LAUNCH_SIZES,
    /** System id to shape. Unknown systems use "generic". */
    val systems: Map<String, String> = DEFAULT_LAUNCH_SYSTEMS,
) {
    /**
     * These tokens made safe: a camera that can project, a reverse that gets home, a glow no brighter
     * than 55 percent, and timelines whose ramps last 250 ms or more, whose fade ends after the
     * click and whose cancel window closes by the click. Applied when a theme is read.
     */
    fun sanitized(): LaunchTokens {
        val d = DEFAULT
        fun f(v: Float, def: Float, lo: Float, hi: Float) = if (v.isFinite()) v.coerceIn(lo, hi) else def
        fun i(v: Int, lo: Int, hi: Int) = v.coerceIn(lo, hi)
        // The camera: an eye in front of the glass, a near plane well inside it, a far plane beyond the near one.
        val e = if (eyeDp.isFinite() && eyeDp > 0f) eyeDp.coerceIn(MIN_EYE, MAX_EYE) else d.eyeDp
        val n = (if (near.isFinite() && near > 0f) near else d.near).coerceAtMost(e / 2f)
        val fr = if (far.isFinite() && far > n) far else n * 40f
        // Nothing may come closer to the eye than a third of its distance (a card at the eye fills the screen).
        val zMax = e * Z_SHARE
        fun z(v: Float, def: Float) = f(v, def, -zMax, zMax)
        val sz = LinkedHashMap<String, List<Float>>()
        for ((k, v) in sizes) if (v.size >= 3 && v.take(3).all { it.isFinite() && it > 0f }) sz[k] = v.take(3).map { it.coerceIn(MIN_SIZE, MAX_SIZE) }
        return copy(
            hingeGapDp = f(hingeGapDp, d.hingeGapDp, 0f, 400f), eyeDp = e, near = n, far = fr,
            slotMouthDp = f(slotMouthDp, d.slotMouthDp, 0f, 400f), singleSlotDp = f(singleSlotDp, d.singleSlotDp, 0f, 400f), slotRiseDp = f(slotRiseDp, d.slotRiseDp, 0f, 200f),
            on = on.sanitized(), short = short.sanitized(),
            reverseSpeed = if (reverseSpeed.isFinite() && reverseSpeed > 0f) reverseSpeed.coerceAtMost(10f) else d.reverseSpeed,
            prerollMs = i(prerollMs, 0, 2000), soundLeadMs = i(soundLeadMs, 0, 1000), resultWaitMs = i(resultWaitMs, 0, 10_000),
            holdMs = i(holdMs, 0, 60_000), releaseFadeMs = i(releaseFadeMs, MIN_FLASH_RAMP_MS, 5000), lateFailFadeMs = i(lateFailFadeMs, 0, 5000),
            cardLiftZ = z(cardLiftZ, d.cardLiftZ), cardScale = f(cardScale, d.cardScale, 0.2f, 4f), cardMinDp = f(cardMinDp, d.cardMinDp, 0f, 1000f),
            cardMarginDp = f(cardMarginDp, d.cardMarginDp, 0f, 100f), cardCenterX = f(cardCenterX, d.cardCenterX, 1f, 832f), cardCenterY = f(cardCenterY, d.cardCenterY, 0f, 468f),
            cardTiltDeg = f(cardTiltDeg, d.cardTiltDeg, -45f, 45f), cardDriftZ = z(cardDriftZ, d.cardDriftZ),
            cartShowZ = z(cartShowZ, d.cartShowZ), cartShowScale = f(cartShowScale, d.cartShowScale, 0.2f, 4f),
            unboxTurnDeg = f(unboxTurnDeg, d.unboxTurnDeg, -80f, 80f), viewPitchDeg = f(viewPitchDeg, d.viewPitchDeg, -60f, 60f),
            dropMinDp = f(dropMinDp, d.dropMinDp, 0f, 400f), slideOutGapDp = f(slideOutGapDp, d.slideOutGapDp, 0f, 200f),
            dropTipDeg = f(dropTipDeg, d.dropTipDeg, -45f, 45f), discTiltDeg = f(discTiltDeg, d.discTiltDeg, 0f, 85f),
            insertDepth = f(insertDepth, d.insertDepth, 0f, 1f), clickPushDp = f(clickPushDp, d.clickPushDp, 0f, 20f), clickReboundDp = f(clickReboundDp, d.clickReboundDp, 0f, 20f),
            dropSplit = f(dropSplit, d.dropSplit, 0.05f, 0.95f), shortLiftDp = z(shortLiftDp, d.shortLiftDp), shortStartScale = f(shortStartScale, d.shortStartScale, 0.2f, 2f),
            dimLight = f(dimLight, d.dimLight, 0f, MAX_DIM), dimDark = f(dimDark, d.dimDark, 0f, MAX_DIM), glowMix = f(glowMix, d.glowMix, 0f, 1f),
            glowPeak = f(glowPeak, MAX_GLOW, 0f, MAX_GLOW), glowRadiusDp = f(glowRadiusDp, d.glowRadiusDp, 50f, 5000f), glowSoft = f(glowSoft, d.glowSoft, 0f, 1f),
            glowFalloff = f(glowFalloff, d.glowFalloff, 0.1f, 8f), glowFront = f(glowFront, d.glowFront, 0f, 1f), glowFrontW = f(glowFrontW, d.glowFrontW, 0.01f, 1f),
            ledUpMs = i(ledUpMs, 0, 2000), ledDownMs = i(ledDownMs, 0, 2000), ledRest = f(ledRest, d.ledRest, 0f, 1f),
            keyX = f(keyX, d.keyX, -1f, 1f), keyY = f(keyY, d.keyY, -1f, 1f), keyZ = f(keyZ, d.keyZ, 0.2f, 1f), keyStrength = f(keyStrength, d.keyStrength, 0f, 2f),
            skyAmbient = f(skyAmbient, d.skyAmbient, 0f, 1.5f), groundAmbient = f(groundAmbient, d.groundAmbient, 0f, 1.5f),
            specPower = f(specPower, d.specPower, 1f, 500f), specStrength = f(specStrength, d.specStrength, 0f, 2f),
            labelPower = f(labelPower, d.labelPower, 1f, 500f), labelStrength = f(labelStrength, d.labelStrength, 0f, 2f),
            rimStrength = f(rimStrength, d.rimStrength, 0f, 2f), rimPower = f(rimPower, d.rimPower, 0.1f, 20f),
            shellLighten = f(shellLighten, d.shellLighten, 0f, 1f), gripDarken = f(gripDarken, d.gripDarken, 0f, 1f), bezelDarken = f(bezelDarken, d.bezelDarken, 0f, 1f),
            shadowLight = f(shadowLight, d.shadowLight, 0f, 1f), shadowDark = f(shadowDark, d.shadowDark, 0f, 1f), shadowBlurDp = f(shadowBlurDp, d.shadowBlurDp, 0f, 100f),
            shadowBlurPerZ = f(shadowBlurPerZ, d.shadowBlurPerZ, 0f, 2f), shadowReach = f(shadowReach, d.shadowReach, 0f, 2f),
            lipShadeDp = f(lipShadeDp, d.lipShadeDp, 0f, 100f), lipShade = f(lipShade, d.lipShade, 0f, 1f), msaa = i(msaa, 0, 8),
            ambientTint = hex(ambientTint, d.ambientTint), contactColor = hex(contactColor, d.contactColor),
            slotColor = hex(slotColor, d.slotColor), slotLip = hex(slotLip, d.slotLip), slotInterior = hex(slotInterior, d.slotInterior),
            sizes = sz,
        )
    }

    private fun hex(v: String, def: String) = if (HEX.matches(v)) v else def

    companion object {
        private val HEX = Regex("#?[0-9A-Fa-f]{6}")
        /** The glow is never more opaque than this (plan check 8). */
        const val MAX_GLOW = 0.55f
        /** Dim, glow and fade are each a ramp at least this long, so no brightness step is a flash. */
        const val MIN_RAMP_MS = 250
        /** The dim and the fade change the whole screen's brightness, so over a near-white interface they need 300 ms to stay under a 15 percent step in 50 ms. */
        const val MIN_FLASH_RAMP_MS = 300
        /**
         * The dim is the biggest brightness change (up to 70 percent of a near-white interface), so its smoothest steepest part, 1.5 times the
         * average, must stay under a 15 percent step in 50 ms: 0.70 * 1.5 * 50 / 350.
         */
        const val MIN_DIM_RAMP_MS = 350
        const val MAX_DIM = 0.7f
        const val MIN_EYE = 300f
        const val MAX_EYE = 20_000f
        /** No object may be nearer the eye than this share of the eye distance from the glass. */
        const val Z_SHARE = 0.6f
        const val MIN_SIZE = 1f
        const val MAX_SIZE = 1000f
        private val DEFAULT = LaunchTokens()
    }
}

val DEFAULT_LAUNCH_SIZES: Map<String, List<Float>> = linkedMapOf(
    "card" to listOf(106f, 112f, 8f),
    "handheld_tall" to listOf(98f, 110f, 14f),
    "handheld_wide" to listOf(132f, 80f, 14f),
    "cart" to listOf(132f, 112f, 22f),
    "disc" to listOf(150f, 150f, 4f),
    "umd" to listOf(116f, 118f, 9f),
    "generic" to listOf(96f, 108f, 12f),
)

val DEFAULT_LAUNCH_SYSTEMS: Map<String, String> = linkedMapOf(
    "nes" to "cart", "snes" to "cart", "n64" to "cart", "genesis" to "cart",
    "gb" to "handheld_tall", "gbc" to "handheld_tall", "gba" to "handheld_wide",
    "nds" to "card", "n3ds" to "card",
    "psx" to "disc", "ps2" to "disc", "gc" to "disc", "wii" to "disc", "wiiu" to "disc", "xbox360" to "disc",
    "psp" to "umd",
    "switch" to "generic", "steam" to "generic",
)
