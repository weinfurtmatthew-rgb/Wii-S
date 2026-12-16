package app.wiis.emulator.art

import android.graphics.BitmapFactory

/** The picture format [bytes] start with ("png", "jpeg" or "webp"), or null when they are not one of those. Looks only at the first bytes. */
fun sniffImage(bytes: ByteArray): String? = when {
    bytes.size >= 8 && bytes.startsWith(PNG) -> "png"
    bytes.size >= 3 && bytes.startsWith(JPEG) -> "jpeg"
    bytes.size >= 12 && bytes.startsWith(RIFF) && bytes.startsWith(WEBP, at = 8) -> "webp"
    else -> null
}

/** True when [bytes] are a PNG, JPEG or WebP that Android reads a size from; a sign-in page or a cut-off download is not. */
fun looksLikeImage(bytes: ByteArray): Boolean {
    if (sniffImage(bytes) == null) return false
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
private val RIFF = "RIFF".toByteArray()
private val WEBP = "WEBP".toByteArray()

private fun ByteArray.startsWith(prefix: ByteArray, at: Int = 0): Boolean {
    if (size < at + prefix.size) return false
    for (i in prefix.indices) if (this[at + i] != prefix[i]) return false
    return true
}
