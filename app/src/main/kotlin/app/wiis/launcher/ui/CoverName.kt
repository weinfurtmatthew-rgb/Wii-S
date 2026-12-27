package app.wiis.launcher.ui

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import app.wiis.emulator.oneSpaced
import java.text.BreakIterator
import java.util.Locale

/** The smallest a name is set on a card so that its longest word fits, in sp. */
private const val MIN_SIZE = 12f

/** No card has room for more of a name than this many characters. */
private const val MOST_CHARS = 200

/** How many times a name has been measured: a test watches that redrawing a card doesn't measure again. */
@VisibleForTesting
internal var nameMeasures = 0

/** A piece of a name that is never broken: a word, or one Japanese, Chinese or Korean character or emoji. */
internal class NamePiece(val text: String, val spaceBefore: Boolean)

private fun breaksAnywhere(c: Int): Boolean = c >= 0x1F000 || c in 0x2600..0x27BF || c in 0x3000..0x30FF || c in 0xFF00..0xFFEF ||
    Character.UnicodeScript.of(c).let {
        it == Character.UnicodeScript.HAN || it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA ||
            it == Character.UnicodeScript.HANGUL
    }

private fun characters(text: String): List<String> = cuts(text, BreakIterator.getCharacterInstance())

/** Thai is written without spaces between words: its dictionary says where one ends. */
private fun words(token: String): List<String> =
    if (!isThai(token)) listOf(token)
    else cuts(token, BreakIterator.getLineInstance(Locale("th")))

private fun isThai(text: String): Boolean = text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.THAI }

private fun cuts(text: String, at: BreakIterator): List<String> {
    at.setText(text)
    val out = mutableListOf<String>()
    var from = at.first()
    var to = at.next()
    while (to != BreakIterator.DONE) {
        out += text.substring(from, to)
        from = to
        to = at.next()
    }
    return out
}

/** The pieces of [title]: its words (Thai's found by dictionary), and each Japanese, Chinese or Korean character and emoji by itself. */
internal fun namePieces(title: String): List<NamePiece> {
    val out = mutableListOf<NamePiece>()
    for (token in oneSpaced(title).split(' ')) {
        var space = out.isNotEmpty()
        val word = StringBuilder()
        fun add(text: String) {
            out += NamePiece(text, space)
            space = false
        }
        for (segment in words(token)) {
            for (c in characters(segment)) {
                if (breaksAnywhere(c.codePointAt(0))) {
                    if (word.isNotEmpty()) add(word.toString())
                    word.clear()
                    add(c)
                } else {
                    word.append(c)
                }
            }
            if (word.isNotEmpty()) add(word.toString())
            word.clear()
        }
    }
    return out
}

internal fun List<NamePiece>.joined(): String = buildString { this@joined.forEach { if (it.spaceBefore) append(' '); append(it.text) } }

/** The first [n] pieces, cut short: their text without trailing punctuation, then "…". */
internal fun List<NamePiece>.cutAfter(n: Int): String = take(n).joined().trimEnd(' ', '-', ':', ',', '.', '(', '&', '–', '…') + "…"

/** The largest n in 1..[most] that [fits], or 0. */
internal fun longest(most: Int, fits: (Int) -> Boolean): Int {
    var low = 0
    var high = most
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (fits(mid)) low = mid else high = mid - 1
    }
    return low
}

private class Fitted(val text: String, val style: TextStyle)

/**
 * The name as a box of [width] by [height] px shows it, or null when not even a cut one fits whole.
 * A Latin word is never broken over two lines: the name is set smaller until its longest word fits,
 * down to [smallest] sp. A word still too wide is cut with "…" and the name ends there. A name that needs
 * more lines or height than there is ends after a word, in "…". With [wholeOnly] it is all or nothing;
 * with [shrinkFirst] it is set smaller for height too, and cut only if it is not whole even at [smallest].
 * A run of Thai the dictionary does not break, still too wide, is broken between its letters instead.
 */
private fun fitName(title: String, base: TextStyle, width: Int, height: Int, maxLines: Int, wholeOnly: Boolean, smallest: Float, measurer: TextMeasurer, shrinkFirst: Boolean): Fitted? {
    val all = namePieces(title)
    var chars = 0
    var pieces = all.takeWhile { chars += it.text.length + 1; chars <= MOST_CHARS || chars == it.text.length + 1 }
    if (pieces.isEmpty()) return null
    val complete = pieces.size == all.size
    val floor = minOf(smallest, base.fontSize.value)
    var style = base

    fun widthOf(text: String): Int {
        nameMeasures++
        return measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
    }
    fun fits(text: String): Boolean {
        nameMeasures++
        val laid = measurer.measure(text, style, constraints = Constraints(maxWidth = width))
        return laid.lineCount <= maxLines && laid.size.height <= height && laid.size.width <= width
    }
    fun smaller() {
        style = style.copy(fontSize = (style.fontSize.value - 0.5f).coerceAtLeast(floor).sp)
    }
    /** [word] cut to the line, with "…"; null when not even one character of it fits. */
    fun cutWord(word: String): String? {
        val letters = characters(word.take(MOST_CHARS))
        val n = longest(letters.size) { widthOf(letters.take(it).joinToString("") + "…") <= width }
        return if (n == 0) null else letters.take(n).joinToString("") + "…"
    }

    // A word that fits at one size fits at every smaller one, so only those still too wide are measured again.
    fun tooWide(): List<String> {
        var wide = pieces.map { it.text }.distinct().filter { widthOf(it) > width }
        while (wide.isNotEmpty() && style.fontSize.value > floor) {
            smaller()
            wide = wide.filter { widthOf(it) > width }
        }
        return wide
    }
    var wide = tooWide()
    val runs = wide.filter(::isThai)
    if (runs.isNotEmpty()) {
        // Its letters are the pieces now, so the size starts over.
        pieces = pieces.flatMap { piece ->
            if (piece.text !in runs) listOf(piece)
            else characters(piece.text.take(MOST_CHARS)).mapIndexed { i, c -> NamePiece(c, i == 0 && piece.spaceBefore) }
        }
        style = base
        wide = tooWide()
    }
    val whole = complete && wide.isEmpty()
    if (whole) {
        val text = pieces.joined()
        if (fits(text)) return Fitted(text, style)
        while ((wholeOnly || shrinkFirst) && style.fontSize.value > floor) {
            smaller()
            if (fits(text)) return Fitted(text, style)
        }
    }
    if (wholeOnly) return null

    // Everything up to the first word that is too wide, then as much of that word as its line takes.
    val at = pieces.indexOfFirst { it.text in wide }
    val shown = if (at < 0) {
        pieces
    } else {
        val last = cutWord(pieces[at].text)
        pieces.take(at) + listOfNotNull(last?.let { NamePiece(it, pieces[at].spaceBefore) })
    }
    if (shown.isEmpty()) return null
    if (at >= 0 && shown.size > at && shown.joined().let(::fits)) return Fitted(shown.joined(), style)
    val most = if (at < 0) shown.size else at
    val n = longest(most) { fits(shown.cutAfter(it)) }
    if (n > 0) return Fitted(shown.cutAfter(n), style)
    return cutWord(pieces[0].text)?.takeIf(::fits)?.let { Fitted(it, style) }
}

/**
 * The size in sp that [CoverName] draws [title] at in a box of [width] by [height] px, so that what is
 * said beside a name is never set larger than it. The style's own size where nothing is drawn.
 */
@Composable
internal fun coverNameSize(title: String, style: TextStyle, width: Int, height: Int = Constraints.Infinity, maxLines: Int = 1, wholeOnly: Boolean = false, smallest: Float = MIN_SIZE, shrinkFirst: Boolean = false): Float {
    val measurer = rememberTextMeasurer()
    return remember(title, style, width, height, maxLines, wholeOnly, smallest, shrinkFirst, measurer) {
        fitName(title, style, width, height, maxLines, wholeOnly, smallest, measurer, shrinkFirst)?.style?.fontSize?.value ?: style.fontSize.value
    }
}

/**
 * A game's name where it stands for the cover, or on one: see [fitName]. When no whole line fits,
 * nothing is drawn. A screen reader gets the whole name either way. It is measured again only when
 * the name, its style or its box changes. [instead] is drawn where no name is.
 */
@Composable
internal fun CoverName(title: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 4, wholeOnly: Boolean = false, align: Alignment = Alignment.Center, smallest: Float = MIN_SIZE, shrinkFirst: Boolean = false, instead: (@Composable () -> Unit)? = null) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = align) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val fitted = remember(title, style, width, height, maxLines, wholeOnly, smallest, shrinkFirst, measurer) {
            fitName(title, style, width, height, maxLines, wholeOnly, smallest, measurer, shrinkFirst)
        }
        val spoken = if (fitted?.text != title) Modifier.semantics { contentDescription = title } else Modifier
        // A line left out takes no height, and is still read out. (A box of a set size, as a cover's, keeps its node.)
        val none = fitted == null && constraints.minHeight == 0
        Text(fitted?.text.orEmpty(), style = fitted?.style ?: style, maxLines = if (fitted == null) 1 else maxLines, overflow = TextOverflow.Ellipsis, modifier = if (none) spoken.height(0.dp) else spoken)
        if (fitted == null) instead?.invoke()
    }
}
