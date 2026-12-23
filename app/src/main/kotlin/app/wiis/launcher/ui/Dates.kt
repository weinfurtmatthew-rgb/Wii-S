package app.wiis.launcher.ui

import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A date in the order and punctuation of the device's region. [skeleton] says which parts to show,
 * not how: "MMMd" reads "Dec 14" in en-US and "14 Dec" in en-GB. Read at the time of drawing, so a
 * change of region shows on return.
 */
fun regionalDate(skeleton: String, millis: Long, locale: Locale = Locale.getDefault()): String =
    SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Date(millis))

/** A "yyyy-MM-dd" date (Android's security patch) as a long regional date; unchanged if it isn't one. */
fun regionalDay(iso: String, locale: Locale = Locale.getDefault()): String {
    val day = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(iso) }.getOrNull()
    return if (day == null) iso else regionalDate("yMMMMd", day.time, locale)
}
