package app.wiis.emulator.art

import android.graphics.BitmapFactory

/** The picture format [bytes] start with ("png", "jpeg" or "webp"), or null when they are not one of those. Looks only at the first bytes. */
fun sniffImage(bytes: ByteArray): String? = when {
    bytes.size >= 8 && bytes.startsWith(PNG) -> "png"
    bytes.size >= 3 && bytes.startsWith(JPEG) -> "jpeg"
    bytes.size >= 12 && bytes.startsWith(RIFF) && bytes.startsWith(WEBP, at = 8) -> "webp"
    else -> null
}

/**
 * True when [bytes], already known to be of [format] (see [sniffImage]), end the way a whole file does: a PNG with its
 * IEND chunk, a JPEG with FFD9 (zero padding after it is allowed), a WebP whose RIFF size matches its length.
 */
fun endsLikeWholeImage(bytes: ByteArray, format: String): Boolean = when (format) {
    "png" -> bytes.size >= 20 && bytes.startsWith(IEND, at = bytes.size - 8)
    "jpeg" -> {
        var end = bytes.size
        while (end > 2 && bytes[end - 1] == 0.toByte()) end--
        end >= 4 && bytes[end - 2] == 0xFF.toByte() && bytes[end - 1] == 0xD9.toByte()
    }
    "webp" -> {
        val declared = (bytes[4].toLong() and 0xFF) or ((bytes[5].toLong() and 0xFF) shl 8) or
            ((bytes[6].toLong() and 0xFF) shl 16) or ((bytes[7].toLong() and 0xFF) shl 24)
        declared + 8 == bytes.size.toLong() || declared + 9 == bytes.size.toLong()
    }
    else -> false
}

/** True when [bytes] are a whole PNG, JPEG or WebP that Android reads a size from; a sign-in page or a cut-off download is not. */
fun looksLikeImage(bytes: ByteArray): Boolean {
    val format = sniffImage(bytes) ?: return false
    if (!endsLikeWholeImage(bytes, format)) return false
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    return try {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        bounds.outWidth > 0 && bounds.outHeight > 0
    } catch (e: RuntimeException) {
        false
    }
}

private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
private val IEND = "IEND".toByteArray() + byteArrayOf(0xAE.toByte(), 0x42, 0x60, 0x82.toByte())
private val RIFF = "RIFF".toByteArray()
private val WEBP = "WEBP".toByteArray()

private fun ByteArray.startsWith(prefix: ByteArray, at: Int = 0): Boolean {
    if (size < at + prefix.size) return false
    for (i in prefix.indices) if (this[at + i] != prefix[i]) return false
    return true
}
