package app.wiis.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser

/**
 * A line drawing for Settings (original art, on a 160 × 120 grid): [lines] in the text colour,
 * [accent] in the theme's accent. The same path data as ILLUSTRATIONS in design/workbench.html.
 */
class LineArt(val lines: String, val accent: String = "")

/**
 * Settings' drawings (original line art, 160 × 120 grid, stroke only; each has one accent part):
 * the three cards ("thor", "wiis", "help"), the rows' details ("wifi", "bluetooth", "controllers",
 * "screen", "sound", "battery", "storage", "time", "theme", "art", "widgets", "games", "bottom",
 * "ra", "report", "about") and four more rows ("sounds" for Menu sounds, "hints" for Clock, hints &
 * motion, "home" for Home app, "android" for Android settings). Readable from about 96 dp tall.
 */
val ILLUSTRATIONS: Map<String, LineArt> = mapOf(
    // My Thor: the clamshell open, both screens, sticks, d-pad and buttons
    "thor" to LineArt(
        "M47 8h66a9 9 0 0 1 9 9v32a9 9 0 0 1-9 9h-66a9 9 0 0 1-9-9v-32a9 9 0 0 1 9-9zM42 63h76a10 10 0 0 1 10 10v28a10 10 0 0 1-10 10h-76a10 10 0 0 1-10-10v-28a10 10 0 0 1 10-10zM65 69h30a3 3 0 0 1 3 3v21a3 3 0 0 1-3 3h-30a3 3 0 0 1-3-3v-21a3 3 0 0 1 3-3zM54 60.5h8M98 60.5h8M40 77a7 7 0 1 0 14 0a7 7 0 1 0-14 0zM44.6 77a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0-4.8 0zM47 89.5v11M41.5 95h11M110.8 71.5a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0-4.4 0zM110.8 82.5a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0-4.4 0zM105.3 77a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0-4.4 0zM116.3 77a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0-4.4 0zM107 97a6 6 0 1 0 12 0a6 6 0 1 0-12 0zM74 103.5h.01M86 103.5h.01",
        "M49 15h62a3 3 0 0 1 3 3v30a3 3 0 0 1-3 3h-62a3 3 0 0 1-3-3v-30a3 3 0 0 1 3-3zM60 40l9-9 7 6 6-5 12 10",
    ),
    // Wii-S: Home's tiles and the focused cover with its ring
    "wiis" to LineArt(
        "M39 22h28a9 9 0 0 1 9 9v60a9 9 0 0 1-9 9h-28a9 9 0 0 1-9-9v-60a9 9 0 0 1 9-9zM39 42a5 5 0 1 0 10 0a5 5 0 1 0-10 0zM37 86l11-14 8 8 7-8 8 14M96 22h12a8 8 0 0 1 8 8v20a8 8 0 0 1-8 8h-12a8 8 0 0 1-8-8v-20a8 8 0 0 1 8-8zM132 22h12a8 8 0 0 1 8 8v20a8 8 0 0 1-8 8h-12a8 8 0 0 1-8-8v-20a8 8 0 0 1 8-8zM96 64h12a8 8 0 0 1 8 8v20a8 8 0 0 1-8 8h-12a8 8 0 0 1-8-8v-20a8 8 0 0 1 8-8zM132 64h12a8 8 0 0 1 8 8v20a8 8 0 0 1-8 8h-12a8 8 0 0 1-8-8v-20a8 8 0 0 1 8-8zM94.5 40a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0-15 0zM102 36v4.5l3 2M131 34h14M131 40h14M131 46h9M102 76v12M96 82h12M131 92v-6M138 92v-12M145 92v-8M85 4.5Q86.4 9.6 91.5 11Q86.4 12.4 85 17.5Q83.6 12.4 78.5 11Q83.6 9.6 85 4.5z",
        "M38 16h30a14 14 0 0 1 14 14v62a14 14 0 0 1-14 14h-30a14 14 0 0 1-14-14v-62a14 14 0 0 1 14-14z",
    ),
    // Accounts & help: a trophy and a speech bubble with a question mark
    "help" to LineArt(
        "M26 30h40v14a20 20 0 0 1-40 0zM26 35h-5a8 8 0 0 0 8.5 13.5M66 35h5a8 8 0 0 1-8.5 13.5M46 64v10M37 74h18a3 3 0 0 1 3 3v4a3 3 0 0 1-3 3h-18a3 3 0 0 1-3-3v-4a3 3 0 0 1 3-3zM28 94h36M94 18h36a14 14 0 0 1 14 14v18a14 14 0 0 1-14 14h-20l-15 13v-13h-1a14 14 0 0 1-14-14v-18a14 14 0 0 1 14-14zM46 35.5L47.9 40.4L53.1 40.7L49 44L50.4 49.1L46 46.2L41.6 49.1L43 44L38.9 40.7L44.1 40.4z",
        "M104 33.5a8 8 0 1 1 11.5 7.2c-2.7 1.3-3.5 2.8-3.5 5.4v1.2M112 55h.01",
    ),
    // a router and its waves
    "wifi" to LineArt(
        "M45 70h70a9 9 0 0 1 9 9v10a9 9 0 0 1-9 9h-70a9 9 0 0 1-9-9v-10a9 9 0 0 1 9-9zM52 84h.01M60 84h.01M68 84h.01M90 84h20M50 70l-5-30M110 70l5-30M50 98v5M110 98v5",
        "M72.9 56.9A10 10 0 0 1 87.1 56.9M65.2 49.2A21 21 0 0 1 94.8 49.2M57.4 41.4A32 32 0 0 1 102.6 41.4M80 62h.01",
    ),
    // a controller and earbuds with the rune
    "bluetooth" to LineArt(
        "M31.1 62.2H68.9C78.4 62.2 82.3 68.3 84 79.4L85.7 90.6C87 98.4 80.1 101.8 75.4 96.6L68.1 88H31.9L24.6 96.6C19.9 101.8 13 98.4 14.3 90.6L16 79.4C17.8 68.3 21.6 62.2 31.1 62.2ZM30.2 69.1V79.4M25.1 74.3H35.4M68 69.6a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0zM68 79a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0zM63.2 74.3a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0zM72.7 74.3a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0zM38.8 81.2a3.4 3.4 0 1 0 6.9 0a3.4 3.4 0 1 0-6.9 0zM54.3 81.2a3.4 3.4 0 1 0 6.9 0a3.4 3.4 0 1 0-6.9 0zM105.5 64a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0zM110.8 71.9v15a3.2 3.2 0 0 0 6.4 0v-15M129.5 70a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0zM134.8 77.9v15a3.2 3.2 0 0 0 6.4 0v-15",
        "M72.3 25L87.8 39L80 46L80 18L87.8 25L72.3 39",
    ),
    // a gamepad
    "controllers" to LineArt(
        "M44.8 36.4H115.2C132.8 36.4 140 47.6 143.2 68.4L146.4 89.2C148.8 103.6 136 110 127.2 100.4L113.6 84.4H46.4L32.8 100.4C24 110 11.2 103.6 13.6 89.2L16.8 68.4C20 47.6 27.2 36.4 44.8 36.4ZM43.2 49.2V68.4M33.6 58.8H52.8M59.2 71.6a6.4 6.4 0 1 0 12.8 0a6.4 6.4 0 1 0-12.8 0zM88 71.6a6.4 6.4 0 1 0 12.8 0a6.4 6.4 0 1 0-12.8 0zM16 40l-6-4M14 52H7M144 40l6-4M146 52h7",
        "M113.4 50a3.4 3.4 0 1 0 6.7 0a3.4 3.4 0 1 0-6.7 0zM113.4 67.6a3.4 3.4 0 1 0 6.7 0a3.4 3.4 0 1 0-6.7 0zM104.6 58.8a3.4 3.4 0 1 0 6.7 0a3.4 3.4 0 1 0-6.7 0zM122.2 58.8a3.4 3.4 0 1 0 6.7 0a3.4 3.4 0 1 0-6.7 0z",
    ),
    // a sun over a screen
    "screen" to LineArt(
        "M37 56h86a9 9 0 0 1 9 9v34a9 9 0 0 1-9 9h-86a9 9 0 0 1-9-9v-34a9 9 0 0 1 9-9zM46 84h68M86.5 84a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0-11 0z",
        "M72 30a8 8 0 1 0 16 0a8 8 0 1 0-16 0zM93 30L98 30M89.2 39.2L92.7 42.7M80 43L80 48M70.8 39.2L67.3 42.7M67 30L62 30M70.8 20.8L67.3 17.3M80 17L80 12M89.2 20.8L92.7 17.3",
    ),
    // a speaker and its waves
    "sound" to LineArt(
        "M44 48h12l20-17v58l-20-17H44a4 4 0 0 1-4-4V52a4 4 0 0 1 4-4z",
        "M90.3 49.7A16 16 0 0 1 90.3 70.3M101 40.7A30 30 0 0 1 101 79.3M111.7 31.7A44 44 0 0 1 111.7 88.3",
    ),
    // a battery and a bolt
    "battery" to LineArt(
        "M33 38h82a11 11 0 0 1 11 11v26a11 11 0 0 1-11 11h-82a11 11 0 0 1-11-11v-26a11 11 0 0 1 11-11zM126 52h3a5 5 0 0 1 5 5v10a5 5 0 0 1-5 5h-3M38 52v20M50 52v20M62 52v20M74 52v20",
        "M104 42l-14 22h12l-6 18 16-24h-12l6-16z",
    ),
    // not charging: no bolt, the charge drawn as bars
    "battery_idle" to LineArt(
        "M33 38h82a11 11 0 0 1 11 11v26a11 11 0 0 1-11 11h-82a11 11 0 0 1-11-11v-26a11 11 0 0 1 11-11zM126 52h3a5 5 0 0 1 5 5v10a5 5 0 0 1-5 5h-3",
        "M40 52v20M56 52v20M72 52v20M88 52v20",
    ),
    // an SD card and a drive
    "storage" to LineArt(
        "M36 24h28l12 12v62a5 5 0 0 1-5 5H36a5 5 0 0 1-5-5V29a5 5 0 0 1 5-5zM41 31v10M48 31v10M55 31v10M62 31v10M42 88h22M97 30h32a9 9 0 0 1 9 9v56a9 9 0 0 1-9 9h-32a9 9 0 0 1-9-9v-56a9 9 0 0 1 9-9zM110 60a3 3 0 1 0 6 0a3 3 0 1 0-6 0zM128 92l-11-21M97 96h.01",
        "M96 60a17 17 0 1 0 34 0a17 17 0 1 0-34 0z",
    ),
    // a calendar and a clock
    "time" to LineArt(
        "M28 34h40a8 8 0 0 1 8 8v44a8 8 0 0 1-8 8h-40a8 8 0 0 1-8-8v-44a8 8 0 0 1 8-8zM20 50h56M34 28v12M62 28v12M31 62h.01M41 62h.01M51 62h.01M61 62h.01M31 72h.01M41 72h.01M51 72h.01M61 72h.01M31 82h.01M41 82h.01M51 82h.01M61 82h.01M81 62a29 29 0 1 0 58 0a29 29 0 1 0-58 0zM134 62L130 62M110 86L110 82M86 62L90 62M110 38L110 42",
        "M110 46v16l10 7",
    ),
    // a palette and a brush
    "theme" to LineArt(
        "M72 18c-30 0-52 20-52 44 0 22 18 40 42 40 9 0 12-6 8-12-4-6 0-12 7-12h13c18 0 30-9 30-24 0-20-21-36-48-36zM40.5 52a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0-11 0zM56.5 36a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0-11 0zM80.5 34a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0-11 0zM38.5 76a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0-11 0zM152 18l-30 40",
        "M122 58c-6-1-12 3-13 9-1 5-3 9-8 11 9 4 22 1 26-9 1-4-1-9-5-11z",
    ),
    // stacked box covers
    "art" to LineArt(
        "M41 42h40a7 7 0 0 1 7 7v56a7 7 0 0 1-7 7h-40a7 7 0 0 1-7-7v-56a7 7 0 0 1 7-7zM48 42v-5a7 7 0 0 1 7-7h40a7 7 0 0 1 7 7v58a7 7 0 0 1-7 7h-7M62 30v-5a7 7 0 0 1 7-7h40a7 7 0 0 1 7 7v58a7 7 0 0 1-7 7h-7M34 54h54",
        "M46 68a5 5 0 1 0 10 0a5 5 0 1 0-10 0zM42 100l12-14 8 8 8-9 12 15",
    ),
    // three widget tiles
    "widgets" to LineArt(
        "M36 20h34a12 12 0 0 1 12 12v56a12 12 0 0 1-12 12h-34a12 12 0 0 1-12-12v-56a12 12 0 0 1 12-12zM36 50a17 17 0 1 0 34 0a17 17 0 1 0-34 0zM40 84h26M100 20h28a10 10 0 0 1 10 10v16a10 10 0 0 1-10 10h-28a10 10 0 0 1-10-10v-16a10 10 0 0 1 10-10zM104 46h20a6 6 0 0 0 0-12 9 9 0 0 0-17-2 7 7 0 0 0-3 14zM100 64h28a10 10 0 0 1 10 10v16a10 10 0 0 1-10 10h-28a10 10 0 0 1-10-10v-16a10 10 0 0 1 10-10zM102 90v-8M112 90v-14M122 90v-10",
        "M53 40v10l7 5",
    ),
    // a folder with cartridges
    "games" to LineArt(
        "M24 52V22a5 5 0 0 1 5-5h22l7 7h68a5 5 0 0 1 5 5v23M18 52h124l-9 46a6 6 0 0 1-6 5H33a6 6 0 0 1-6-5zM40 52V34a4 4 0 0 1 4-4h22a4 4 0 0 1 4 4v18M47 37h16",
        "M82 52V38a4 4 0 0 1 4-4h24a4 4 0 0 1 4 4v14M89 41h18",
    ),
    // the two screens, the lower one highlighted
    "bottom" to LineArt(
        "M45 8h70a9 9 0 0 1 9 9v32a9 9 0 0 1-9 9h-70a9 9 0 0 1-9-9v-32a9 9 0 0 1 9-9zM47 15h66a3 3 0 0 1 3 3v30a3 3 0 0 1-3 3h-66a3 3 0 0 1-3-3v-30a3 3 0 0 1 3-3zM40 63h80a10 10 0 0 1 10 10v28a10 10 0 0 1-10 10h-80a10 10 0 0 1-10-10v-28a10 10 0 0 1 10-10zM39 78a5 5 0 1 0 10 0a5 5 0 1 0-10 0zM44 90v10M39 95h10M111 78a5 5 0 1 0 10 0a5 5 0 1 0-10 0zM116 95h.01",
        "M61 69h38a3 3 0 0 1 3 3v28a3 3 0 0 1-3 3h-38a3 3 0 0 1-3-3v-28a3 3 0 0 1 3-3zM84 88a4 4 0 1 0 8 0a4 4 0 1 0-8 0zM79.5 84.9A9 9 0 0 1 96.5 84.9",
    ),
    // a trophy with a star
    "ra" to LineArt(
        "M56 22h48v22a24 24 0 0 1-48 0zM56 28H47a10 10 0 0 0 10.5 16M104 28h9a10 10 0 0 1-10.5 16M80 68v12M68 80h24a4 4 0 0 1 4 4v4a4 4 0 0 1-4 4h-24a4 4 0 0 1-4-4v-4a4 4 0 0 1 4-4zM56 104h48M30 27Q31.5 32.5 37 34Q31.5 35.5 30 41Q28.5 35.5 23 34Q28.5 32.5 30 27zM130 52Q131.3 56.7 136 58Q131.3 59.3 130 64Q128.7 59.3 124 58Q128.7 56.7 130 52zM36 74h.01M124 22h.01",
        "M80 31L82.7 38.3L90.5 38.6L84.4 43.4L86.5 50.9L80 46.6L73.5 50.9L75.6 43.4L69.5 38.6L77.3 38.3z",
    ),
    // a clipboard
    "report" to LineArt(
        "M51 18h58a9 9 0 0 1 9 9v76a9 9 0 0 1-9 9h-58a9 9 0 0 1-9-9v-76a9 9 0 0 1 9-9zM56 46h48M56 60h48M56 74h30M56 92l6 6 12-12",
        "M68 11h24a6 6 0 0 1 6 6v3a6 6 0 0 1-6 6h-24a6 6 0 0 1-6-6v-3a6 6 0 0 1 6-6z",
    ),
    // an info card
    "about" to LineArt(
        "M31 24h98a11 11 0 0 1 11 11v52a11 11 0 0 1-11 11h-98a11 11 0 0 1-11-11v-52a11 11 0 0 1 11-11zM84 46h40M84 60h32M84 74h36M32 108h96",
        "M35 61a17 17 0 1 0 34 0a17 17 0 1 0-34 0zM52 57v13M52 52h.01",
    ),
    // Menu sounds: two notes
    "sounds" to LineArt(
        "M64 86V36l50-12v50M64 48l50-12M44 86a10 10 0 1 0 20 0a10 10 0 1 0-20 0zM94 74a10 10 0 1 0 20 0a10 10 0 1 0-20 0z",
        "M125 27.9A14 14 0 0 1 131.2 44.8M130 19.2A24 24 0 0 1 140.6 48.2",
    ),
    // Clock, hints & motion: a clock, a button hint and motion lines
    "hints" to LineArt(
        "M24 48a24 24 0 1 0 48 0a24 24 0 1 0-48 0zM48 34v14l9 6M95 36h36a13 13 0 0 1 13 13v0a13 13 0 0 1-13 13h-36a13 13 0 0 1-13-13v0a13 13 0 0 1 13-13zM116 49h20M86 82h46M100 94h46M86 106h22",
        "M87.5 49a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0-15 0zM92.5 52.5l2.5-7 2.5 7M93.3 50.5h3.4",
    ),
    // Home app: a house
    "home" to LineArt(
        "M28 60L80 18l52 42M40 50v54h80V50M54 58h10a4 4 0 0 1 4 4v8a4 4 0 0 1-4 4h-10a4 4 0 0 1-4-4v-8a4 4 0 0 1 4-4zM96 58h10a4 4 0 0 1 4 4v8a4 4 0 0 1-4 4h-10a4 4 0 0 1-4-4v-8a4 4 0 0 1 4-4zM114 32V20h10v20",
        "M75 76h10a5 5 0 0 1 5 5v18a5 5 0 0 1-5 5h-10a5 5 0 0 1-5-5v-18a5 5 0 0 1 5-5z",
    ),
    // Android settings: a gear and sliders
    "android" to LineArt(
        "M79.1 50.4L80.6 55.7L87.8 56.5L87.8 63.5L80.6 64.3L79.1 69.6L76.5 74.4L81 80L76 85L70.4 80.5L65.6 83.1L60.3 84.6L59.5 91.8L52.5 91.8L51.7 84.6L46.4 83.1L41.6 80.5L36 85L31 80L35.5 74.4L32.9 69.6L31.4 64.3L24.2 63.5L24.2 56.5L31.4 55.7L32.9 50.4L35.5 45.6L31 40L36 35L41.6 39.5L46.4 36.9L51.7 35.4L52.5 28.2L59.5 28.2L60.3 35.4L65.6 36.9L70.4 39.5L76 35L81 40L76.5 45.6zM100 36h46M100 60h46M100 84h46M110.5 36a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0-11 0zM128.5 60a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0-11 0zM102.5 84a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0-11 0z",
        "M46 60a10 10 0 1 0 20 0a10 10 0 1 0-20 0z",
    ),
)

@Composable
fun Illustration(id: String, modifier: Modifier, color: Color, accent: Color, strokeUnits: Float = 2.2f) {
    val art = ILLUSTRATIONS[id] ?: ILLUSTRATIONS.getValue("help")
    val lines = remember(art) { PathParser().parsePathString(art.lines).toPath() }
    val accentPath = remember(art) { art.accent.takeIf { it.isNotEmpty() }?.let { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier) {
        val u = minOf(size.width / 160f, size.height / 120f)
        val dx = (size.width - 160f * u) / 2f
        val dy = (size.height - 120f * u) / 2f
        val m = Matrix().apply { translate(dx, dy); scale(u, u) }
        val stroke = Stroke(width = strokeUnits * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        accentPath?.let { drawPath(Path().apply { addPath(it); transform(m) }, accent, style = stroke) }
        drawPath(Path().apply { addPath(lines); transform(m) }, color, style = stroke)
    }
}
