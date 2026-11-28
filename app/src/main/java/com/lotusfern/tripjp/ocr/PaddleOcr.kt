package com.lotusfern.tripjp.ocr

import android.content.Context

/**
 * Fallback for phones without Google Play services. Not wired yet: needs the PP-OCR Japanese models and an
 * on-device runtime (see docs/plan-trip-expenses.md). Returns null so ReceiptOcr just skips it.
 */
object PaddleOcr {
    fun createOrNull(@Suppress("UNUSED_PARAMETER") context: Context): OcrEngine? = null
}
