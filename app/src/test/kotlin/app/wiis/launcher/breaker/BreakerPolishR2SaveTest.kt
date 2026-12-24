package app.wiis.launcher.breaker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.CrashLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.IOException

/**
 * Breaker, polish round 2, second pass: the crash report's Save (CrashLog.saveToDownloads) against a Downloads provider that
 * renames a clash, as MediaStore does, and one that runs out of room while the file is written.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BreakerPolishR2SaveTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** Stands in for MediaStore's Downloads: a row per insert, a clash gets " (1)" on its name, and a write can fail. */
    private class FakeDownloads(private val failWrite: Boolean, private val cache: File) : ContentProvider() {
        val rows = linkedMapOf<Uri, String>()
        var deleted = 0
        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val asked = values!!.getAsString(MediaStore.Downloads.DISPLAY_NAME)
            var name = asked
            var n = 1
            while (name in rows.values) { name = "${asked.substringBeforeLast('.')} ($n).${asked.substringAfterLast('.')}"; n++ }
            val row = Uri.parse("content://media/external/downloads/${rows.size + 1}")
            rows[row] = name
            return row
        }
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            deleted++
            return if (rows.remove(uri) != null) 1 else 0
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (failWrite) throw IOException("No space left on device")
            return ParcelFileDescriptor.open(File(cache, "fake-${rows.size}.txt"), ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE)
        }
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? =
            rows[uri]?.let { name -> android.database.MatrixCursor(arrayOf(MediaStore.Downloads.DISPLAY_NAME)).apply { addRow(arrayOf(name)) } }
        override fun getType(uri: Uri): String? = "text/plain"
    }

    private fun register(provider: FakeDownloads) {
        val info = ProviderInfo().apply { authority = MediaStore.AUTHORITY; packageName = context.packageName; exported = true }
        provider.attachInfo(context, info)
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, provider)
    }

    /** A Save that fails while writing must not leave an empty report in Downloads. */
    @Test fun aFailedSaveLeavesNoRowBehindInDownloads() {
        val provider = FakeDownloads(failWrite = true, cache = context.cacheDir)
        register(provider)
        runCatching { CrashLog.saveToDownloads(context, "report text") }
        assertTrue(
            "a save that ran out of room left ${provider.rows.size} row(s) in Downloads (${provider.rows.values}) and deleted ${provider.deleted}",
            provider.rows.isEmpty(),
        )
    }

    /** Saving twice in the same minute: the name the screen reports is the name Downloads actually gave the second file. */
    @Test fun aSecondSaveReportsTheNameTheProviderWrote() {
        val provider = FakeDownloads(failWrite = false, cache = context.cacheDir)
        register(provider)
        CrashLog.saveToDownloads(context, "first")
        val reported = CrashLog.saveToDownloads(context, "second")
        assertEquals(provider.rows.values.last(), reported)
    }
}
