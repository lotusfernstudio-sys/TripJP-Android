package com.lotusfern.tripjp.ocr

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google ML Kit Japanese text recognition, delivered through Google Play services (no model in the APK).
 * Runs on the phone; receipt images and text are not uploaded. ML Kit does send usage/performance metrics to Google
 * (see docs/plan-trip-expenses.md, phase 2), which the privacy policy and Data safety form must declare.
 */
class MlKitOcr(private val context: Context) : OcrEngine {
    override val name = "mlkit"

    override suspend fun recognize(bitmap: Bitmap): OcrResult? {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return null
        val recognizer = TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
        try {
            val text = suspendCancellableCoroutine { cont ->
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            val lines = text.textBlocks.flatMap { it.lines }.mapNotNull { l ->
                val b = l.boundingBox ?: return@mapNotNull null
                val c = l.cornerPoints // top-left, top-right, bottom-right, bottom-left
                if (c == null || c.size < 4) OcrLine(l.text, b.left, b.top, b.right, b.bottom)
                else OcrLine(
                    l.text, b.left, b.top, b.right, b.bottom,
                    angle = Math.toDegrees(kotlin.math.atan2((c[1].y - c[0].y).toDouble(), (c[1].x - c[0].x).toDouble())).toFloat(),
                    height = kotlin.math.hypot((c[3].x - c[0].x).toDouble(), (c[3].y - c[0].y).toDouble()).toInt(),
                )
            }
            return OcrResult(name, lines, bitmap.width, bitmap.height)
        } finally {
            recognizer.close()
        }
    }
}
