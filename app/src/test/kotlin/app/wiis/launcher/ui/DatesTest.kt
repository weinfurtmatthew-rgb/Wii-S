package app.wiis.launcher.ui

import android.text.format.DateFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Dates follow the device's region (Production polish, round 1). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class DatesTest {
    private val day = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse("2026-12-22 12:00")!!.time

    @Test fun `en-US puts the month first and en-GB the day`() {
        assertTrue(regionalDate("MMMd", day, Locale.US).startsWith("Dec"))
        assertTrue(regionalDate("MMMd", day, Locale.UK).startsWith("22"))
        assertTrue(regionalDate("EEEEMMMMd", day, Locale.US).contains("December 22"))
        assertTrue(regionalDate("EEEEMMMMd", day, Locale.UK).contains("22 December"))
    }

    @Test fun `every region gets the platform's own pattern`() {
        for (locale in listOf(Locale.US, Locale.UK, Locale.GERMANY, Locale.JAPAN)) {
            for (skeleton in listOf("MMMd", "EEEMMMd", "EEEEMMMMd", "yMMMMd")) {
                val expected = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Date(day))
                assertEquals("$locale $skeleton", expected, regionalDate(skeleton, day, locale))
            }
        }
        assertTrue(regionalDate("MMMd", day, Locale.GERMANY).startsWith("22."))
        assertTrue(regionalDate("MMMd", day, Locale.JAPAN).contains("月"))
    }

    @Test fun `the security patch reads as a long date`() {
        assertEquals("September 5, 2025", regionalDay("2025-09-05", Locale.US))
        assertEquals("5 September 2025", regionalDay("2025-09-05", Locale.UK))
    }

    @Test fun `a blank or odd patch date is left as it is`() {
        assertEquals("", regionalDay("", Locale.US))
        assertEquals("unknown", regionalDay("unknown", Locale.US))
        assertEquals("2025-13-40", regionalDay("2025-13-40", Locale.US))
    }
}
