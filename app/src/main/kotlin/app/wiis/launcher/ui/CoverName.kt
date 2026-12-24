package app.wiis.launcher.ui

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.BoxWithConstraints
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
import java.text.BreakIterator

/** The smallest a name is set on a card so that its longest word fits, in sp. */
private const val MIN_SIZE = 12f

/** No card has room for more of a name than this many characters. */
private const val MOST_CHARS = 200

/** How many times a name has been measured: a test watches that redrawing a card doesn't measure again. */
@VisibleForTesting
internal var nameMeasures = 0

/** [title] with every run of white space (new lines and tabs too) as one space. */
internal fun oneSpaced(title: String): String = title.split(Regex("[\\s\\p{Z}\\u0085]+")).filter { it.isNotEmpty() }.joinToString(" ")

/** A piece of a name that is never broken: a word, or one character of a script written without spaces. */
internal class NamePiece(val text: String, val spaceBefore: Boolean)

private fun breaksAnywhere(c: Int): Boolean = c >= 0x1F000 || c in 0x2600..0x27BF || c in 0x3000..0x30FF || c in 0xFF00..0xFFEF ||
    Character.UnicodeScript.of(c).let {
        it == Character.UnicodeScript.HAN || it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA ||
            it == Character.UnicodeScript.HANGUL || it == Character.UnicodeScript.THAI
    }

private fun characters(text: String): List<String> {
    val at = BreakIterator.getCharacterInstance().apply { setText(text) }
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

/** The pieces of [title]: its words, and each Japanese, Chinese or Korean character and emoji by itself. */
internal fun namePieces(title: String): List<NamePiece> {
    val out = mutableListOf<NamePiece>()
    for (token in oneSpaced(title).split(' ')) {
        var space = out.isNotEmpty()
        val word = StringBuilder()
        fun add(text: String) {
            out += NamePiece(text, space)
            space = false
        }
        for (c in characters(token)) {
            if (breaksAnywhere(c.codePointAt(0))) {
                if (word.isNotEmpty()) add(word.toString())
                word.clear()
                add(c)
            } else {
                word.append(c)
            }
        }
        if (word.isNotEmpty()) add(word.toString())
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
 * more lines or height than there is ends after a word, in "…". With [wholeOnly] it is all or nothing.
 */
private fun fitName(title: String, base: TextStyle, width: Int, height: Int, maxLines: Int, wholeOnly: Boolean, smallest: Float, measurer: TextMeasurer): Fitted? {
    val all = namePieces(title)
    var chars = 0
    val pieces = all.takeWhile { chars += it.text.length + 1; chars <= MOST_CHARS || chars == it.text.length + 1 }
    if (pieces.isEmpty()) return null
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
    var wide = pieces.map { it.text }.distinct().filter { widthOf(it) > width }
    while (wide.isNotEmpty() && style.fontSize.value > floor) {
        smaller()
        wide = wide.filter { widthOf(it) > width }
    }
    val whole = pieces.size == all.size && wide.isEmpty()
    if (whole) {
        val text = pieces.joined()
        if (fits(text)) return Fitted(text, style)
        while (wholeOnly && style.fontSize.value > floor) {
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
 * A game's name where it stands for the cover, or on one: see [fitName]. When no whole line fits,
 * nothing is drawn. A screen reader gets the whole name either way. It is measured again only when
 * the name, its style or its box changes.
 */
@Composable
internal fun CoverName(title: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 4, wholeOnly: Boolean = false, align: Alignment = Alignment.Center, smallest: Float = MIN_SIZE) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = align) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val fitted = remember(title, style, width, height, maxLines, wholeOnly, smallest, measurer) {
            fitName(title, style, width, height, maxLines, wholeOnly, smallest, measurer)
        }
        val spoken = if (fitted?.text != title) Modifier.semantics { contentDescription = title } else Modifier
        Text(fitted?.text.orEmpty(), style = fitted?.style ?: style, maxLines = if (fitted == null) 1 else maxLines, overflow = TextOverflow.Ellipsis, modifier = spoken)
    }
}
