package com.lotusfern.tripjp.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reads a receipt photo: ML Kit first, then the fallback engine when ML Kit is unavailable, fails or finds no text
 * (Kwong 2026-11-24: "ML Kit, fall back PaddleOCR"). Everything stays on the phone.
 */
class ReceiptOcr(private val context: Context, private val engines: List<OcrEngine>) {

    /** [lines] = the engine's raw lines (debug bench replays row assembly from them); [multipleReceipts] = photo had 2+. */
    data class Outcome(
        val parsed: ParsedReceipt, val rawText: String, val engine: String,
        val lines: List<OcrLine> = emptyList(), val multipleReceipts: Boolean = false,
        /** Photo borders the receipt text runs into: part of the receipt was not photographed. */
        val cutEdges: Set<CutCheck.Edge> = emptySet(), val width: Int = 0, val height: Int = 0,
    )

    suspend fun read(uri: Uri?, file: File?): Outcome? = withContext(Dispatchers.Default) {
        val bitmap = load(uri, file) ?: run { android.util.Log.w("TripJP-OCR", "could not decode photo"); return@withContext null }
        for (engine in engines) {
            val result = runCatching { engine.recognize(bitmap) }
                .onFailure { android.util.Log.w("TripJP-OCR", "${engine.name} failed", it) }
                .getOrNull()
            if (result == null) { android.util.Log.w("TripJP-OCR", "${engine.name} unavailable or failed"); continue }
            if (result.isEmpty) { android.util.Log.w("TripJP-OCR", "${engine.name} found no text"); continue }
            val layout = RowAssembler.assemble(result.lines)
            val withHeight = layout.rows
            val rows = withHeight.map { it.first }
            // Debug builds only: lets Dev tune ReceiptParser from real phone output (release never logs receipt text).
            if (com.lotusfern.tripjp.BuildConfig.DEBUG) rows.forEachIndexed { i, r -> android.util.Log.d("TripJP-OCR", "row $i: $r") }
            return@withContext Outcome(ReceiptParser.parse(rows, withHeight.map { it.second }), rows.joinToString("\n"), engine.name,
                result.lines, layout.multipleReceipts, CutCheck.edges(result.lines, result.width, result.height), result.width, result.height)
        }
        null
    }

    /** Decodes upright and at most [MAX_EDGE] px: enough for receipt text, cheap on memory. */
    private fun load(uri: Uri?, file: File?): Bitmap? = runCatching {
        fun open() = uri?.let { context.contentResolver.openInputStream(it) } ?: file?.inputStream()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val bmp = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val rotation = open()?.use { ExifInterface(it).rotationDegrees } ?: 0
        if (rotation == 0) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    }.getOrNull()

    companion object {
        private const val MAX_EDGE = 2400
        fun create(context: Context) = ReceiptOcr(context, listOfNotNull(MlKitOcr(context), PaddleOcr.createOrNull(context)))
    }
}
