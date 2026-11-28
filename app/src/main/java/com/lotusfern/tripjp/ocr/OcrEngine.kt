package com.lotusfern.tripjp.ocr

import android.graphics.Bitmap

/**
 * One recognised text line with its axis-aligned box (pixels), in any order. [angle] is the text baseline's
 * rotation in degrees (clockwise, from the engine's corner points) and [height] the glyph height across the
 * baseline; 0 = unknown (then the box height is used). A tilted photo makes the box taller than the text.
 */
data class OcrLine(
    val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int,
    val angle: Float = 0f, val height: Int = 0,
)

/** [width]/[height] = the image the engine read (0 = unknown). */
data class OcrResult(val engine: String, val lines: List<OcrLine>, val width: Int = 0, val height: Int = 0) {
    val isEmpty get() = lines.none { it.text.isNotBlank() }
}

interface OcrEngine {
    val name: String
    /** null = engine not available on this phone (e.g. no Google Play services); throw on real failures. */
    suspend fun recognize(bitmap: Bitmap): OcrResult?
}
